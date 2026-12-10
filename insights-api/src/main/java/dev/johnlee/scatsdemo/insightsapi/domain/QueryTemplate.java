package dev.johnlee.scatsdemo.insightsapi.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The only queries the Insights API can run (docs/data-model.md, ADR-007-style rule in CLAUDE.md):
 * fixed SQL with typed, validated parameters. Clients (and any AI feature) pick a template and fill
 * its parameters; they never send SQL.
 */
public enum QueryTemplate {
  T1(
      "Most congested sites over a date range",
      List.of(
          Param.date("from"),
          Param.date("to"),
          Param.integer("limit", 1, 50, 10),
          Param.regionOptional())),
  T2(
      "Faulty detectors in the last N days",
      List.of(Param.integer("days", 1, 7, 7), Param.regionOptional())),
  T3(
      "Stream vs daily-file reconciliation for a day",
      List.of(Param.date("date"), Param.regionOptional())),
  T4(
      "Degree-of-saturation distribution at peak hours",
      List.of(Param.date("from"), Param.date("to"), Param.regionRequired()));

  static final int MAX_RANGE_DAYS = 31;

  private final String description;
  private final List<Param> params;

  QueryTemplate(String description, List<Param> params) {
    this.description = description;
    this.params = params;
  }

  public String description() {
    return description;
  }

  public List<Param> params() {
    return params;
  }

  public static QueryTemplate parse(String id) {
    try {
      return QueryTemplate.valueOf(id == null ? "" : id.trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      throw new InvalidRequestException("template", "must be one of T1, T2, T3, T4");
    }
  }

  /** Validates raw request parameters into typed values; unknown parameters are rejected. */
  public ValidatedQuery validate(Map<String, String> raw) {
    Map<String, String> input = raw == null ? Map.of() : raw;
    for (String key : input.keySet()) {
      if (params.stream().noneMatch(p -> p.name().equals(key))) {
        throw new InvalidRequestException(key, "is not a parameter of " + name());
      }
    }
    Map<String, Object> values = new LinkedHashMap<>();
    for (Param p : params) {
      values.put(p.name(), p.parse(input.get(p.name())));
    }
    if (values.get("from") instanceof LocalDate from && values.get("to") instanceof LocalDate to) {
      if (to.isBefore(from)) {
        throw new InvalidRequestException("to", "must not be before from");
      }
      if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
        throw new InvalidRequestException(
            "to", "range must not exceed " + MAX_RANGE_DAYS + " days");
      }
    }
    return new ValidatedQuery(this, values);
  }

  /** A typed template parameter. */
  public record Param(
      String name, String type, boolean required, Integer min, Integer max, Integer defaultValue) {

    static Param date(String name) {
      return new Param(name, "date", true, null, null, null);
    }

    static Param integer(String name, int min, int max, int defaultValue) {
      return new Param(name, "integer", false, min, max, defaultValue);
    }

    static Param regionOptional() {
      return new Param("regionId", "regionId", false, null, null, null);
    }

    static Param regionRequired() {
      return new Param("regionId", "regionId", true, null, null, null);
    }

    Object parse(String value) {
      if (value == null || value.isBlank()) {
        if (required) {
          throw new InvalidRequestException(name, "is required");
        }
        return "integer".equals(type) ? defaultValue : null;
      }
      return switch (type) {
        case "date" -> {
          try {
            yield LocalDate.parse(value.trim());
          } catch (java.time.format.DateTimeParseException e) {
            throw new InvalidRequestException(name, "must be a date (yyyy-mm-dd)");
          }
        }
        case "integer" -> {
          try {
            int v = Integer.parseInt(value.trim());
            if (v < min || v > max) {
              throw new InvalidRequestException(name, "must be between " + min + " and " + max);
            }
            yield v;
          } catch (NumberFormatException e) {
            throw new InvalidRequestException(name, "must be an integer");
          }
        }
        default -> {
          if (!value.matches("[A-Za-z0-9-]{2,64}")) {
            throw new InvalidRequestException(name, "must be a region id");
          }
          yield value;
        }
      };
    }
  }
}
