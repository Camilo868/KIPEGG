package com.kipegg.production;

import com.kipegg.api.common.EggGrade;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.error.ApiFieldError;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Strict JSON types prevent rounding feed or silently truncating fractional counts. */
public record DailyRecordInput(
    LocalDate recordDate, String feedKg, int eggsTotal, int crackedEggs,
    int mortality, List<GradeQuantity> grades, String notes) {

  public record GradeQuantity(EggGrade grade, int quantity) {}

  private static final Set<String> FIELDS = Set.of(
      "recordDate", "feedKg", "eggsTotal", "crackedEggs", "mortality", "grades", "notes");
  private static final Set<String> GRADE_FIELDS = Set.of("grade", "quantity");
  private static final Pattern FEED = Pattern.compile("(0|[1-9][0-9]{0,7})[.][0-9]{2}");

  public int goodEggs() {
    return eggsTotal - crackedEggs;
  }

  static DailyRecordInput parse(Map<String, Object> body) {
    if (!FIELDS.containsAll(body.keySet())) {
      throw invalid("body", "La jornada contiene campos desconocidos.");
    }
    LocalDate date = parseDate(body.get("recordDate"));
    if (!(body.get("feedKg") instanceof String feed) || !FEED.matcher(feed).matches()) {
      throw invalid("feedKg", "Usa texto entre 0.00 y 99999999.99 con dos decimales.");
    }
    int total = count(body.get("eggsTotal"), "eggsTotal", 0);
    int cracked = count(body.get("crackedEggs"), "crackedEggs", 0);
    int mortality = count(body.get("mortality"), "mortality", 0);
    if (cracked > total) {
      throw invalid("crackedEggs", "Los huevos rotos no pueden superar el total.");
    }
    String notes = null;
    if (body.containsKey("notes")) {
      if (!(body.get("notes") instanceof String text) || text.isEmpty()
          || text.codePointCount(0, text.length()) > 4000 || text.indexOf(0) >= 0) {
        throw invalid("notes", "Usa entre 1 y 4000 caracteres de texto.");
      }
      notes = text;
    }
    return new DailyRecordInput(date, feed, total, cracked, mortality,
        completeGrades(body.get("grades"), total - cracked), notes);
  }

  void validateDate(LocalDate entry, ZoneId zone, Clock clock) {
    if (recordDate.isBefore(entry) || recordDate.isAfter(LocalDate.now(clock.withZone(zone)))) {
      throw invalid("recordDate", "La fecha debe estar entre el ingreso del lote y hoy en la granja.");
    }
  }

  private static LocalDate parseDate(Object value) {
    if (value instanceof String date && date.length() == 10) {
      try {
        return LocalDate.parse(date);
      } catch (DateTimeParseException ignored) {
        // Invalid calendar dates use the same field error as malformed dates.
      }
    }
    throw invalid("recordDate", "Usa una fecha válida en formato AAAA-MM-DD.");
  }

  private static int count(Object value, String field, int minimum) {
    if (!(value instanceof Integer quantity) || quantity < minimum) {
      throw invalid(field, "Se requiere un entero entre " + minimum + " y 2147483647.");
    }
    return quantity;
  }

  private static List<GradeQuantity> completeGrades(Object value, int goodEggs) {
    if (!(value instanceof List<?> lines) || lines.size() > 7) {
      throw invalid("grades", "Envía una lista de hasta siete clasificaciones.");
    }
    var quantities = new EnumMap<EggGrade, Integer>(EggGrade.class);
    int remaining = goodEggs;
    for (int i = 0; i < lines.size(); i++) {
      String field = "grades[" + i + "]";
      if (!(lines.get(i) instanceof Map<?, ?> line) || !GRADE_FIELDS.containsAll(line.keySet())) {
        throw invalid(field, "Se esperan los campos grade y quantity.");
      }
      EggGrade grade;
      try {
        grade = EggGrade.valueOf(String.valueOf(line.get("grade")));
      } catch (IllegalArgumentException ex) {
        throw invalid(field + ".grade", "Clasificación desconocida.");
      }
      int quantity = count(line.get("quantity"), field + ".quantity", 1);
      // Bound each addition by the remaining balance, even at Integer.MAX_VALUE.
      if (quantity > remaining) {
        throw invalid("grades", "La clasificación supera los huevos buenos.");
      }
      remaining -= quantity;
      quantities.merge(grade, quantity, Integer::sum);
    }
    if (remaining > 0) {
      quantities.merge(EggGrade.UNCLASSIFIED, remaining, Integer::sum);
    }
    return quantities.entrySet().stream()
        .map(entry -> new GradeQuantity(entry.getKey(), entry.getValue())).toList();
  }

  static ApiException invalid(String field, String message) {
    return ApiException.validationError("Revisa los datos de la jornada.",
        List.of(new ApiFieldError(field, message)));
  }
}
