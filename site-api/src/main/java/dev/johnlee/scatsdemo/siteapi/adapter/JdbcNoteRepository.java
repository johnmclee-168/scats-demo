package dev.johnlee.scatsdemo.siteapi.adapter;

import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.instant;
import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.ts;

import dev.johnlee.scatsdemo.siteapi.app.NoteRepository;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Note persistence; the unique idempotency_key makes concurrent duplicate writes safe. */
@Repository
class JdbcNoteRepository implements NoteRepository {

  private final JdbcClient jdbc;

  JdbcNoteRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Note> findByIdempotencyKey(String key) {
    return jdbc.sql("SELECT * FROM site_note WHERE idempotency_key = :k")
        .param("k", key)
        .query(this::note)
        .optional();
  }

  @Override
  public void insert(Note note, String idempotencyKey) {
    try {
      jdbc.sql(
              """
              INSERT INTO site_note
                  (note_id, site_id, idempotency_key, author_sub, author_name, text, created_at)
              VALUES (:id, :site, :key, :author, :authorName, :text, :at)
              """)
          .param("id", note.noteId())
          .param("site", note.siteId())
          .param("key", idempotencyKey)
          .param("author", note.authorSub())
          .param("authorName", note.authorName())
          .param("text", note.text())
          .param("at", ts(note.createdAt()))
          .update();
    } catch (DuplicateKeyException e) {
      throw new DuplicateNoteException(e);
    }
  }

  @Override
  public List<Note> list(String siteId, int limit) {
    return jdbc.sql("SELECT * FROM site_note WHERE site_id = :s ORDER BY created_at DESC LIMIT :n")
        .param("s", siteId)
        .param("n", limit)
        .query(this::note)
        .list();
  }

  private Note note(ResultSet rs, int n) throws SQLException {
    return new Note(
        rs.getObject("note_id", UUID.class),
        rs.getString("site_id"),
        rs.getString("author_sub"),
        rs.getString("author_name"),
        rs.getString("text"),
        instant(rs, "created_at"));
  }
}
