package com.kipegg.reports;

import com.kipegg.security.AuthenticatedUser;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/farms/{farmId}/reports/comparison")
public class ComparisonController {
  private final ComparisonService reports;

  public ComparisonController(ComparisonService reports) {
    this.reports = reports;
  }

  @GetMapping
  public ComparisonService.Comparison compare(
      @PathVariable UUID farmId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) UUID lotId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate compareFrom,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate compareTo,
      @RequestParam(required = false) UUID compareLotId,
      Authentication authentication) {
    var baseline = new ComparisonService.Scope(from, to, lotId);
    var comparison = new ComparisonService.Scope(compareFrom, compareTo,
        compareLotId == null ? lotId : compareLotId);
    return reports.compare(farmId, AuthenticatedUser.fromAuthentication(authentication), baseline, comparison);
  }
}
