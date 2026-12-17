package com.kipegg.audit;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.DateRangeValidator;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.audit.AuditRepository.AuditCursor;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Domain service for owner-only farm audit event queries ({@code US-17}). */
@Service
public class AuditService {

  private final AuditRepository repository;
  private final FarmAccessService farmAccessService;

  public AuditService(AuditRepository repository, FarmAccessService farmAccessService) {
    this.repository = repository;
    this.farmAccessService = farmAccessService;
  }

  /**
   * Lists farm audit events within the inclusive operational date range {@code [from, to]}
   * interpreted in {@code farm.timezone}, strictly restricted to {@link Role#OWNER}.
   */
  @Transactional(readOnly = true)
  public CursorPage<AuditEventResponse> listEvents(
      UUID farmId,
      AuthenticatedUser user,
      LocalDate from,
      LocalDate to,
      String cursor,
      Integer limit) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER);
    DateRangeValidator.validateInclusive(from, to);

    int normalizedLimit = CursorCodec.normalizeLimit(limit);
    String scope = cursorScope(user.userId(), farmId, from, to);
    AuditCursor decodedCursor = decodeCursor(cursor, scope);

    ZoneId farmZone = resolveFarmZone(farmId);
    Instant fromInclusive = from.atStartOfDay(farmZone).toInstant();
    Instant toExclusive = to.plusDays(1).atStartOfDay(farmZone).toInstant();

    List<AuditEventResponse> rows = repository.findEvents(
        farmId, fromInclusive, toExclusive, decodedCursor, normalizedLimit + 1);

    boolean hasMore = rows.size() > normalizedLimit;
    List<AuditEventResponse> items = hasMore ? rows.subList(0, normalizedLimit) : rows;
    String nextCursor = hasMore ? encodeCursor(scope, items.getLast()) : null;
    return new CursorPage<>(items, nextCursor);
  }

  private ZoneId resolveFarmZone(UUID farmId) {
    String timezone = repository.findFarmTimezone(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe o no está disponible."));
    return ZoneId.of(timezone);
  }

  private static String cursorScope(UUID userId, UUID farmId, LocalDate from, LocalDate to) {
    return "audit:" + userId + ":" + farmId + ":" + from + ":" + to;
  }

  private static String encodeCursor(String scope, AuditEventResponse last) {
    return CursorCodec.encode(scope + "|" + last.createdAt() + "|" + last.id());
  }

  private static AuditCursor decodeCursor(String cursor, String expectedScope) {
    String decoded = CursorCodec.decode(cursor);
    if (decoded == null) {
      return null;
    }
    String[] parts = decoded.split("\\|", -1);
    if (parts.length != 3 || !expectedScope.equals(parts[0])) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      return new AuditCursor(Instant.parse(parts[1]), UUID.fromString(parts[2]));
    } catch (DateTimeParseException | IllegalArgumentException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }
}
