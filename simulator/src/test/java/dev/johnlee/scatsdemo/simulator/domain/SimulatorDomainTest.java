package dev.johnlee.scatsdemo.simulator.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Traffic model determinism and shape, chaos windows and rates, daily totals and file format. */
class SimulatorDomainTest {

  static final Instant AM_PEAK = Instant.parse("2026-12-09T21:15:00Z"); // 08:15 Sydney (AEDT)
  static final Instant NIGHT = Instant.parse("2026-12-09T16:00:00Z"); // 03:00 Sydney

  @Test
  void trafficModel_isDeterministicAndPeaksInTheMorning() {
    var model = new TrafficModel(42);
    assertThat(model.reading("D1", AM_PEAK, true))
        .isEqualTo(new TrafficModel(42).reading("D1", AM_PEAK, true));
    assertThat(model.reading("D1", AM_PEAK, true).volume())
        .isGreaterThan(model.reading("D1", NIGHT, true).volume());
    assertThat(TrafficModel.profile(AM_PEAK)).isGreaterThan(0.9);
    assertThat(TrafficModel.profile(NIGHT)).isLessThan(0.2);
    var r = model.reading("D2", AM_PEAK, false);
    assertThat(r.occupancyPct()).isBetween(0.0, 95.0);
    assertThat(model.greenRatio("S1", AM_PEAK)).isBetween(0.4, 0.6);
    assertThat(model.cycleSeconds(AM_PEAK)).isGreaterThan(model.cycleSeconds(NIGHT));
  }

  @Test
  void chaos_linkLossWindowAndExpiry() {
    var chaos = new Chaos();
    Instant t = Instant.parse("2026-12-10T00:00:00Z");
    chaos.loseLink("R02", t.plusSeconds(60));
    assertThat(chaos.isLinkLost("R02", t)).isTrue();
    assertThat(chaos.isLinkLost("R01", t)).isFalse();
    assertThat(chaos.expiredLinkLosses(t)).isEmpty();
    assertThat(chaos.expiredLinkLosses(t.plusSeconds(60))).containsExactly("R02");
    assertThat(chaos.isLinkLost("R02", t)).isFalse();
    chaos.loseLink("R03", t.plusSeconds(10));
    chaos.restoreLink("R03");
    assertThat(chaos.isLinkLost("R03", t)).isFalse();
  }

  @Test
  void chaos_detectorFaultsRatesAndDescription() {
    var chaos = new Chaos();
    Instant t = Instant.parse("2026-12-10T00:00:00Z");
    chaos.stick("D1", t.plusSeconds(60));
    chaos.kill("D2", t.plusSeconds(60));
    assertThat(chaos.isStuck("D1", t)).isTrue();
    assertThat(chaos.isDead("D2", t)).isTrue();
    assertThat(chaos.isStuck("D1", t.plusSeconds(61))).isFalse();
    chaos.setDuplicatePct(1);
    chaos.setDelayPct(2);
    assertThat(chaos.describe(t)).containsEntry("duplicatePct", 1.0).containsEntry("delayPct", 2.0);
    assertThatThrownBy(() -> chaos.setDuplicatePct(51))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> chaos.setDelayPct(Double.NaN))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void dailyTotals_aggregatesFifteenMinuteBucketsPerRegion() {
    var totals = new DailyTotals();
    Instant m = Instant.parse("2026-12-10T09:07:00Z");
    totals.add("R01", "R01-S001", "R01-S001-A1-D1", m, 10, 20.0);
    totals.add("R01", "R01-S001", "R01-S001-A1-D1", m.plusSeconds(60), 5, 30.0);
    totals.add("R01", "R01-S001", "R01-S001-A1-D1", Instant.parse("2026-12-10T09:15:00Z"), 1, 1.0);
    totals.add("R02", "R02-S001", "R02-S001-A1-D1", m, 3, 3.0);
    LocalDate day = LocalDate.parse("2026-12-10");
    assertThat(totals.regions(day)).containsExactlyInAnyOrder("R01", "R02");
    assertThat(totals.csv("R01", day))
        .containsExactly(
            DailyTotals.HEADER,
            "R01,R01-S001,R01-S001-A1-D1,2026-12-10T09:00:00Z,900,15,25.00",
            "R01,R01-S001,R01-S001-A1-D1,2026-12-10T09:15:00Z,900,1,1.00");
    assertThat(totals.csv("R09", day)).containsExactly(DailyTotals.HEADER);
    totals.forgetBefore(day.plusDays(1));
    assertThat(totals.regions(day)).isEmpty();
  }
}
