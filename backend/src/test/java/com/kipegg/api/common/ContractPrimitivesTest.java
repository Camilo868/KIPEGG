package com.kipegg.api.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kipegg.api.error.ApiException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Unit tests for {@link DateRangeValidator} and {@link CursorCodec}. */
class ContractPrimitivesTest {

  @Test
  void validatesDateRangesUpTo366DaysAndRejectsInvalidOnes() {
    DateRangeValidator.validateInclusive(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 1));
    DateRangeValidator.validateInclusive(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31));
    DateRangeValidator.validateOptionalRange(null, LocalDate.of(2026, 12, 15));

    assertThatThrownBy(() -> DateRangeValidator.validateInclusive(
        LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 15)))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
          assertThat(ex.getCode()).isEqualTo("INVALID_DATE_RANGE");
        });

    assertThatThrownBy(() -> DateRangeValidator.validateInclusive(
        LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
          assertThat(ex.getCode()).isEqualTo("INVALID_DATE_RANGE");
        });
  }

  @Test
  void normalizesLimitsAndEncodesDecodesOpaqueCursors() {
    assertThat(CursorCodec.normalizeLimit(null)).isEqualTo(25);
    assertThat(CursorCodec.normalizeLimit(1)).isEqualTo(1);
    assertThat(CursorCodec.normalizeLimit(100)).isEqualTo(100);

    assertThatThrownBy(() -> CursorCodec.normalizeLimit(0))
        .isInstanceOfSatisfying(ApiException.class, ex ->
            assertThat(ex.getCode()).isEqualTo("BAD_REQUEST"));

    assertThatThrownBy(() -> CursorCodec.normalizeLimit(101))
        .isInstanceOfSatisfying(ApiException.class, ex ->
            assertThat(ex.getCode()).isEqualTo("BAD_REQUEST"));

    String encoded = CursorCodec.encode("2026-12-14|33333333-3333-4333-8333-333333333301");
    assertThat(CursorCodec.decode(encoded))
        .isEqualTo("2026-12-14|33333333-3333-4333-8333-333333333301");
    assertThat(CursorCodec.decode(null)).isNull();

    assertThatThrownBy(() -> CursorCodec.decode(""))
        .isInstanceOfSatisfying(ApiException.class, ex ->
            assertThat(ex.getCode()).isEqualTo("BAD_REQUEST"));

    assertThatThrownBy(() -> CursorCodec.decode("%%%invalid%%%"))
        .isInstanceOfSatisfying(ApiException.class, ex ->
            assertThat(ex.getCode()).isEqualTo("BAD_REQUEST"));
  }
}
