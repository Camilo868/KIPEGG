package com.kipegg.sales;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.DateRangeValidator;
import com.kipegg.api.common.EggGrade;
import com.kipegg.api.common.IdempotencyService;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.error.ApiFieldError;
import com.kipegg.audit.AuditRecorder;
import com.kipegg.inventory.InventoryService;
import com.kipegg.population.PopulationRepository;
import com.kipegg.population.PopulationRepository.LotSnapshot;
import com.kipegg.sales.SaleRepository.CreatedSaleHeader;
import com.kipegg.sales.SaleRepository.FarmContext;
import com.kipegg.sales.SaleRepository.SaleCursor;
import com.kipegg.sales.SaleRepository.SaleRecord;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Domain service for listing, creating, inspecting, and voiding farm egg sales ({@code US-08}).
 */
@Service
public class SaleService {

  private static final BigDecimal MAX_MONEY = new BigDecimal("999999999999.99");

  private final SaleRepository repository;
  private final PopulationRepository populationRepository;
  private final InventoryService inventoryService;
  private final FarmAccessService farmAccessService;
  private final IdempotencyService idempotencyService;
  private final AuditRecorder auditRecorder;
  private final Clock clock;

  @Autowired
  public SaleService(
      SaleRepository repository,
      PopulationRepository populationRepository,
      InventoryService inventoryService,
      FarmAccessService farmAccessService,
      IdempotencyService idempotencyService,
      AuditRecorder auditRecorder) {
    this(
        repository,
        populationRepository,
        inventoryService,
        farmAccessService,
        idempotencyService,
        auditRecorder,
        Clock.systemUTC());
  }

  SaleService(
      SaleRepository repository,
      PopulationRepository populationRepository,
      InventoryService inventoryService,
      FarmAccessService farmAccessService,
      IdempotencyService idempotencyService,
      AuditRecorder auditRecorder,
      Clock clock) {
    this.repository = repository;
    this.populationRepository = populationRepository;
    this.inventoryService = inventoryService;
    this.farmAccessService = farmAccessService;
    this.idempotencyService = idempotencyService;
    this.auditRecorder = auditRecorder;
    this.clock = clock;
  }

  private record LotGradeKey(UUID lotId, EggGrade grade) {}

  private record NormalizedSaleLine(
      EggGrade grade,
      int units,
      int cartons,
      BigDecimal unitPrice,
      List<SaleAllocationDto> allocations) {}

  private record NormalizedSaleInput(
      LocalDate saleDate,
      String customerName,
      String customerPhone,
      String purchaseLocation,
      List<NormalizedSaleLine> items) {}

  /** Lists farm sales within an inclusive date range using deterministic keyset pagination. */
  @Transactional(readOnly = true)
  public CursorPage<SaleResponse> listSales(
      UUID farmId,
      AuthenticatedUser user,
      LocalDate from,
      LocalDate to,
      String cursor,
      Integer limit) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    DateRangeValidator.validateInclusive(from, to);

    int normalizedLimit = CursorCodec.normalizeLimit(limit);
    SaleCursor decodedCursor = decodeCursor(cursor);

    List<SaleRecord> rows = repository.findSales(
        farmId, from, to, decodedCursor, normalizedLimit + 1);
    boolean hasMore = rows.size() > normalizedLimit;
    List<SaleRecord> pageRows = hasMore ? rows.subList(0, normalizedLimit) : rows;
    List<SaleResponse> items = pageRows.stream().map(SaleRecord::sale).toList();
    String nextCursor = hasMore ? encodeCursor(pageRows.getLast()) : null;
    return new CursorPage<>(items, nextCursor);
  }

  /** Retrieves a single sale belonging to {@code farmId}. */
  @Transactional(readOnly = true)
  public SaleResponse getSale(UUID farmId, UUID saleId, AuthenticatedUser user) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    return repository.findSale(farmId, saleId)
        .orElseThrow(() -> ApiException.notFound("La venta solicitada no existe en la granja."));
  }

  /**
   * Registers a new confirmed sale in a single transaction, locking assigned lots in UUID order,
   * verifying reconciled inventory stock, computing decimal totals server-side, and recording
   * an audit entry.
   */
  @Transactional
  public SaleResponse createSale(
      UUID farmId,
      AuthenticatedUser user,
      UUID idempotencyKey,
      SaleInput input) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    FarmContext farm = repository.findFarmContext(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe."));

    NormalizedSaleInput normalized = validateAndNormalize(input, farm);

    return idempotencyService.execute(
        farmId,
        user.userId(),
        "POST /sales",
        idempotencyKey,
        input,
        HttpStatus.CREATED,
        SaleResponse.class,
        () -> executeCreateSale(farmId, user, farm, normalized))
        .body();
  }

  /**
   * Voids a confirmed sale ({@code OWNER} only) so allocated stock is released back to inventory,
   * recording an audit entry with reason and trace identifier.
   */
  @Transactional
  public SaleResponse voidSale(
      UUID farmId,
      UUID saleId,
      AuthenticatedUser user,
      UUID idempotencyKey,
      VoidSaleRequest request) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER);
    String reason = request.reason().trim();
    if (reason.isEmpty()) {
      throw ApiException.validationError(
          "El motivo de anulación es obligatorio.",
          List.of(new ApiFieldError("reason", "El motivo de anulación no puede estar en blanco.")));
    }

    return idempotencyService.execute(
        farmId,
        user.userId(),
        "POST /sales/" + saleId + "/void",
        idempotencyKey,
        request,
        HttpStatus.OK,
        SaleResponse.class,
        () -> executeVoidSale(farmId, saleId, user, reason))
        .body();
  }

  private SaleResponse executeCreateSale(
      UUID farmId,
      AuthenticatedUser actor,
      FarmContext farm,
      NormalizedSaleInput input) {
    List<UUID> distinctLotIds = input.items().stream()
        .flatMap(line -> line.allocations().stream())
        .map(SaleAllocationDto::lotId)
        .distinct()
        .toList();

    Map<UUID, LotSnapshot> lockedLots = populationRepository.lockLotsInUuidOrder(
        farmId, distinctLotIds);
    if (lockedLots.size() != distinctLotIds.size()) {
      throw ApiException.notFound("Uno o más lotes asignados no existen en la granja.");
    }

    Set<EggGrade> grades = new HashSet<>();
    for (NormalizedSaleLine line : input.items()) {
      grades.add(line.grade());
    }
    for (EggGrade grade : grades) {
      inventoryService.ensureReconciled(farmId, input.saleDate(), grade);
    }

    Map<LotGradeKey, Integer> requestedByLotGrade = aggregateRequestedStock(input.items());
    for (Map.Entry<LotGradeKey, Integer> entry : requestedByLotGrade.entrySet()) {
      UUID lotId = entry.getKey().lotId();
      EggGrade grade = entry.getKey().grade();
      int requested = entry.getValue();
      int available = inventoryService.getAvailableStock(farmId, lotId, grade, input.saleDate());
      if (requested > available) {
        throw ApiException.conflict(
            "INSUFFICIENT_STOCK",
            "Stock insuficiente de huevos grado " + grade
                + " en el lote " + lotId
                + " (disponibles: " + available + ", solicitados: " + requested + ").");
      }
    }

    BigDecimal totalAmount = computeTotalAmount(input.items());

    CreatedSaleHeader header = repository.createSaleHeader(
        farmId,
        input.saleDate(),
        input.customerName(),
        input.customerPhone(),
        input.purchaseLocation(),
        totalAmount,
        actor.userId(),
        farm.currency());

    List<SaleLineResponse> lineResponses = new ArrayList<>(input.items().size());
    for (NormalizedSaleLine line : input.items()) {
      UUID itemId = repository.insertSaleItem(
          header.id(),
          line.grade(),
          line.cartons(),
          line.units(),
          line.unitPrice(),
          farm.unitsPerCarton());

      for (SaleAllocationDto allocation : line.allocations()) {
        repository.insertSaleAllocation(
            itemId, header.id(), farmId, allocation.lotId(), allocation.quantity());
      }

      lineResponses.add(new SaleLineResponse(
          itemId,
          line.grade(),
          line.units(),
          line.cartons(),
          farm.unitsPerCarton(),
          line.unitPrice().setScale(2, RoundingMode.HALF_UP).toPlainString(),
          line.allocations()));
    }

    SaleResponse response = repository.toCreatedResponse(header, lineResponses);
    auditRecorder.record(
        farmId,
        actor,
        "SALE_CREATED",
        "SALE",
        response.id(),
        Map.of(
            "saleDate", response.saleDate().toString(),
            "customerName", response.customerName(),
            "total", response.total(),
            "currency", response.currency(),
            "itemCount", response.items().size()));
    return response;
  }

  private SaleResponse executeVoidSale(
      UUID farmId, UUID saleId, AuthenticatedUser actor, String reason) {
    SaleRecord currentRecord = repository.lockSaleForUpdate(farmId, saleId)
        .orElseThrow(() -> ApiException.notFound("La venta solicitada no existe en la granja."));
    SaleResponse current = currentRecord.sale();

    if (current.status() == SaleStatus.VOIDED) {
      throw ApiException.conflict("SALE_ALREADY_VOIDED", "La venta ya fue anulada previamente.");
    }

    Instant voidedAt = repository.markSaleVoided(farmId, saleId, actor.userId(), reason);
    SaleResponse voided = new SaleResponse(
        current.id(),
        current.farmId(),
        current.saleDate(),
        current.customerName(),
        current.customerPhone(),
        current.purchaseLocation(),
        current.items(),
        current.currency(),
        current.total(),
        SaleStatus.VOIDED,
        voidedAt,
        current.allocationStatus());

    auditRecorder.record(
        farmId,
        actor,
        "SALE_VOIDED",
        "SALE",
        saleId,
        Map.of(
            "reason", reason,
            "saleDate", voided.saleDate().toString(),
            "total", voided.total(),
            "currency", voided.currency()));
    return voided;
  }

  private NormalizedSaleInput validateAndNormalize(SaleInput input, FarmContext farm) {
    List<ApiFieldError> errors = new ArrayList<>();

    LocalDate farmToday = LocalDate.now(clock.withZone(ZoneId.of(farm.timezone())));
    if (input.saleDate().isAfter(farmToday)) {
      errors.add(new ApiFieldError(
          "saleDate", "La fecha de la venta no puede ser posterior a " + farmToday + "."));
    }

    String customerName = input.customerName().trim();
    if (customerName.isEmpty()) {
      errors.add(new ApiFieldError("customerName", "El nombre del cliente es obligatorio."));
    }

    String customerPhone = normalizeOptionalText(input.customerPhone(), "customerPhone", errors);
    String purchaseLocation = normalizeOptionalText(
        input.purchaseLocation(), "purchaseLocation", errors);

    List<NormalizedSaleLine> normalizedLines = new ArrayList<>(input.items().size());
    for (int i = 0; i < input.items().size(); i++) {
      SaleLineInput line = input.items().get(i);
      int cartons = line.normalizedCartons();
      if ((long) cartons * farm.unitsPerCarton() > line.units()) {
        errors.add(new ApiFieldError(
            "items[" + i + "].cartons",
            "Los cartones exceden las unidades vendidas según la capacidad vigente ("
                + farm.unitsPerCarton() + ")."));
      }

      Set<UUID> seenLots = new HashSet<>();
      long allocatedSum = 0;
      for (SaleAllocationDto allocation : line.allocations()) {
        if (!seenLots.add(allocation.lotId())) {
          errors.add(new ApiFieldError(
              "items[" + i + "].allocations",
              "No se permiten lotes repetidos dentro de una misma línea."));
          break;
        }
        allocatedSum += allocation.quantity();
      }

      if (allocatedSum != line.units()) {
        errors.add(new ApiFieldError(
            "items[" + i + "].allocations",
            "La suma de cantidades asignadas (" + allocatedSum
                + ") debe ser igual a las unidades (" + line.units() + ")."));
      }

      normalizedLines.add(new NormalizedSaleLine(
          line.grade(),
          line.units(),
          cartons,
          line.unitPriceDecimal(),
          List.copyOf(line.allocations())));
    }

    if (!errors.isEmpty()) {
      throw ApiException.validationError(
          "La solicitud de venta contiene errores de validación.", errors);
    }

    return new NormalizedSaleInput(
        input.saleDate(),
        customerName,
        customerPhone,
        purchaseLocation,
        normalizedLines);
  }

  private static String normalizeOptionalText(
      String value, String fieldName, List<ApiFieldError> errors) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      errors.add(new ApiFieldError(fieldName, "El campo no puede contener solo espacios."));
      return null;
    }
    return trimmed;
  }

  private static Map<LotGradeKey, Integer> aggregateRequestedStock(List<NormalizedSaleLine> items) {
    Map<LotGradeKey, Integer> totals = new LinkedHashMap<>();
    for (NormalizedSaleLine line : items) {
      for (SaleAllocationDto allocation : line.allocations()) {
        LotGradeKey key = new LotGradeKey(allocation.lotId(), line.grade());
        try {
          totals.merge(key, allocation.quantity(), Math::addExact);
        } catch (ArithmeticException ex) {
          throw ApiException.validationError(
              "La cantidad total asignada excede el límite permitido.",
              List.of(new ApiFieldError("items", "Cantidad total asignada fuera de rango.")));
        }
      }
    }
    return totals;
  }

  private static BigDecimal computeTotalAmount(List<NormalizedSaleLine> items) {
    BigDecimal total = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    for (NormalizedSaleLine line : items) {
      BigDecimal lineAmount = line.unitPrice()
          .multiply(BigDecimal.valueOf(line.units()))
          .setScale(2, RoundingMode.HALF_UP);
      total = total.add(lineAmount);
    }
    if (total.compareTo(MAX_MONEY) > 0) {
      throw ApiException.validationError(
          "El importe total de la venta excede el máximo permitido.",
          List.of(new ApiFieldError("items", "El total calculado excede el máximo permitido.")));
    }
    return total;
  }

  private static String encodeCursor(SaleRecord item) {
    SaleResponse sale = item.sale();
    return CursorCodec.encode(sale.saleDate() + "|" + item.createdAt() + "|" + sale.id());
  }

  private static SaleCursor decodeCursor(String cursor) {
    String decoded = CursorCodec.decode(cursor);
    if (decoded == null) {
      return null;
    }
    String[] parts = decoded.split("\\|");
    if (parts.length != 3) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      return new SaleCursor(
          LocalDate.parse(parts[0]),
          Instant.parse(parts[1]),
          UUID.fromString(parts[2]));
    } catch (RuntimeException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }
}
