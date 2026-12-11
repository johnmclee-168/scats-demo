package dev.johnlee.scatsdemo.simulator.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

/** Daily files go to landing/ in the lake layout. */
class S3DailyFileSinkTest {

  @Test
  void putsToTheLandingKey() {
    S3Client s3 = mock(S3Client.class, CALLS_REAL_METHODS);
    doReturn(PutObjectResponse.builder().build())
        .when(s3)
        .putObject(any(PutObjectRequest.class), any(RequestBody.class));
    String where =
        new S3DailyFileSink(s3, "lake")
            .write("R01", LocalDate.parse("2026-12-10"), List.of("h", "1"));
    assertThat(where).isEqualTo("s3://lake/landing/region=R01/date=2026-12-10/counts.csv");
    var req = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3).putObject(req.capture(), any(RequestBody.class));
    assertThat(req.getValue().contentType()).isEqualTo("text/csv");
  }
}
