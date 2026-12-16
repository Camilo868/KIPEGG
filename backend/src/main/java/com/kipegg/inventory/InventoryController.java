package com.kipegg.inventory;

import com.kipegg.api.common.EggGrade;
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

/** REST controller for querying egg inventory balances ({@code US-07}). */
@RestController
@RequestMapping("/api/v1/farms/{farmId}/inventory")
public class InventoryController {

  private final InventoryService inventoryService;

  public InventoryController(InventoryService inventoryService) {
    this.inventoryService = inventoryService;
  }

  @GetMapping
  public InventoryResponse getInventory(
      @PathVariable UUID farmId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) UUID lotId,
      @RequestParam(required = false) EggGrade grade,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return inventoryService.getInventory(farmId, user, asOf, from, lotId, grade);
  }
}
