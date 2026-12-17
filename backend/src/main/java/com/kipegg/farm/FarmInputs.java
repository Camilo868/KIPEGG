package com.kipegg.farm;

import com.kipegg.api.error.ApiException;
import com.kipegg.api.error.ApiFieldError;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Strict request parsing for US-02 farm configuration endpoints. */
final class FarmInputs {

  private static final Set<String> CREATE_FIELDS =
      Set.of("name", "timezone", "unitsPerCarton", "currency");
  private static final Set<String> UPDATE_FIELDS =
      Set.of("name", "timezone", "unitsPerCarton");
  private static final Set<String> MEMBER_FIELDS = Set.of("role", "active");
  private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

  private FarmInputs() {}

  record Create(String name, String timezone, int unitsPerCarton, String currency) {}

  record Update(String name, String timezone, Integer unitsPerCarton) {
    boolean isEmpty() {
      return name == null && timezone == null && unitsPerCarton == null;
    }
  }

  record Member(com.kipegg.api.common.Role role, boolean active) {}

  static Create parseCreate(Map<String, Object> body) {
    rejectUnknownFields(body, CREATE_FIELDS, "La granja contiene campos desconocidos.");
    String name = parseName(body.get("name"));
    String timezone = parseTimezone(body.get("timezone"));
    int unitsPerCarton = body.containsKey("unitsPerCarton")
        ? parseUnitsPerCarton(body.get("unitsPerCarton"))
        : 30;
    String currency = body.containsKey("currency")
        ? parseCurrency(body.get("currency"))
        : "COP";
    return new Create(name, timezone, unitsPerCarton, currency);
  }

  static Update parseUpdate(Map<String, Object> body) {
    rejectUnknownFields(body, UPDATE_FIELDS, "La granja contiene campos desconocidos.");
    String name = body.containsKey("name") ? parseName(body.get("name")) : null;
    String timezone = body.containsKey("timezone") ? parseTimezone(body.get("timezone")) : null;
    Integer unitsPerCarton = body.containsKey("unitsPerCarton")
        ? parseUnitsPerCarton(body.get("unitsPerCarton"))
        : null;
    return new Update(name, timezone, unitsPerCarton);
  }

  static Member parseMember(Map<String, Object> body) {
    rejectUnknownFields(body, MEMBER_FIELDS, "La membresía contiene campos desconocidos.");
    if (!(body.get("role") instanceof String rawRole)) {
      throw invalid("role", "El rol es obligatorio y debe ser OWNER, ADMIN u OPERATOR.");
    }
    com.kipegg.api.common.Role role;
    try {
      role = com.kipegg.api.common.Role.valueOf(rawRole);
    } catch (IllegalArgumentException ex) {
      throw invalid("role", "El rol debe ser OWNER, ADMIN u OPERATOR.");
    }
    if (!(body.get("active") instanceof Boolean active)) {
      throw invalid("active", "El estado activo es obligatorio y debe ser booleano.");
    }
    return new Member(role, active);
  }

  private static void rejectUnknownFields(
      Map<String, Object> body, Set<String> allowed, String message) {
    if (!allowed.containsAll(body.keySet())) {
      throw invalid("body", message);
    }
  }

  private static String parseName(Object value) {
    if (!(value instanceof String raw)
        || raw.isBlank()
        || raw.codePointCount(0, raw.length()) > 160) {
      throw invalid("name", "Usa un nombre de 1 a 160 caracteres.");
    }
    return raw.trim();
  }

  private static String parseTimezone(Object value) {
    if (!(value instanceof String raw)
        || raw.isBlank()
        || raw.codePointCount(0, raw.length()) > 80) {
      throw invalid("timezone", "Usa una zona horaria IANA válida de hasta 80 caracteres.");
    }
    String timezone = raw.trim();
    try {
      ZoneId.of(timezone);
    } catch (DateTimeException ex) {
      throw invalid("timezone", "Usa una zona horaria IANA válida.");
    }
    return timezone;
  }

  private static int parseUnitsPerCarton(Object value) {
    if (!(value instanceof Integer units) || units < 1 || units > 1000) {
      throw invalid("unitsPerCarton", "Usa un entero entre 1 y 1000.");
    }
    return units;
  }

  private static String parseCurrency(Object value) {
    if (!(value instanceof String currency) || !CURRENCY.matcher(currency).matches()) {
      throw invalid("currency", "Usa un código de moneda de tres letras mayúsculas.");
    }
    return currency;
  }

  private static ApiException invalid(String field, String message) {
    return ApiException.validationError(
        "Revisa los datos de la granja.",
        List.of(new ApiFieldError(field, message)));
  }
}
