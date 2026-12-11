package dev.johnlee.scatsdemo.statusprocessor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the status-processor service (John Lee SCATS Demo). */
@SpringBootApplication
public class StatusProcessorApplication {

  public static void main(String[] args) {
    SpringApplication.run(StatusProcessorApplication.class, args);
  }
}
