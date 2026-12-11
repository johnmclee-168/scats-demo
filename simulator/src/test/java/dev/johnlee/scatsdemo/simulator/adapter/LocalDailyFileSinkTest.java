package dev.johnlee.scatsdemo.simulator.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Daily files land in the lake layout and are replaced atomically on re-write. */
class LocalDailyFileSinkTest {

  @Test
  void writesLakeLayout(@TempDir Path dir) throws Exception {
    var sink = new LocalDailyFileSink(dir);
    String path = sink.write("R01", LocalDate.parse("2026-12-10"), List.of("h", "1"));
    assertThat(Path.of(path)).isEqualTo(dir.resolve("region=R01/date=2026-12-10/counts.csv"));
    sink.write("R01", LocalDate.parse("2026-12-10"), List.of("h", "2"));
    assertThat(Files.readAllLines(Path.of(path))).containsExactly("h", "2");
  }
}
