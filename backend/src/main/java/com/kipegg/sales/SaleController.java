package com.kipegg.sales;

import com.kipegg.api.common.CursorPage;
import com.kipegg.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for listing, creating, inspecting, and voiding farm sales ({@code US-08}). */
@RestController
@RequestMapping("/api/v1/farms/{farmId}/sales")
public class SaleController {

  private final SaleService saleService;

  public SaleController(SaleService saleService) {
    this.saleService = saleService;
  }

  @GetMapping
  public CursorPage<SaleResponse> listSales(
      @PathVariable UUID farmId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return saleService.listSales(farmId, user, from, to, cursor, limit);
  }

  @PostMapping
  public ResponseEntity<SaleResponse> createSale(
      @PathVariable UUID farmId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody SaleInput input,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    SaleResponse created = saleService.createSale(farmId, user, idempotencyKey, input);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @GetMapping("/{saleId}")
  public SaleResponse getSale(
      @PathVariable UUID farmId,
      @PathVariable UUID saleId,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return saleService.getSale(farmId, saleId, user);
  }

  @PostMapping("/{saleId}/void")
  public SaleResponse voidSale(
      @PathVariable UUID farmId,
      @PathVariable UUID saleId,
      @RequestHeader("Idempotency-Key") UUID idempotencyKey,
      @Valid @RequestBody VoidSaleRequest request,
      Authentication authentication) {
    AuthenticatedUser user = AuthenticatedUser.fromAuthentication(authentication);
    return saleService.voidSale(farmId, saleId, user, idempotencyKey, request);
  }
}
