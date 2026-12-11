package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NoteResult;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.NoteText;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operator notes with idempotent writes: the same {@code Idempotency-Key} returns the original note
 * (and writes no second audit record); reusing a key for a different request is a conflict.
 */
@Service
public class NoteService {

  private final NoteRepository notes;
  private final SiteRepository sites;
  private final AuditLog audit;
  private final Clock clock;

  public NoteService(NoteRepository notes, SiteRepository sites, AuditLog audit, Clock clock) {
    this.notes = notes;
    this.sites = sites;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional
  public NoteResult add(String siteId, String idempotencyKey, String text, Actor author) {
    String key = NoteText.idempotencyKey(idempotencyKey);
    String body = NoteText.validate(text);
    var existing = notes.findByIdempotencyKey(key);
    if (existing.isPresent()) {
      return replay(existing.get(), siteId, body);
    }
    if (!sites.exists(siteId)) {
      throw new NotFoundException("site", siteId);
    }
    Note note =
        new Note(UUID.randomUUID(), siteId, author.sub(), author.name(), body, clock.instant());
    try {
      notes.insert(note, key);
    } catch (NoteRepository.DuplicateNoteException race) {
      // A concurrent request with the same key won; return its note.
      return replay(notes.findByIdempotencyKey(key).orElseThrow(), siteId, body);
    }
    audit.record(
        author.sub(), "note.create", "site:" + siteId, Map.of("noteId", note.noteId().toString()));
    return new NoteResult(note, true);
  }

  @Transactional(readOnly = true)
  public List<Note> list(String siteId) {
    if (!sites.exists(siteId)) {
      throw new NotFoundException("site", siteId);
    }
    return notes.list(siteId, 100);
  }

  private static NoteResult replay(Note existing, String siteId, String text) {
    if (!existing.siteId().equals(siteId) || !existing.text().equals(text)) {
      throw new ConflictException("Idempotency-Key was already used for a different request");
    }
    return new NoteResult(existing, false);
  }
}
