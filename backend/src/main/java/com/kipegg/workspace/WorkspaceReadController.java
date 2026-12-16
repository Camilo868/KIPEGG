package com.kipegg.workspace;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only selectors for the contracted farm and lot filters. */
@RestController
public class WorkspaceReadController {
  private final JdbcTemplate jdbc;
  private final FarmAccessService access;

  public WorkspaceReadController(JdbcTemplate jdbc, FarmAccessService access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  @GetMapping("/api/v1/farms")
  public CursorPage<Farm> listFarms(Authentication authentication,
      @RequestParam(required = false) Integer limit, @RequestParam(required = false) String cursor) {
    UUID userId = AuthenticatedUser.fromAuthentication(authentication).userId();
    int size = CursorCodec.normalizeLimit(limit);
    String scope = "farms:" + userId;
    UUID after = decode(cursor, scope);
    List<Farm> farms = jdbc.query("""
        SELECT f.id, f.name, f.timezone, f.units_per_carton, f.currency, u.role, f.created_at
        FROM farm f JOIN farm_user u ON u.farm_id = f.id
        WHERE u.user_id = ? AND u.active AND (CAST(? AS uuid) IS NULL OR f.id > ?)
        ORDER BY f.id LIMIT ?
        """, (rs, row) -> new Farm(rs.getObject("id", UUID.class), rs.getString("name"),
        rs.getString("timezone"), rs.getInt("units_per_carton"), rs.getString("currency"),
        Role.valueOf(rs.getString("role")), rs.getObject("created_at", OffsetDateTime.class)),
        userId, after, after, size + 1);
    return page(farms, size, scope, Farm::id);
  }

  @GetMapping("/api/v1/farms/{farmId}/lots")
  public CursorPage<Lot> listLots(@PathVariable UUID farmId, Authentication authentication,
      @RequestParam(required = false) Integer limit, @RequestParam(required = false) String cursor) {
    var user = AuthenticatedUser.fromAuthentication(authentication);
    access.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN, Role.OPERATOR);
    int size = CursorCodec.normalizeLimit(limit);
    String scope = "lots:" + user.userId() + ":" + farmId;
    UUID after = decode(cursor, scope);
    List<Lot> lots = jdbc.query("""
        SELECT id, farm_id, code, entry_date, initial_birds, current_birds, status, closed_at, close_reason
        FROM lot WHERE farm_id = ? AND (CAST(? AS uuid) IS NULL OR id > ?)
        ORDER BY id LIMIT ?
        """, (rs, row) -> new Lot(rs.getObject("id", UUID.class), rs.getObject("farm_id", UUID.class),
        rs.getString("code"), rs.getObject("entry_date", LocalDate.class), rs.getInt("initial_birds"),
        rs.getInt("current_birds"), rs.getString("status"), rs.getObject("closed_at", OffsetDateTime.class),
        rs.getString("close_reason")), farmId, after, after, size + 1);
    return page(lots, size, scope, Lot::id);
  }

  private static UUID decode(String cursor, String scope) {
    String value = CursorCodec.decode(cursor);
    if (value == null) return null;
    String prefix = scope + ":";
    if (!value.startsWith(prefix)) throw ApiException.badRequest("El cursor de paginación es inválido.");
    try {
      return UUID.fromString(value.substring(prefix.length()));
    } catch (IllegalArgumentException exception) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }

  private static <T> CursorPage<T> page(List<T> rows, int limit, String scope, Function<T, UUID> id) {
    if (rows.size() <= limit) return new CursorPage<>(rows, null);
    List<T> items = rows.subList(0, limit);
    return new CursorPage<>(items, CursorCodec.encode(scope + ":" + id.apply(items.getLast())));
  }

  public record Farm(UUID id, String name, String timezone, int unitsPerCarton, String currency,
                     Role role, OffsetDateTime createdAt) {}

  public record Lot(UUID id, UUID farmId, String code, LocalDate entryDate, int initialBirds,
                    int currentBirds, String status, OffsetDateTime closedAt, String closeReason) {}
}
