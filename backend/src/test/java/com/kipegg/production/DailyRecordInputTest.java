package com.kipegg.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kipegg.api.common.EggGrade;
import com.kipegg.api.error.ApiException;
import com.kipegg.production.DailyRecordInput.GradeQuantity;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DailyRecordInputTest {
  private final Map<String, Object> data = new HashMap<>(Map.of(
      "recordDate", "2026-12-14", "feedKg", "0.00", "eggsTotal", 10,
      "crackedEggs", 2, "mortality", 0, "grades", List.of()));

  @Test
  void groupsRepeatedGradesAndAddsRemainderToExistingUnclassified() {
    data.put("grades", List.of(Map.of("grade", "A", "quantity", 1),
        Map.of("grade", "A", "quantity", 2), Map.of("grade", "UNCLASSIFIED", "quantity", 2)));
    assertThat(DailyRecordInput.parse(data).grades()).containsExactly(
        new GradeQuantity(EggGrade.A, 3), new GradeQuantity(EggGrade.UNCLASSIFIED, 5));
  }

  @Test
  void handlesZeroAndUpperLimitsWithoutOverflow() {
    data.put("eggsTotal", 2);
    assertThat(DailyRecordInput.parse(data).grades()).isEmpty();
    data.put("eggsTotal", Integer.MAX_VALUE);
    data.put("crackedEggs", 0);
    data.put("feedKg", "99999999.99");
    assertThat(DailyRecordInput.parse(data).grades()).containsExactly(
        new GradeQuantity(EggGrade.UNCLASSIFIED, Integer.MAX_VALUE));
    data.put("grades", List.of(Map.of("grade", "B", "quantity", Integer.MAX_VALUE),
        Map.of("grade", "A", "quantity", 1)));
    invalid("grades");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1", "1.0", "1.000", "01.00", "100000000.00", "-0.01", "1,00"})
  void rejectsMalformedDecimal(String value) {
    data.put("feedKg", value);
    invalid("feedKg");
  }

  @Test
  void validatesTypesFieldsAndBounds() {
    for (String field : List.of("mortality", "crackedEggs", "eggsTotal")) {
      Object original = data.get(field);
      for (Object bad : List.of(-1, "1", 1.2, true, 2147483648L)) {
        data.put(field, bad);
        invalid(field);
      }
      data.put(field, original);
    }
    data.put("recordDate", "2026-02-29");
    invalid("recordDate");
    data.put("recordDate", "2026-12-14");
    data.put("notes", "x".repeat(4001));
    invalid("notes");
    data.remove("notes");
    data.put("grades", List.of(Map.of("grade", "X", "quantity", 3)));
    invalid("grades[0].grade");
    data.put("grades", List.of(Map.of("grade", "C", "quantity", 0)));
    invalid("grades[0].quantity");
    data.put("grades", java.util.Collections.nCopies(8, Map.of("grade", "A", "quantity", 1)));
    invalid("grades");
    data.remove("grades");
    invalid("grades");
  }

  @Test
  void validatesEntryAndTodayInFarmZone() {
    LocalDate entry = LocalDate.parse("2026-12-14");
    Clock clock = Clock.fixed(Instant.parse("2026-12-15T03:00:00Z"), ZoneOffset.UTC);
    ZoneId zone = ZoneId.of("America/Bogota");
    DailyRecordInput.parse(data).validateDate(entry, zone, clock);
    data.put("recordDate", "2026-12-15");
    assertThatThrownBy(() -> DailyRecordInput.parse(data).validateDate(entry, zone, clock))
        .isInstanceOf(ApiException.class);
  }

  private void invalid(String field) {
    assertThatThrownBy(() -> DailyRecordInput.parse(data))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus().value()).isEqualTo(422);
          assertThat(ex.getFields().getFirst().field()).isEqualTo(field);
        });
  }
}
