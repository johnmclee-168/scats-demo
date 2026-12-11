package dev.johnlee.scatsdemo.insightsapi.adapter;

import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Loads a template's SQL text for an engine from the classpath ({@code <engine>/<T>.sql}). */
final class SqlTemplates {

  private SqlTemplates() {}

  static String load(String engine, QueryTemplate t) {
    String path = engine + "/" + t.name() + ".sql";
    try (InputStream in = SqlTemplates.class.getClassLoader().getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("missing SQL template " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
