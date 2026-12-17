package com.kipegg.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Shared PostgreSQL datasource property resolver for integration tests. */
public final class TestPostgresProperties {

  private TestPostgresProperties() {}

  public static void register(DynamicPropertyRegistry registry) {
    Map<String, String> envFile = loadDotEnvIfPresent();
    registry.add("spring.datasource.url", () -> resolveSetting(
        "DATABASE_URL", envFile, "jdbc:postgresql://localhost:5432/kipegg"));
    registry.add("spring.datasource.username", () -> resolveSetting(
        "DATABASE_USERNAME", envFile, "kipegg"));
    registry.add("spring.datasource.password", () -> resolveSetting(
        "DATABASE_PASSWORD", envFile, "kipegg_local_password"));
    // Each test class with @DynamicPropertySource builds its own Hikari pool; keep idle connections bounded.
    registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
  }

  public static Path resolveRepoPath(String relativeToRepoRoot) {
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
