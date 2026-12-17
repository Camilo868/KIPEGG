package com.kipegg.reports;

import com.kipegg.dashboard.DashboardMetrics;
import com.kipegg.dashboard.DashboardService;
import com.kipegg.security.AuthenticatedUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ComparisonService {
  private final DashboardService dashboard;

  public ComparisonService(DashboardService dashboard) {
    this.dashboard = dashboard;
  }

  // Both reads use the same PostgreSQL snapshot during concurrent operational writes.
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Comparison compare(UUID farmId, AuthenticatedUser user, Scope first, Scope second) {
    DashboardMetrics baseline = dashboard.get(farmId, user, first.from(), first.to(), first.lotId());
    DashboardMetrics comparison = first.equals(second) ? baseline
        : dashboard.get(farmId, user, second.from(), second.to(), second.lotId());
    return new Comparison(Instant.now(), baseline, comparison);
  }

  public record Scope(LocalDate from, LocalDate to, UUID lotId) {}

  public record Comparison(Instant generatedAt, DashboardMetrics baseline, DashboardMetrics comparison) {}
}
