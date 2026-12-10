package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.app.NoteService;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NoteResult;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operator notes on a site. POST is idempotent: 201 the first time, 200 for a replayed key. */
@RestController
@RequestMapping("/v1/sites/{siteId}/notes")
public class NoteController {

  private final NoteService notes;

  public NoteController(NoteService notes) {
    this.notes = notes;
  }

  @GetMapping
  public List<Note> list(@PathVariable String siteId) {
    return notes.list(siteId);
  }

  @PostMapping
  public ResponseEntity<Note> add(
      @PathVariable String siteId,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody Requests.CreateNote body,
      @AuthenticationPrincipal Jwt jwt) {
    NoteResult result = notes.add(siteId, idempotencyKey, body.text(), jwt.getSubject());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .location(URI.create("/v1/sites/" + siteId + "/notes/" + result.note().noteId()))
        .body(result.note());
  }
}
