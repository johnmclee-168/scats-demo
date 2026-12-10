package dev.johnlee.scatsdemo.simulator.app;

import java.time.LocalDate;
import java.util.List;

/** Port: stores a region's daily file (local directory, or S3 landing/ in AWS). */
public interface DailyFileSink {

  /** Writes the lines and returns where they were written. */
  String write(String regionId, LocalDate date, List<String> lines);
}
