package dev.johnlee.scatsdemo.siteapi.app;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Hourly: creates upcoming daily partitions of detector_count and drops expired ones (48 h). */
@Component
public class PartitionMaintenance {

  private final TelemetryRepository telemetry;

  public PartitionMaintenance(TelemetryRepository telemetry) {
    this.telemetry = telemetry;
  }

  @Scheduled(cron = "${app.partitions.cron:0 5 * * * *}")
  public void run() {
    telemetry.maintainPartitions();
  }
}
