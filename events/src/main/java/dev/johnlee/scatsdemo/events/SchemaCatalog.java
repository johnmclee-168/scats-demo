package dev.johnlee.scatsdemo.events;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.avro.Schema;

/**
 * Loads Avro schemas from the classpath ({@code avro/<Name>.v<N>.avsc}, copied from /schemas). The
 * .avsc files are the single source of truth for Java services and the end-to-end tests.
 */
public final class SchemaCatalog {

  private static final Map<String, Schema> CACHE = new ConcurrentHashMap<>();

  private SchemaCatalog() {}

  /** Returns the schema for an event type and version, failing fast if it does not exist. */
  public static Schema schema(EventType type, int version) {
    String path = "avro/" + type.schemaName() + ".v" + version + ".avsc";
    return CACHE.computeIfAbsent(path, SchemaCatalog::load);
  }

  /** Returns the latest schema the producers write for this event type. */
  public static Schema latest(EventType type) {
    return schema(type, type.latestVersion());
  }

  private static Schema load(String path) {
    try (InputStream in = SchemaCatalog.class.getClassLoader().getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalArgumentException("Schema not found on classpath: " + path);
      }
      return new Schema.Parser().parse(in);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
