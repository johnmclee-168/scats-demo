package dev.johnlee.scatsdemo.simulator.adapter;

import dev.johnlee.scatsdemo.simulator.app.DailyFileSink;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;

/**
 * Writes daily files to a local directory in the lake layout {@code
 * region=<id>/date=<yyyy-mm-dd>/counts.csv}; written to a temp file then moved atomically.
 */
public class LocalDailyFileSink implements DailyFileSink {

  private final Path root;

  public LocalDailyFileSink(Path root) {
    this.root = root;
  }

  @Override
  public String write(String regionId, LocalDate date, List<String> lines) {
    Path dir = root.resolve("region=" + regionId).resolve("date=" + date);
    try {
      Files.createDirectories(dir);
      Path tmp = Files.createTempFile(dir, "counts", ".tmp");
      Files.write(tmp, lines);
      Path target = dir.resolve("counts.csv");
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      return target.toString();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
