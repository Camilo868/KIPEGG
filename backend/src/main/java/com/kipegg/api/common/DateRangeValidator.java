package com.kipegg.api.common;

import com.kipegg.api.error.ApiException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Enforces inclusive date range rules (from <= to and max 366 days). */
public final class DateRangeValidator {

  public static final long MAX_RANGE_DAYS = 366;

  private DateRangeValidator() {}

  /** Validates a mandatory inclusive [from, to] range with at most 366 days. */
  public static void validateInclusive(LocalDate from, LocalDate to) {
    if (from == null || to == null) {
      throw ApiException.badRequest("Las fechas 'from' y 'to' son obligatorias.");
    }
    if (from.isAfter(to)) {
      throw ApiException.invalidDateRange("La fecha inicial no puede ser posterior a la fecha final.");
    }
    long inclusiveDays = ChronoUnit.DAYS.between(from, to) + 1;
    if (inclusiveDays > MAX_RANGE_DAYS) {
      throw ApiException.invalidDateRange(
          "El rango de fechas no puede superar " + MAX_RANGE_DAYS + " días.");
    }
  }

  /** Validates an optional starting date against a mandatory end/asOf date. */
  public static void validateOptionalRange(LocalDate from, LocalDate asOf) {
    if (asOf == null) {
      throw ApiException.badRequest("La fecha de corte 'asOf' es obligatoria.");
    }
    if (from != null) {
      validateInclusive(from, asOf);
    }
  }
}
