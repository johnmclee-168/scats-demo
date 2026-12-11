package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import java.util.List;
import java.util.Optional;

/** Port for operator notes; {@code idempotency_key} is unique in the database. */
public interface NoteRepository {

  Optional<Note> findByIdempotencyKey(String key);

  /** Inserts the note; throws {@link DuplicateNoteException} if the key already exists. */
  void insert(Note note, String idempotencyKey);

  List<Note> list(String siteId, int limit);

  /** Raised when a concurrent request inserted the same idempotency key first. */
  class DuplicateNoteException extends RuntimeException {
    public DuplicateNoteException(Throwable cause) {
      super(cause);
    }
  }
}
