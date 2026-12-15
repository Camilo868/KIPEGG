package com.kipegg.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kipegg.api.HealthController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Contract tests for PostgreSQL schema migrations (V1 -> V2), seed idempotency,
 * pre-V2 historical reconciliation checks, and Spring Boot schema validation.
 */
@SpringBootTest
class DatabaseMigrationContractTest {

  private static final List<String> EXPECTED_TABLES = List.of(
      "farm",
      "app_user",
      "farm_user",
      "lot",
      "population_event",
      "daily_record",
      "egg_grade",
      "sale",
      "sale_item",
      "sale_allocation",
      "expense",
      "audit_event",
      "api_idempotency",
      "assistant_thread",
      "assistant_message");

  private static final List<String> EXPECTED_INDEXES = List.of(
      "idx_daily_record_lot_date",
      "idx_population_event_lot_date",
      "idx_expense_farm_date",
      "idx_sale_farm_date",
      "ux_population_transfer_leg",
      "idx_sale_allocation_lot",
      "idx_audit_farm_time",
      "idx_assistant_thread_creator",
      "idx_assistant_message_thread");

  @Autowired
  private DataSource dataSource;

  @Autowired
  private Environment environment;

  @Autowired
  private HealthController healthController;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    Map<String, String> envFile = loadDotEnvIfPresent();
    registry.add("spring.datasource.url", () -> resolveSetting(
        "DATABASE_URL", envFile, "jdbc:postgresql://localhost:5432/kipegg"));
    registry.add("spring.datasource.username", () -> resolveSetting(
        "DATABASE_USERNAME", envFile, "kipegg"));
    registry.add("spring.datasource.password", () -> resolveSetting(
        "DATABASE_PASSWORD", envFile, "kipegg_local_password"));
  }

  @Test
  void contextLoadsWithValidateModeAndAppliedFlywayMigrations() throws Exception {
    assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    assertThat(environment.getProperty("spring.flyway.enabled", Boolean.class)).isTrue();
    assertThat(healthController.health()).containsEntry("status", "ok");

    try (Connection connection = dataSource.getConnection();
        Statement stmt = connection.createStatement();
        ResultSet rs = stmt.executeQuery(
            "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank")) {
      assertThat(rs.next()).isTrue();
      assertThat(rs.getString("version")).isEqualTo("1");
      assertThat(rs.getBoolean("success")).isTrue();
      assertThat(rs.next()).isTrue();
      assertThat(rs.getString("version")).isEqualTo("2");
      assertThat(rs.getBoolean("success")).isTrue();
    }
  }

  @Test
  void cleanMigrationFromEmptySchemaMeetsContractAndSeedIsIdempotent() throws Exception {
    withIsolatedSchema("clean", schema -> {
      migrateSchema(schema, null);
      withSchemaConnection(schema, conn -> {
        assertSchemaTablesAndTypes(conn, schema);
        assertSqlContractChecksPass(conn);
        assertDevSeedIsIdempotent(conn);
      });
    });
  }

  @Test
  void upgradeFromV1PreservesLegacyDataReportsAnomaliesAndRejectsNewInvalidWrites()
      throws Exception {
    withIsolatedSchema("upgrade", schema -> {
      migrateSchema(schema, "1");

      UUID farmId = UUID.randomUUID();
      UUID lotId = UUID.randomUUID();
      withSchemaConnection(schema, conn -> seedLegacyV1Records(conn, farmId, lotId));

      migrateSchema(schema, null);

      withSchemaConnection(schema, conn -> {
        assertReconciliationCheckCounts(conn, 1, 1, 2);
        assertLegacyDefaultsAndPostV2Constraints(conn, farmId, lotId);
      });
    });
  }

  private void assertSchemaTablesAndTypes(Connection conn, String schema) throws SQLException {
    try (PreparedStatement stmt = conn.prepareStatement(
        "SELECT table_name FROM information_schema.tables WHERE table_schema = ? AND table_type = 'BASE TABLE'")) {
      stmt.setString(1, schema);
      try (ResultSet rs = stmt.executeQuery()) {
        List<String> actualTables = new java.util.ArrayList<>();
        while (rs.next()) {
          actualTables.add(rs.getString("table_name"));
        }
        assertThat(actualTables).containsAll(EXPECTED_TABLES);
      }
    }

    assertNumericScale(conn, schema, "sale", "total_amount", 14, 2);
    assertNumericScale(conn, schema, "sale_item", "unit_price", 14, 2);
    assertNumericScale(conn, schema, "expense", "amount", 14, 2);

    try (PreparedStatement stmt = conn.prepareStatement(
        "SELECT indexname FROM pg_indexes WHERE schemaname = ?")) {
      stmt.setString(1, schema);
      try (ResultSet rs = stmt.executeQuery()) {
        List<String> actualIndexes = new java.util.ArrayList<>();
        while (rs.next()) {
          actualIndexes.add(rs.getString("indexname"));
        }
        assertThat(actualIndexes).containsAll(EXPECTED_INDEXES);
      }
    }
  }

  private void assertNumericScale(
      Connection conn,
      String schema,
      String table,
      String column,
      int expectedPrecision,
      int expectedScale) throws SQLException {
    try (PreparedStatement stmt = conn.prepareStatement(
        "SELECT data_type, numeric_precision, numeric_scale FROM information_schema.columns "
            + "WHERE table_schema = ? AND table_name = ? AND column_name = ?")) {
      stmt.setString(1, schema);
      stmt.setString(2, table);
      stmt.setString(3, column);
      try (ResultSet rs = stmt.executeQuery()) {
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("data_type")).isEqualTo("numeric");
        assertThat(rs.getInt("numeric_precision")).isEqualTo(expectedPrecision);
        assertThat(rs.getInt("numeric_scale")).isEqualTo(expectedScale);
      }
    }
  }

  private void assertSqlContractChecksPass(Connection conn) throws IOException, SQLException {
    String contractSql = Files.readString(resolveRepoPath("backend/src/test/sql/operational_contract.sql"));
    conn.setAutoCommit(false);
    try (Statement stmt = conn.createStatement()) {
      stmt.execute(contractSql);
      conn.rollback();
    } finally {
      conn.setAutoCommit(true);
    }
  }

  private void assertDevSeedIsIdempotent(Connection conn) throws IOException, SQLException {
    String seedSql = Files.readString(resolveRepoPath("backend/src/main/resources/db/seed/dev_seed.sql"));
    try (Statement stmt = conn.createStatement()) {
      stmt.execute(seedSql);
      stmt.execute(seedSql);
    }

    assertThat(queryInt(conn, "SELECT COUNT(*) FROM farm")).isEqualTo(2);
    assertThat(queryInt(conn, "SELECT COUNT(*) FROM app_user")).isEqualTo(4);
    assertThat(queryInt(conn, "SELECT COUNT(DISTINCT role) FROM farm_user WHERE farm_id = '11111111-1111-4111-8111-111111111111'"))
        .isEqualTo(3);
    assertThat(queryInt(conn, "SELECT COUNT(*) FROM farm_user WHERE farm_id = '22222222-2222-4222-8222-222222222222'"))
        .isEqualTo(1);
    assertThat(queryInt(conn, "SELECT current_birds FROM lot WHERE farm_id = '11111111-1111-4111-8111-111111111111' AND code = 'LOT-A1'"))
        .isEqualTo(500);
    assertThat(queryInt(conn, "SELECT COUNT(*) FROM lot WHERE status = 'CLOSED'")).isEqualTo(1);
  }

  private void seedLegacyV1Records(Connection conn, UUID farmId, UUID lotId) throws SQLException {
    try (Statement stmt = conn.createStatement()) {
      stmt.execute(String.format(
          "INSERT INTO farm (id, name) VALUES ('%s', 'Granja Legacy V1')", farmId));
      stmt.execute(String.format(
          "INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds) "
              + "VALUES ('%s', '%s', 'L-V1', DATE '2026-11-01', 300, 300)",
          lotId, farmId));
      stmt.execute(String.format(
          "INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs) "
              + "VALUES ('%s', DATE '2026-11-02', 25.00, 100, 5)",
          lotId));
      stmt.execute(String.format(
          "INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs) "
              + "VALUES ('%s', DATE '2026-11-03', 25.00, 10, 12)",
          lotId));

      UUID saleId = UUID.randomUUID();
      stmt.execute(String.format(
          "INSERT INTO sale (id, farm_id, sale_date, customer_name, total_amount) "
              + "VALUES ('%s', '%s', DATE '2026-11-03', 'Cliente V1', 30000.00)",
          saleId, farmId));
      stmt.execute(String.format(
          "INSERT INTO sale_item (sale_id, grade, cartons, units, unit_price) "
              + "VALUES ('%s', 'A', 1, 30, 800.00), ('%s', 'EXTRA', 1, 10, 600.00)",
          saleId, saleId));
    }
  }

  private void assertReconciliationCheckCounts(
      Connection conn,
      int expectedCrackedGtTotal,
      int expectedInvalidGrade,
      int expectedUnallocated) throws IOException, SQLException {
    String fullSql = Files.readString(resolveRepoPath("backend/src/test/sql/pre_v2_reconciliation_check.sql"));
    String summaryQuery = fullSql.split(";")[0];
    try (Statement stmt = conn.createStatement();
        ResultSet rs = stmt.executeQuery(summaryQuery)) {
      assertThat(rs.next()).isTrue();
      assertThat(rs.getInt("daily_records_cracked_gt_total")).isEqualTo(expectedCrackedGtTotal);
      assertThat(rs.getInt("sale_items_invalid_grade")).isEqualTo(expectedInvalidGrade);
      assertThat(rs.getInt("sale_items_unallocated_or_mismatched")).isEqualTo(expectedUnallocated);
    }
  }

  private void assertLegacyDefaultsAndPostV2Constraints(
      Connection conn,
      UUID farmId,
      UUID lotId) throws SQLException {
    try (PreparedStatement stmt = conn.prepareStatement(
        "SELECT currency, units_per_carton FROM farm WHERE id = ?")) {
      stmt.setObject(1, farmId);
      try (ResultSet rs = stmt.executeQuery()) {
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("currency")).isEqualTo("COP");
        assertThat(rs.getInt("units_per_carton")).isEqualTo(30);
      }
    }

    assertThat(queryInt(conn, "SELECT COUNT(*) FROM daily_record")).isEqualTo(2);
    assertThat(queryInt(conn, "SELECT COUNT(*) FROM sale WHERE status = 'CONFIRMED'")).isEqualTo(1);

    assertThatThrownBy(() -> {
      try (Statement stmt = conn.createStatement()) {
        stmt.execute(String.format(
            "INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs) "
                + "VALUES ('%s', DATE '2026-12-15', 10.00, 5, 6)",
            lotId));
      }
    }).isInstanceOf(SQLException.class);
  }

  private int queryInt(Connection conn, String sql) throws SQLException {
    try (Statement stmt = conn.createStatement();
        ResultSet rs = stmt.executeQuery(sql)) {
      assertThat(rs.next()).isTrue();
      return rs.getInt(1);
    }
  }

  @FunctionalInterface
  private interface ThrowingConsumer<T> {
    void accept(T value) throws Exception;
  }

  private void withIsolatedSchema(String prefix, ThrowingConsumer<String> action) throws Exception {
    String schema = newIsolatedSchemaName(prefix);
    createSchema(schema);
    try {
      action.accept(schema);
    } finally {
      dropSchema(schema);
    }
  }

  private void withSchemaConnection(String schema, ThrowingConsumer<Connection> action)
      throws Exception {
    try (Connection conn = dataSource.getConnection()) {
      try (Statement stmt = conn.createStatement()) {
        stmt.execute("SET search_path TO " + schema + ", public");
      }
      try {
        action.accept(conn);
      } finally {
        try (Statement stmt = conn.createStatement()) {
          stmt.execute("RESET search_path");
        }
      }
    }
  }

  private void migrateSchema(String schema, String targetVersion) {
    var config = Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .schemas(schema)
        .defaultSchema(schema)
        .createSchemas(false);
    if (targetVersion != null) {
      config.target(targetVersion);
    }
    config.load().migrate();
  }

  private void createSchema(String schema) throws SQLException {
    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement()) {
      stmt.execute("CREATE SCHEMA " + schema);
    }
  }

  private void dropSchema(String schema) throws SQLException {
    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement()) {
      stmt.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }
  }

  private static String newIsolatedSchemaName(String prefix) {
    return "us16_" + prefix + "_" + UUID.randomUUID().toString().replace("-", "");
  }

  private static Path resolveRepoPath(String relativeToRepoRoot) {
    Path direct = Path.of(relativeToRepoRoot);
    if (Files.exists(direct)) {
      return direct;
    }
    Path fromBackend = Path.of("..").resolve(relativeToRepoRoot);
    if (Files.exists(fromBackend)) {
      return fromBackend;
    }
    throw new IllegalStateException("File not found from working directory: " + relativeToRepoRoot);
  }

  private static String resolveSetting(String key, Map<String, String> envFile, String fallback) {
    String processEnv = System.getenv(key);
    if (processEnv != null && !processEnv.isBlank()) {
      return processEnv;
    }
    String fromFile = envFile.get(key);
    return (fromFile != null && !fromFile.isBlank()) ? fromFile : fallback;
  }

  private static Map<String, String> loadDotEnvIfPresent() {
    Map<String, String> values = new HashMap<>();
    Path dotEnv = Files.exists(Path.of(".env")) ? Path.of(".env") : Path.of("..", ".env");
    if (!Files.exists(dotEnv)) {
      return values;
    }
    try {
      for (String rawLine : Files.readAllLines(dotEnv)) {
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith("#")) {
          continue;
        }
        int eqIndex = line.indexOf('=');
        if (eqIndex <= 0) {
          continue;
        }
        String key = line.substring(0, eqIndex).trim();
        String value = stripMatchingQuotes(line.substring(eqIndex + 1).trim());
        values.put(key, value);
      }
    } catch (IOException ignored) {
      return values;
    }
    return values;
  }

  private static String stripMatchingQuotes(String value) {
    if (value.length() >= 2
        && ((value.startsWith("\"") && value.endsWith("\""))
            || (value.startsWith("'") && value.endsWith("'")))) {
      return value.substring(1, value.length() - 1);
    }
    return value;
  }
}
