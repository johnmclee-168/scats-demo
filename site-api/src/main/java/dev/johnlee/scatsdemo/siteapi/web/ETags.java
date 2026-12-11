package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;

/** Strong ETags carry the row version: {@code "3"}. {@code If-Match} accepts {@code "3"} or 3. */
final class ETags {

  private ETags() {}

  static String of(long version) {
    return "\"" + version + "\"";
  }

  static Long parseIfMatch(String header) {
    if (header == null || header.isBlank()) {
      return null;
    }
    String value = header.trim();
    if (value.startsWith("W/")) {
      throw new InvalidRequestException("If-Match", "weak ETags are not accepted for updates");
    }
    value = value.replace("\"", "");
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException e) {
      throw new InvalidRequestException("If-Match", "must be the site version, for example \"3\"");
    }
  }
}
