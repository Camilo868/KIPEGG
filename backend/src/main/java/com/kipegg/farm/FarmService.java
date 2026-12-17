package com.kipegg.farm;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.audit.AuditRecorder;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import com.kipegg.security.FarmMembership;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Transactional use cases for US-02 farm configuration and membership management. */
@Service
public class FarmService {

  private final FarmRepository repository;
  private final FarmAccessService access;
  private final AuditRecorder audit;

  public FarmService(FarmRepository repository, FarmAccessService access, AuditRecorder audit) {
    this.repository = repository;
    this.access = access;
    this.audit = audit;
  }

  @Transactional
  public FarmResponse create(AuthenticatedUser user, Map<String, Object> body) {
    FarmInputs.Create input = FarmInputs.parseCreate(body);
    FarmRepository.FarmRow farm = repository.insertFarm(
        input.name(), input.timezone(), input.unitsPerCarton(), input.currency());
    repository.insertOwner(farm.id(), user.userId());
    audit.record(
        farm.id(),
        user,
        "FARM_CREATED",
        "FARM",
        farm.id(),
        Map.of(
            "name", farm.name(),
            "timezone", farm.timezone(),
            "unitsPerCarton", farm.unitsPerCarton(),
            "currency", farm.currency()));
    return toResponse(farm, Role.OWNER);
  }

  @Transactional(readOnly = true)
  public FarmResponse get(UUID farmId, AuthenticatedUser user) {
    FarmMembership membership = access.requireRole(
        farmId, user.userId(), Role.OWNER, Role.ADMIN, Role.OPERATOR);
    FarmRepository.FarmRow farm = repository.findFarm(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe."));
    return toResponse(farm, membership.role());
  }

  @Transactional
  public FarmResponse update(UUID farmId, AuthenticatedUser user, Map<String, Object> body) {
    access.requireRole(farmId, user.userId(), Role.OWNER);
    FarmInputs.Update input = FarmInputs.parseUpdate(body);
    FarmRepository.FarmRow current = repository.lockFarm(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe."));
    if (input.isEmpty()) {
      return toResponse(current, Role.OWNER);
    }

    String name = input.name() == null ? current.name() : input.name();
    String timezone = input.timezone() == null ? current.timezone() : input.timezone();
    int unitsPerCarton = input.unitsPerCarton() == null
        ? current.unitsPerCarton()
        : input.unitsPerCarton();

    Map<String, Object> changes = new LinkedHashMap<>();
    if (!name.equals(current.name())) {
      changes.put("name", Map.of("from", current.name(), "to", name));
    }
    if (!timezone.equals(current.timezone())) {
      changes.put("timezone", Map.of("from", current.timezone(), "to", timezone));
    }
    if (unitsPerCarton != current.unitsPerCarton()) {
      changes.put("unitsPerCarton",
          Map.of("from", current.unitsPerCarton(), "to", unitsPerCarton));
    }

    if (!changes.isEmpty()) {
      repository.updateFarm(farmId, name, timezone, unitsPerCarton);
      audit.record(
          farmId,
          user,
          "FARM_UPDATED",
          "FARM",
          farmId,
          Map.of("changes", changes));
    }
    FarmRepository.FarmRow updated = new FarmRepository.FarmRow(
        current.id(), name, timezone, unitsPerCarton, current.currency(), current.createdAt());
    return toResponse(updated, Role.OWNER);
  }

  @Transactional(readOnly = true)
  public CursorPage<MemberResponse> listMembers(
      UUID farmId, AuthenticatedUser user, String cursor, Integer limit) {
    access.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    int size = CursorCodec.normalizeLimit(limit);
    String scope = "members:" + user.userId() + ":" + farmId;
    UUID after = decodeCursor(cursor, scope);
    List<MemberResponse> members = repository.listMembers(farmId, after, size + 1)
        .stream()
        .map(row -> new MemberResponse(row.userId(), row.username(), row.role(), row.active()))
        .toList();
    return page(members, size, scope, MemberResponse::userId);
  }

  @Transactional
  public MemberResponse setMember(
      UUID farmId, UUID targetUserId, AuthenticatedUser actor, Map<String, Object> body) {
    access.requireRole(farmId, actor.userId(), Role.OWNER);
    FarmInputs.Member input = FarmInputs.parseMember(body);
    repository.lockFarm(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe."));
    String username = repository.findUsername(targetUserId)
        .orElseThrow(() -> ApiException.notFound("La cuenta de usuario no existe."));
    FarmRepository.MembershipState previous = repository.findMembership(farmId, targetUserId)
        .orElse(null);

    if (previous != null && previous.role() == input.role() && previous.active() == input.active()) {
      return new MemberResponse(targetUserId, username, input.role(), input.active());
    }

    repository.upsertMembership(farmId, targetUserId, input.role(), input.active());
    if (repository.countActiveOwners(farmId) == 0) {
      throw ApiException.conflict(
          "LAST_ACTIVE_OWNER_REQUIRED",
          "La granja debe conservar al menos un dueño activo.");
    }

    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("userId", targetUserId);
    detail.put("username", username);
    detail.put("role", input.role().name());
    detail.put("active", input.active());
    if (previous != null) {
      detail.put("previousRole", previous.role().name());
      detail.put("previousActive", previous.active());
    }
    audit.record(
        farmId,
        actor,
        "FARM_MEMBER_UPDATED",
        "FARM_USER",
        targetUserId,
        detail);
    return new MemberResponse(targetUserId, username, input.role(), input.active());
  }

  private static FarmResponse toResponse(FarmRepository.FarmRow farm, Role role) {
    return new FarmResponse(
        farm.id(),
        farm.name(),
        farm.timezone(),
        farm.unitsPerCarton(),
        farm.currency(),
        role,
        farm.createdAt());
  }

  private static UUID decodeCursor(String cursor, String scope) {
    String value = CursorCodec.decode(cursor);
    if (value == null) {
      return null;
    }
    String prefix = scope + ":";
    if (!value.startsWith(prefix)) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      return UUID.fromString(value.substring(prefix.length()));
    } catch (IllegalArgumentException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }

  private static <T> CursorPage<T> page(
      List<T> rows, int limit, String scope, Function<T, UUID> id) {
    if (rows.size() <= limit) {
      return new CursorPage<>(rows, null);
    }
    List<T> items = rows.subList(0, limit);
    return new CursorPage<>(items, CursorCodec.encode(scope + ":" + id.apply(items.getLast())));
  }
}
