package dev.johnlee.scatsdemo.statusprocessor.domain;

/**
 * Faulty-detector scoring per detector, one reading per minute:
 *
 * <ul>
 *   <li>STUCK: the same non-zero occupancy for {@link #THRESHOLD} consecutive minutes;
 *   <li>DEAD: zero volume and zero occupancy for {@link #THRESHOLD} consecutive minutes;
 *   <li>back to OK as soon as a reading breaks the pattern.
 * </ul>
 *
 * The state is a small value serialised as a string for the Kafka Streams state store.
 */
public record DetectorHealth(String flag, double lastOccupancy, int sameRun, int zeroRun) {

  public static final int THRESHOLD = 10;
  public static final DetectorHealth INITIAL = new DetectorHealth("OK", Double.NaN, 0, 0);

  /** What changed after a reading. */
  public enum Transition {
    NONE,
    BECAME_STUCK,
    BECAME_DEAD,
    RECOVERED
  }

  /** The new state plus the transition that the reading caused. */
  public record Step(DetectorHealth state, Transition transition) {}

  public Step next(int volume, double occupancyPct) {
    boolean zero = volume == 0 && occupancyPct == 0.0;
    int zeros = zero ? zeroRun + 1 : 0;
    int same = !zero && occupancyPct == lastOccupancy ? sameRun + 1 : (zero ? 0 : 1);
    String newFlag = zeros >= THRESHOLD ? "DEAD" : same >= THRESHOLD ? "STUCK" : "OK";
    Transition t = Transition.NONE;
    if (!newFlag.equals(flag)) {
      t =
          switch (newFlag) {
            case "DEAD" -> Transition.BECAME_DEAD;
            case "STUCK" -> Transition.BECAME_STUCK;
            default -> Transition.RECOVERED;
          };
    }
    return new Step(new DetectorHealth(newFlag, occupancyPct, same, zeros), t);
  }

  public String serialise() {
    return flag + "|" + lastOccupancy + "|" + sameRun + "|" + zeroRun;
  }

  public static DetectorHealth parse(String value) {
    if (value == null || value.isBlank()) {
      return INITIAL;
    }
    String[] p = value.split("\\|");
    return new DetectorHealth(
        p[0], Double.parseDouble(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
  }
}
