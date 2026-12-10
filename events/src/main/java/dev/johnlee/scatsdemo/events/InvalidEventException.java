package dev.johnlee.scatsdemo.events;

/** Raised when bytes cannot be decoded into a traffic event; such records go to the DLQ topic. */
public class InvalidEventException extends RuntimeException {

  public InvalidEventException(String message) {
    super(message);
  }

  public InvalidEventException(String message, Throwable cause) {
    super(message, cause);
  }
}
