package com.kipegg.population;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.IdempotencyService;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.error.ApiFieldError;
import com.kipegg.audit.AuditRecorder;
import com.kipegg.population.PopulationRepository.EventCursor;
import com.kipegg.population.PopulationRepository.LotSnapshot;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import com.kipegg.security.FarmMembership;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Domain service for listing population movements, recording manual adjustments,
 * executing atomic lot transfers, and applying daily record mortality.
 */
@Service
public class PopulationService {

  private final PopulationRepository repository;
  private final FarmAccessService farmAccessService;
  private final IdempotencyService idempotencyService;
  private final AuditRecorder auditRecorder;
  private final Clock clock;

  @Autowired
  public PopulationService(
      PopulationRepository repository,
      FarmAccessService farmAccessService,
      IdempotencyService idempotencyService,
      AuditRecorder auditRecorder) {
    this(repository, farmAccessService, idempotencyService, auditRecorder, Clock.systemUTC());
  }

  PopulationService(
      PopulationRepository repository,
      FarmAccessService farmAccessService,
      IdempotencyService idempotencyService,
      AuditRecorder auditRecorder,
      Clock clock) {
    this.repository = repository;
    this.farmAccessService = farmAccessService;
    this.idempotencyService = idempotencyService;
    this.auditRecorder = auditRecorder;
    this.clock = clock;
  }

  /** Lists population events for a lot in reverse chronological order using keyset pagination. */
  @Transactional(readOnly = true)
  public CursorPage<PopulationEventResponse> listEvents(
      UUID farmId,
      UUID lotId,
      AuthenticatedUser user,
      String cursor,
      Integer limit) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN, Role.OPERATOR);

    int normalizedLimit = CursorCodec.normalizeLimit(limit);
    EventCursor decodedCursor = decodeCursor(cursor);

    if (repository.findLot(farmId, lotId).isEmpty()) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }

    List<PopulationEventResponse> rows = repository.findEventsByLot(
        farmId, lotId, decodedCursor, normalizedLimit + 1);

    boolean hasMore = rows.size() > normalizedLimit;
    List<PopulationEventResponse> items = hasMore ? rows.subList(0, normalizedLimit) : rows;
    String nextCursor = hasMore ? encodeCursor(items.getLast()) : null;
    return new CursorPage<>(items, nextCursor);
  }

  /**
   * Records a manual {@code ADDITION} or {@code MORTALITY} event outside daily records,
   * enforcing role permissions, lot status, operational dates, and idempotency.
   */
  @Transactional
  public PopulationEventResponse recordAdjustment(
      UUID farmId,
      UUID lotId,
      AuthenticatedUser user,
      UUID idempotencyKey,
      AdjustmentInput input) {
    FarmMembership membership = farmAccessService.requireRole(
        farmId, user.userId(), Role.OWNER, Role.ADMIN, Role.OPERATOR);

    PopulationEventType eventType = PopulationEventType.valueOf(input.eventType());
    if (membership.role() == Role.OPERATOR && eventType != PopulationEventType.MORTALITY) {
      throw ApiException.forbidden("El rol OPERATOR solo puede registrar mortalidad.");
    }

    String reason = input.reason().trim();
    String operation = "POST /population-events/" + lotId;

    return idempotencyService.execute(
        farmId,
        user.userId(),
        operation,
        idempotencyKey,
        input,
        HttpStatus.CREATED,
        PopulationEventResponse.class,
        () -> executeAdjustment(farmId, lotId, user, membership.role(), eventType, input, reason))
        .body();
  }

  /**
   * Atomically transfers birds between two active lots in the same farm, locking both lots
   * in ascending UUID order and creating correlated {@code TRANSFER_OUT} and {@code TRANSFER_IN} rows.
   */
  @Transactional
  public PopulationTransferResponse transferPopulation(
      UUID farmId,
      AuthenticatedUser user,
      UUID idempotencyKey,
      TransferInput input) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);

    if (input.sourceLotId().equals(input.destinationLotId())) {
      throw ApiException.validationError(
          "El lote origen y destino deben ser distintos.",
          List.of(new ApiFieldError("destinationLotId", "Debe ser distinto al lote origen.")));
    }

    String reason = input.reason().trim();

    return idempotencyService.execute(
        farmId,
        user.userId(),
        "POST /population-transfers",
        idempotencyKey,
        input,
        HttpStatus.CREATED,
        PopulationTransferResponse.class,
        () -> executeTransfer(farmId, user, input, reason))
        .body();
  }

  /**
   * Applies mortality originating from a confirmed daily record ({@code US-06}) exactly once.
   * Relies on {@code uq_population_day(daily_record_id)} and pessimistic locking on the lot.
   */
  @Transactional
  public Optional<PopulationEventResponse> applyDailyRecordMortality(
      UUID farmId,
      UUID lotId,
      UUID dailyRecordId,
      LocalDate recordDate,
      int quantity,
      AuthenticatedUser actor) {
    if (quantity <= 0) {
      return Optional.empty();
    }

    LotSnapshot lot = lockSingleLot(farmId, lotId);
    if (lot.isClosed()) {
      throw ApiException.conflict("LOT_CLOSED", "No se puede registrar mortalidad en un lote cerrado.");
    }

    ZoneId farmZone = resolveFarmZone(farmId);
    validateOperationalDate(recordDate, lot.entryDate(), farmZone, null);

    if (lot.currentBirds() < quantity) {
      throw ApiException.conflict(
          "INSUFFICIENT_BIRDS",
          "La mortalidad supera las aves vivas disponibles en el lote.");
    }

    int updatedBirds = lot.currentBirds() - quantity;
    repository.updateCurrentBirds(farmId, lotId, updatedBirds);

    PopulationEventResponse created = repository.insertEvent(
        lotId,
        recordDate,
        PopulationEventType.MORTALITY,
        quantity,
        "Mortalidad de jornada",
        actor.userId(),
        dailyRecordId,
        null);

    auditRecorder.record(
        farmId,
        actor,
        "POPULATION_DAILY_MORTALITY_RECORDED",
        "POPULATION_EVENT",
        created.id(),
        Map.of(
            "lotId", lotId,
            "dailyRecordId", dailyRecordId,
            "quantity", quantity,
            "eventDate", recordDate.toString(),
            "previousBirds", lot.currentBirds(),
            "currentBirds", updatedBirds));

    return Optional.of(created);
  }

  private PopulationEventResponse executeAdjustment(
      UUID farmId,
      UUID lotId,
      AuthenticatedUser user,
      Role role,
      PopulationEventType eventType,
      AdjustmentInput input,
      String reason) {
    LotSnapshot lot = lockSingleLot(farmId, lotId);

    if (lot.isClosed() && role != Role.OWNER) {
      throw ApiException.conflict(
          "LOT_CLOSED",
          "No se puede modificar un lote cerrado sin permiso de dueño.");
    }

    ZoneId farmZone = resolveFarmZone(farmId);
    LocalDate closedDate = (lot.isClosed() && lot.closedAt() != null)
        ? lot.closedAt().atZone(farmZone).toLocalDate()
        : null;
    validateOperationalDate(input.eventDate(), lot.entryDate(), farmZone, closedDate);

    if (eventType == PopulationEventType.MORTALITY && lot.currentBirds() < input.quantity()) {
      throw ApiException.conflict(
          "INSUFFICIENT_BIRDS",
          "La mortalidad supera las aves vivas disponibles en el lote.");
    }

    int updatedBirds = addBirdsSafely(lot.currentBirds(), eventType.deltaFor(input.quantity()));
    repository.updateCurrentBirds(farmId, lotId, updatedBirds);

    PopulationEventResponse created = repository.insertEvent(
        lotId,
        input.eventDate(),
        eventType,
        input.quantity(),
        reason,
        user.userId(),
        null,
        null);

    auditRecorder.record(
        farmId,
        user,
        "POPULATION_EVENT_RECORDED",
        "POPULATION_EVENT",
        created.id(),
        Map.of(
            "lotId", lotId,
            "eventType", eventType.name(),
            "quantity", input.quantity(),
            "eventDate", input.eventDate().toString(),
            "reason", reason,
            "previousBirds", lot.currentBirds(),
            "currentBirds", updatedBirds));

    return created;
  }

  private PopulationTransferResponse executeTransfer(
      UUID farmId,
      AuthenticatedUser user,
      TransferInput input,
      String reason) {
    Map<UUID, LotSnapshot> locked = repository.lockLotsInUuidOrder(
        farmId, List.of(input.sourceLotId(), input.destinationLotId()));

    LotSnapshot source = locked.get(input.sourceLotId());
    LotSnapshot destination = locked.get(input.destinationLotId());
    if (source == null || destination == null) {
      throw ApiException.notFound("Alguno de los lotes del traslado no existe en la granja.");
    }

    if (source.isClosed() || destination.isClosed()) {
      throw ApiException.conflict(
          "LOT_CLOSED",
          "No se pueden trasladar aves desde o hacia un lote cerrado.");
    }

    ZoneId farmZone = resolveFarmZone(farmId);
    LocalDate latestEntryDate = source.entryDate().isAfter(destination.entryDate())
        ? source.entryDate()
        : destination.entryDate();
    validateOperationalDate(input.eventDate(), latestEntryDate, farmZone, null);

    if (source.currentBirds() < input.quantity()) {
      throw ApiException.conflict(
          "INSUFFICIENT_BIRDS",
          "El lote origen no tiene suficientes aves vivas disponibles.");
    }

    int updatedSourceBirds = source.currentBirds() - input.quantity();
    int updatedDestinationBirds = addBirdsSafely(destination.currentBirds(), input.quantity());

    repository.updateCurrentBirds(farmId, source.id(), updatedSourceBirds);
    repository.updateCurrentBirds(farmId, destination.id(), updatedDestinationBirds);

    UUID transferId = UUID.randomUUID();
    PopulationEventResponse outEvent = repository.insertEvent(
        source.id(),
        input.eventDate(),
        PopulationEventType.TRANSFER_OUT,
        input.quantity(),
        reason,
        user.userId(),
        null,
        transferId);
    PopulationEventResponse inEvent = repository.insertEvent(
        destination.id(),
        input.eventDate(),
        PopulationEventType.TRANSFER_IN,
        input.quantity(),
        reason,
        user.userId(),
        null,
        transferId);

    auditRecorder.record(
        farmId,
        user,
        "POPULATION_TRANSFER_RECORDED",
        "POPULATION_TRANSFER",
        transferId,
        Map.of(
            "sourceLotId", source.id(),
            "destinationLotId", destination.id(),
            "quantity", input.quantity(),
            "eventDate", input.eventDate().toString(),
            "reason", reason));

    return new PopulationTransferResponse(transferId, outEvent, inEvent);
  }

  private LotSnapshot lockSingleLot(UUID farmId, UUID lotId) {
    LotSnapshot lot = repository.lockLotsInUuidOrder(farmId, List.of(lotId)).get(lotId);
    if (lot == null) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }
    return lot;
  }

  private ZoneId resolveFarmZone(UUID farmId) {
    String timezone = repository.findFarmTimezone(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe o no está disponible."));
    return ZoneId.of(timezone);
  }

  private void validateOperationalDate(
      LocalDate eventDate,
      LocalDate minEntryDate,
      ZoneId farmZone,
      LocalDate maxClosedDate) {
    if (eventDate.isBefore(minEntryDate)) {
      throw ApiException.validationError(
          "La fecha del movimiento no puede ser anterior al ingreso del lote.",
          List.of(new ApiFieldError("eventDate", "No puede ser anterior a " + minEntryDate + ".")));
    }

    LocalDate farmToday = LocalDate.now(clock.withZone(farmZone));
    if (eventDate.isAfter(farmToday)) {
      throw ApiException.validationError(
          "La fecha del movimiento no puede ser futura.",
          List.of(new ApiFieldError("eventDate", "No puede ser posterior a " + farmToday + ".")));
    }

    if (maxClosedDate != null && eventDate.isAfter(maxClosedDate)) {
      throw ApiException.validationError(
          "El ajuste histórico de un lote cerrado no puede superar su fecha de cierre.",
          List.of(new ApiFieldError("eventDate", "No puede ser posterior al cierre (" + maxClosedDate + ").")));
    }
  }

  private static int addBirdsSafely(int currentBirds, int delta) {
    try {
      return Math.addExact(currentBirds, delta);
    } catch (ArithmeticException ex) {
      throw ApiException.validationError(
          "La cantidad resultante supera el límite permitido de aves.",
          List.of(new ApiFieldError("quantity", "Supera el máximo permitido para el lote.")));
    }
  }

  private static String encodeCursor(PopulationEventResponse item) {
    return CursorCodec.encode(
        item.eventDate() + "|" + item.createdAt() + "|" + item.id());
  }

  private static EventCursor decodeCursor(String cursor) {
    String decoded = CursorCodec.decode(cursor);
    if (decoded == null) {
      return null;
    }
    String[] parts = decoded.split("\\|", -1);
    if (parts.length != 3) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      return new EventCursor(
          LocalDate.parse(parts[0]),
          Instant.parse(parts[1]),
          UUID.fromString(parts[2]));
    } catch (RuntimeException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }
}
