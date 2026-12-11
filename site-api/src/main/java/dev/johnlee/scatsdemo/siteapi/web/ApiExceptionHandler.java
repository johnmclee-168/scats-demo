package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.PreconditionFailedException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Renders every error as RFC 9457 problem details ({@code application/problem+json}). Validation
 * errors list each failing field under {@code errors}.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  static final String TYPE_BASE = "https://scats-demo.johnlee.dev/problems/";

  @ExceptionHandler(InvalidRequestException.class)
  ProblemDetail invalid(InvalidRequestException e) {
    return withErrors(
        problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", e.getMessage()),
        List.of(Map.of("field", e.field(), "message", e.reason())));
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail typeMismatch(MethodArgumentTypeMismatchException e) {
    return withErrors(
        problem(
            HttpStatus.BAD_REQUEST,
            "invalid-request",
            "Invalid request",
            "Parameter has the wrong type"),
        List.of(Map.of("field", e.getName(), "message", "has the wrong type")));
  }

  @ExceptionHandler(NotFoundException.class)
  ProblemDetail notFound(NotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", e.getMessage());
  }

  @ExceptionHandler(ConflictException.class)
  ProblemDetail conflict(ConflictException e) {
    return problem(HttpStatus.CONFLICT, "conflict", "Conflict", e.getMessage());
  }

  @ExceptionHandler(PreconditionFailedException.class)
  ProblemDetail precondition(PreconditionFailedException e) {
    return e.missing()
        ? problem(
            HttpStatus.PRECONDITION_REQUIRED,
            "precondition-required",
            "Precondition required",
            e.getMessage())
        : problem(HttpStatus.PRECONDITION_FAILED, "stale-version", "Stale version", e.getMessage());
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      @NonNull MethodArgumentNotValidException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {
    List<Map<String, String>> errors =
        ex.getBindingResult().getFieldErrors().stream()
            .map(
                f ->
                    Map.of("field", f.getField(), "message", String.valueOf(f.getDefaultMessage())))
            .toList();
    ProblemDetail body =
        withErrors(
            problem(
                HttpStatus.BAD_REQUEST,
                "invalid-request",
                "Invalid request",
                "Request body is invalid"),
            errors);
    return ResponseEntity.badRequest().body(body);
  }

  private static ProblemDetail problem(
      HttpStatus status, String type, String title, String detail) {
    ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
    p.setType(URI.create(TYPE_BASE + type));
    p.setTitle(title);
    return p;
  }

  private static ProblemDetail withErrors(
      ProblemDetail p, List<? extends Map<String, String>> errors) {
    p.setProperty("errors", errors);
    return p;
  }
}
