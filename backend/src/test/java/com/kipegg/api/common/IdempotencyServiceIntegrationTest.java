package com.kipegg.api.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kipegg.api.error.ApiException;
import com.kipegg.support.TestPostgresProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** Integration tests for {@link IdempotencyService} against PostgreSQL {@code api_idempotency}. */
@SpringBootTest
class IdempotencyServiceIntegrationTest {

  @Autowired
  private IdempotencyService idempotencyService;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @DynamicPropertySource
  static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
    TestPostgresProperties.register(registry);
  }

  private record SampleCreated(UUID id, int total) {}

  @Test
  @Transactional
  void storesReplaysAndDetectsReusedIdempotencyKeyAcrossPayloads() {
    UUID farmId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID key = UUID.randomUUID();
    String operation = "POST /api/v1/farms/{farmId}/daily-records";

    jdbcTemplate.update("INSERT INTO farm (id, name) VALUES (?, ?)", farmId, "Farm Idem");
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, password_hash) VALUES (?, ?, 'hash')",
        userId,
        "idem_user_" + userId);
    jdbcTemplate.update(
        "INSERT INTO farm_user (farm_id, user_id, role, active) VALUES (?, ?, 'OPERATOR', true)",
        farmId,
        userId);

    Map<String, Object> firstPayload = new LinkedHashMap<>();
    firstPayload.put("eggsTotal", 410);
    firstPayload.put("crackedEggs", 7);

    Map<String, Object> equivalentReorderedPayload = new LinkedHashMap<>();
    equivalentReorderedPayload.put("crackedEggs", 7);
    equivalentReorderedPayload.put("eggsTotal", 410);

    Map<String, Object> modifiedPayload = new LinkedHashMap<>();
    modifiedPayload.put("eggsTotal", 411);
    modifiedPayload.put("crackedEggs", 7);

    AtomicInteger invocations = new AtomicInteger();
    UUID createdId = UUID.randomUUID();

    var first = idempotencyService.execute(
        farmId,
        userId,
        operation,
        key,
        firstPayload,
        HttpStatus.CREATED,
        SampleCreated.class,
        () -> {
          invocations.incrementAndGet();
          return new SampleCreated(createdId, 410);
        });

    assertThat(first.replayed()).isFalse();
    assertThat(first.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(first.body()).isEqualTo(new SampleCreated(createdId, 410));
    assertThat(invocations.get()).isEqualTo(1);

    var replay = idempotencyService.execute(
        farmId,
        userId,
        operation,
        key,
        equivalentReorderedPayload,
        HttpStatus.CREATED,
        SampleCreated.class,
        () -> {
          invocations.incrementAndGet();
          return new SampleCreated(UUID.randomUUID(), 999);
        });

    assertThat(replay.replayed()).isTrue();
    assertThat(replay.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(replay.body()).isEqualTo(new SampleCreated(createdId, 410));
    assertThat(invocations.get()).isEqualTo(1);

    assertThatThrownBy(() -> idempotencyService.execute(
        farmId,
        userId,
        operation,
        key,
        modifiedPayload,
        HttpStatus.CREATED,
        SampleCreated.class,
        () -> {
          invocations.incrementAndGet();
          return new SampleCreated(UUID.randomUUID(), 411);
        }))
        .isInstanceOfSatisfying(ApiException.class, ex -> {
          assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
          assertThat(ex.getCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        });

    assertThat(invocations.get()).isEqualTo(1);
  }
}
