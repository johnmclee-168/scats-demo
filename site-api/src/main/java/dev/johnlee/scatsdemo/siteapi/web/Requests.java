package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Approach;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Detector;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NewSite;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Request bodies of the Site API with Bean Validation (errors become RFC 9457 field errors). */
public final class Requests {

  private Requests() {}

  public record CreateRegion(
      @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{2,64}") String regionId,
      @NotBlank @Size(max = 200) String name) {}

  public record CreateSite(
      @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{2,80}") String siteId,
      @NotBlank String regionId,
      @NotBlank @Size(max = 200) String name,
      @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
      @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon,
      @NotEmpty @Size(max = 8) List<@Valid ApproachRequest> approaches) {

    public NewSite toNewSite() {
      return new NewSite(
          siteId,
          regionId,
          name.strip(),
          new GeoPoint(lat, lon),
          approaches.stream()
              .map(
                  a ->
                      new Approach(
                          a.approachId(),
                          a.direction(),
                          a.detectors().stream()
                              .map(
                                  d ->
                                      new Detector(
                                          d.detectorId(), Boolean.TRUE.equals(d.strategic())))
                              .toList()))
              .toList());
    }
  }

  public record ApproachRequest(
      @NotBlank String approachId,
      @NotBlank @Pattern(regexp = "[NSEW]") String direction,
      @NotEmpty @Size(max = 4) List<@Valid DetectorRequest> detectors) {}

  public record DetectorRequest(@NotBlank String detectorId, Boolean strategic) {}

  public record RenameSite(@NotBlank @Size(max = 200) String name) {}

  public record CreateNote(@NotBlank @Size(max = 2000) String text) {}

  /** Optional operator comment when acknowledging an alert. */
  public record Acknowledge(@Size(max = 500) String comment) {}
}
