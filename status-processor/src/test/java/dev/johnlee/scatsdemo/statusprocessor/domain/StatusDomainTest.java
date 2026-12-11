package dev.johnlee.scatsdemo.statusprocessor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** DS estimate, faulty-detector scoring (stuck, dead, recovery) and interval arithmetic. */
class StatusDomainTest {

  @Test
  void modeAlertPolicy_degradedModesRaiseAlertsWithSeverity() {
    assertThat(ModeAlertPolicy.severityFor("FLASH")).contains("CRITICAL");
    assertThat(ModeAlertPolicy.severityFor("ISOLATED")).contains("WARN");
    assertThat(ModeAlertPolicy.severityFor("FLEXILINK")).contains("WARN");
  }

  @Test
  void modeAlertPolicy_masterlinkAndUnknownModesRaiseNoAlert() {
    assertThat(ModeAlertPolicy.severityFor(ModeAlertPolicy.MASTERLINK)).isEmpty();
    assertThat(ModeAlertPolicy.severityFor("SOMETHING_ELSE")).isEmpty();
  }

  @Test
  void degreeOfSaturation_occupancyOverGreenCapped() {
    assertThat(DegreeOfSaturation.estimate(30, 0.5)).isEqualByComparingTo(new BigDecimal("0.600"));
    assertThat(DegreeOfSaturation.estimate(30, null)).isEqualByComparingTo(new BigDecimal("0.600"));
    assertThat(DegreeOfSaturation.estimate(90, 0.4)).isEqualByComparingTo(new BigDecimal("1.500"));
    assertThat(DegreeOfSaturation.estimate(10, 0.0)).isEqualByComparingTo(new BigDecimal("1.500"));
    assertThat(DegreeOfSaturation.estimate(-5, 0.5)).isEqualByComparingTo(BigDecimal.ZERO);
  }

  @Test
  void detectorHealth_becomesStuckAfterTenEqualReadingsAndRecovers() {
    DetectorHealth h = DetectorHealth.INITIAL;
    DetectorHealth.Step step = null;
    for (int i = 0; i < DetectorHealth.THRESHOLD; i++) {
      step = h.next(12, 37.0);
      h = step.state();
      if (i < DetectorHealth.THRESHOLD - 1) {
        assertThat(step.transition()).isEqualTo(DetectorHealth.Transition.NONE);
      }
    }
    assertThat(step.transition()).isEqualTo(DetectorHealth.Transition.BECAME_STUCK);
    assertThat(h.flag()).isEqualTo("STUCK");
    assertThat(h.next(12, 37.0).transition()).isEqualTo(DetectorHealth.Transition.NONE);
    step = h.next(10, 20.0);
    assertThat(step.transition()).isEqualTo(DetectorHealth.Transition.RECOVERED);
    assertThat(step.state().flag()).isEqualTo("OK");
  }

  @Test
  void detectorHealth_becomesDeadAfterTenZeroReadings() {
    DetectorHealth h = DetectorHealth.INITIAL;
    for (int i = 0; i < DetectorHealth.THRESHOLD - 1; i++) {
      h = h.next(0, 0.0).state();
    }
    var step = h.next(0, 0.0);
    assertThat(step.transition()).isEqualTo(DetectorHealth.Transition.BECAME_DEAD);
    assertThat(DetectorHealth.parse(step.state().serialise())).isEqualTo(step.state());
    assertThat(DetectorHealth.parse(null)).isEqualTo(DetectorHealth.INITIAL);
    assertThat(DetectorHealth.parse(" ")).isEqualTo(DetectorHealth.INITIAL);
  }

  @Test
  void intervals_fifteenMinuteBucketsAndLinkLoss() {
    assertThat(Intervals.fifteenMinuteStart(Instant.parse("2026-12-10T09:29:59Z")))
        .isEqualTo(Instant.parse("2026-12-10T09:15:00Z"));
    assertThat(Intervals.fifteenMinuteStart(Instant.parse("2026-12-10T09:30:00Z")))
        .isEqualTo(Instant.parse("2026-12-10T09:30:00Z"));
    assertThat(Intervals.linkLost(0, 30_001, 30_000)).isTrue();
    assertThat(Intervals.linkLost(0, 30_000, 30_000)).isFalse();
  }
}
