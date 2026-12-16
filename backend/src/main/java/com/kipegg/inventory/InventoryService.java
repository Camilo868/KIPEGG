package com.kipegg.inventory;

import com.kipegg.api.common.DateRangeValidator;
import com.kipegg.api.common.EggGrade;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.inventory.InventoryRepository.InventoryAggregateRow;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Domain service for computing reconcilable egg inventory per lot and grade ({@code US-07})
 * and exposing stock checks for sales ({@code US-08}).
 */
@Service
public class InventoryService {

  private final InventoryRepository repository;
  private final FarmAccessService farmAccessService;

  public InventoryService(InventoryRepository repository, FarmAccessService farmAccessService) {
    this.repository = repository;
    this.farmAccessService = farmAccessService;
  }

  /**
   * Computes egg inventory balances as of {@code asOf}, optionally scoped to {@code [from, asOf]}
   * for movement totals and filtered by {@code lotId} and/or {@code grade}.
   */
  @Transactional(readOnly = true)
  public InventoryResponse getInventory(
      UUID farmId,
      AuthenticatedUser user,
      LocalDate asOf,
      LocalDate from,
      UUID lotId,
      EggGrade grade) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    DateRangeValidator.validateOptionalRange(from, asOf);

    if (lotId != null && !repository.lotExistsInFarm(farmId, lotId)) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }

    ensureReconciled(farmId, asOf, grade);

    List<InventoryLineResponse> items = repository.findInventory(farmId, asOf, from, lotId, grade)
        .stream()
        .sorted(Comparator
            .comparing((InventoryAggregateRow row) -> row.lotId().toString())
            .thenComparing(InventoryAggregateRow::grade))
        .map(InventoryService::toLineResponse)
        .toList();

    return new InventoryResponse(asOf, from, items);
  }

  /**
   * Verifies that all confirmed sales up to {@code asOf} (and matching {@code grade} if provided)
   * have complete lot allocations, throwing {@code 409 INVENTORY_RECONCILIATION_REQUIRED} otherwise.
   */
  @Transactional(readOnly = true)
  public void ensureReconciled(UUID farmId, LocalDate asOf, EggGrade grade) {
    if (repository.hasUnallocatedConfirmedSales(farmId, asOf, grade)) {
      throw ApiException.conflict(
          "INVENTORY_RECONCILIATION_REQUIRED",
          "Existen ventas históricas sin asignación completa por lote que requieren conciliación.");
    }
  }

  /**
   * Returns cumulative available stock for {@code (lotId, grade)} up to {@code asOf}.
   * Intended for {@code US-08} inside a transaction holding lot row locks.
   */
  @Transactional(readOnly = true)
  public int getAvailableStock(UUID farmId, UUID lotId, EggGrade grade, LocalDate asOf) {
    long available = repository.findAvailableStock(farmId, lotId, grade, asOf);
    if (available < 0) {
      throw ApiException.conflict(
          "INVENTORY_RECONCILIATION_REQUIRED",
          "El inventario del lote presenta un saldo negativo y requiere conciliación.");
    }
    return Math.toIntExact(available);
  }

  private static InventoryLineResponse toLineResponse(InventoryAggregateRow row) {
    if (row.available() < 0) {
      throw ApiException.conflict(
          "INVENTORY_RECONCILIATION_REQUIRED",
          "El inventario calculado presenta un saldo negativo y requiere conciliación.");
    }
    return new InventoryLineResponse(
        row.lotId(),
        row.grade(),
        Math.toIntExact(row.produced()),
        Math.toIntExact(row.sold()),
        Math.toIntExact(row.available()));
  }
}
