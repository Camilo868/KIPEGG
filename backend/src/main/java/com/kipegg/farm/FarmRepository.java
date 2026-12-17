package com.kipegg.farm;

import com.kipegg.api.common.Role;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC persistence for US-02 farm configuration and membership operations. */
@Repository
public class FarmRepository {

  private final JdbcTemplate db;

  public FarmRepository(JdbcTemplate db) {
    this.db = db;
  }

  record FarmRow(
      UUID id,
      String name,
      String timezone,
      int unitsPerCarton,
      String currency,
      OffsetDateTime createdAt) {}

  record MemberRow(UUID userId, String username, Role role, boolean active) {}

  record MembershipState(Role role, boolean active) {}

  FarmRow insertFarm(String name, String timezone, int unitsPerCarton, String currency) {
    return db.query(
            """
            INSERT INTO farm (name, timezone, units_per_carton, currency)
            VALUES (?, ?, ?, ?)
            RETURNING id, name, timezone, units_per_carton, currency, created_at
            """,
            (rs, row) -> new FarmRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("timezone"),
                rs.getInt("units_per_carton"),
                rs.getString("currency"),
                rs.getObject("created_at", OffsetDateTime.class)),
            name, timezone, unitsPerCarton, currency)
        .stream()
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("No se pudo crear la granja."));
  }

  void insertOwner(UUID farmId, UUID userId) {
    db.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OWNER', true)",
        farmId, userId);
  }

  Optional<FarmRow> findFarm(UUID farmId) {
    return db.query(
            """
            SELECT id, name, timezone, units_per_carton, currency, created_at
            FROM farm WHERE id = ?
            """,
            (rs, row) -> new FarmRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("timezone"),
                rs.getInt("units_per_carton"),
                rs.getString("currency"),
                rs.getObject("created_at", OffsetDateTime.class)),
            farmId)
        .stream()
        .findFirst();
  }

  Optional<FarmRow> lockFarm(UUID farmId) {
    return db.query(
            """
            SELECT id, name, timezone, units_per_carton, currency, created_at
            FROM farm WHERE id = ? FOR UPDATE
            """,
            (rs, row) -> new FarmRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("timezone"),
                rs.getInt("units_per_carton"),
                rs.getString("currency"),
                rs.getObject("created_at", OffsetDateTime.class)),
            farmId)
        .stream()
        .findFirst();
  }

  void updateFarm(UUID farmId, String name, String timezone, int unitsPerCarton) {
    db.update(
        "UPDATE farm SET name = ?, timezone = ?, units_per_carton = ? WHERE id = ?",
        name, timezone, unitsPerCarton, farmId);
  }

  Optional<String> findUsername(UUID userId) {
    return db.query(
            "SELECT username FROM app_user WHERE id = ?",
            (rs, row) -> rs.getString("username"),
            userId)
        .stream()
        .findFirst();
  }

  Optional<MembershipState> findMembership(UUID farmId, UUID userId) {
    return db.query(
            "SELECT role, active FROM farm_user WHERE farm_id = ? AND user_id = ?",
            (rs, row) -> new MembershipState(
                Role.valueOf(rs.getString("role")),
                rs.getBoolean("active")),
            farmId, userId)
        .stream()
        .findFirst();
  }

  void upsertMembership(UUID farmId, UUID userId, Role role, boolean active) {
    db.update(
        """
        INSERT INTO farm_user (farm_id, user_id, role, active)
        VALUES (?, ?, ?, ?)
        ON CONFLICT (farm_id, user_id)
        DO UPDATE SET role = EXCLUDED.role, active = EXCLUDED.active
        """,
        farmId, userId, role.name(), active);
  }

  int countActiveOwners(UUID farmId) {
    Integer count = db.queryForObject(
        "SELECT COUNT(*) FROM farm_user WHERE farm_id = ? AND role = 'OWNER' AND active = true",
        Integer.class,
        farmId);
    return count == null ? 0 : count;
  }

  List<MemberRow> listMembers(UUID farmId, UUID after, int limit) {
    return db.query(
        """
        SELECT u.id, u.username, fu.role, fu.active
        FROM farm_user fu
        JOIN app_user u ON u.id = fu.user_id
        WHERE fu.farm_id = ? AND (CAST(? AS uuid) IS NULL OR fu.user_id > ?)
        ORDER BY fu.user_id
        LIMIT ?
        """,
        (rs, row) -> new MemberRow(
            rs.getObject("id", UUID.class),
            rs.getString("username"),
            Role.valueOf(rs.getString("role")),
            rs.getBoolean("active")),
        farmId, after, after, limit);
  }
}
