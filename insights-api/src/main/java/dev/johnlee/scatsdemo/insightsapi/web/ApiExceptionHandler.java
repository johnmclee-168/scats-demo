package dev.johnlee.scatsdemo.insightsapi.web;

import dev.johnlee.scatsdemo.insightsapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryNotFoundException;
import dev.johnlee.scatsdemo.insightsapi.domain.UnsupportedTemplateException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** RFC 9457 problem details for the Insights API (same shape as the Site API). */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  static final String TYPE_BASE = "https://scats-demo.johnlee.dev/problems/";

  @ExceptionHandler(InvalidRequestException.class)
  ProblemDetail invalid(InvalidRequestException e) {
    ProblemDetail p =
        problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", e.getMessage());
    p.setProperty(
        "errors",
        List.of(
            Map.of(
                "field", e.field(), "message", e.getMessage().substring(e.field().length() + 2))));
    return p;
  }

  @ExceptionHandler(QueryNotFoundException.class)
  ProblemDetail notFound(QueryNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", e.getMessage());
  }

  @ExceptionHandler(UnsupportedTemplateException.class)
  ProblemDetail unsupported(UnsupportedTemplateException e) {
    return problem(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "unsupported-template",
        "Template not available here",
        e.getMessage());
  }

  private static ProblemDetail problem(
      HttpStatus status, String type, String title, String detail) {
    ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
    p.setType(URI.create(TYPE_BASE + type));
    p.setTitle(title);
    return p;
  }
}
