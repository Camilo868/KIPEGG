package com.kipegg.production;

import com.kipegg.api.common.IdempotencyService;
import com.kipegg.api.common.IdempotencyService.IdempotentResponse;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.population.PopulationAuditRecorder;
import com.kipegg.population.PopulationRepository;
import com.kipegg.population.PopulationService;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyRecordService {
  private final FarmAccessService access;
  private final IdempotencyService idempotency;
  private final PopulationRepository lots;
  private final DailyRecordRepository records;
  private final PopulationService population;
  private final PopulationAuditRecorder audit;

  public DailyRecordService(FarmAccessService access, IdempotencyService idempotency,
      PopulationRepository lots, DailyRecordRepository records, PopulationService population,
      PopulationAuditRecorder audit) {
    this.access = access;
    this.idempotency = idempotency;
    this.lots = lots;
    this.records = records;
    this.population = population;
    this.audit = audit;
  }

  @Transactional
  public IdempotentResponse<DailyRecordResponse> create(
      UUID farmId, UUID lotId, AuthenticatedUser user, UUID key, Map<String, Object> body) {
    access.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN, Role.OPERATOR);
    // Hash the submitted lines before filling UNCLASSIFIED. A changed payload is not a retry.
    return idempotency.execute(farmId, user.userId(), "POST /daily-records", key,
        Map.of("lotId", lotId, "body", body), HttpStatus.CREATED, DailyRecordResponse.class,
        () -> register(farmId, lotId, user, DailyRecordInput.parse(body)));
  }

  private DailyRecordResponse register(
      UUID farmId, UUID lotId, AuthenticatedUser user, DailyRecordInput input) {
    var lot = lots.lockLotsInUuidOrder(farmId, List.of(lotId)).get(lotId);
    if (lot == null) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }
    if (lot.isClosed()) {
      throw ApiException.conflict("LOT_CLOSED", "No se puede registrar una jornada en un lote cerrado.");
    }
    String timezone = lots.findFarmTimezone(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja no está disponible."));
    input.validateDate(lot.entryDate(), ZoneId.of(timezone), Clock.systemUTC());

    DailyRecordResponse record = records.insert(lotId, user.userId(), input);
    if (input.mortality() > lot.currentBirds()) {
      throw DailyRecordInput.invalid("mortality", "La mortalidad supera las aves vivas del lote.");
    }
    population.applyDailyRecordMortality(
        farmId, lotId, record.id(), input.recordDate(), input.mortality(), user);
    audit.record(farmId, user, "DAILY_RECORD_CREATED", "DAILY_RECORD", record.id(),
        Map.of("lotId", lotId, "recordDate", input.recordDate().toString(),
            "goodEggs", input.goodEggs(), "mortality", input.mortality()));
    return record;
  }
}
