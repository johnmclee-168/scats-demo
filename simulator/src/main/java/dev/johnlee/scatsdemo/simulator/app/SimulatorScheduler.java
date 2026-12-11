package dev.johnlee.scatsdemo.simulator.app;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Drives the engine on a schedule when the simulator is enabled (SIMULATOR_ENABLED=true). */
@Component
@ConditionalOnProperty(name = "app.simulator.enabled", havingValue = "true")
public class SimulatorScheduler {

  private static final Logger log = LoggerFactory.getLogger(SimulatorScheduler.class);
  private final SimulatorEngine engine;
  private final Clock clock;

  public SimulatorScheduler(SimulatorEngine engine, Clock clock) {
    this.engine = engine;
    this.clock = clock;
  }

  @Scheduled(fixedRateString = "${app.simulator.heartbeat-interval:PT5S}")
  public void heartbeats() {
    engine.heartbeatTick();
  }

  /** Two seconds after each minute boundary, emit counts for the minute that just ended. */
  @Scheduled(cron = "2 * * * * *", zone = "UTC")
  public void minute() {
    int n =
        engine.minuteTick(
            clock.instant().truncatedTo(ChronoUnit.MINUTES).minus(1, ChronoUnit.MINUTES));
    log.debug("published {} events for the last minute", n);
  }

  @Scheduled(cron = "0 5 0 * * *", zone = "UTC")
  public void dailyFiles() {
    log.info("daily files written: {}", engine.writeYesterday());
  }
}
