package dev.johnlee.scatsdemo.siteapi.domain;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Keyset pagination: the cursor is the opaque, URL-safe encoding of the last site id returned, so
 * the next page is {@code WHERE site_id > :after ORDER BY site_id LIMIT :limit} (no OFFSET scan).
 */
public final class Paging {

  public static final int DEFAULT_LIMIT = 100;
  public static final int MAX_LIMIT = 500;

  private Paging() {}

  public static int limit(Integer requested) {
    if (requested == null) {
      return DEFAULT_LIMIT;
    }
    if (requested < 1 || requested > MAX_LIMIT) {
      throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
    }
    return requested;
  }

  public static String encode(String lastId) {
    return lastId == null
        ? null
        : Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(lastId.getBytes(StandardCharsets.UTF_8));
  }

  public static String decode(String cursor) {
    if (cursor == null || cursor.isBlank()) {
      return null;
    }
    try {
      return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      throw new InvalidRequestException("cursor", "is not a valid cursor");
    }
  }
}
