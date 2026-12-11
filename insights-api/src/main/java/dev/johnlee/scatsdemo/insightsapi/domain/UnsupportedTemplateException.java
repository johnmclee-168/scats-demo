package dev.johnlee.scatsdemo.insightsapi.domain;

/** The active engine cannot run this template (for example T3 needs the AWS data lake); 422. */
public class UnsupportedTemplateException extends RuntimeException {

  public UnsupportedTemplateException(QueryTemplate t, String engine) {
    super("template " + t.name() + " is not available on the " + engine + " engine");
  }
}
