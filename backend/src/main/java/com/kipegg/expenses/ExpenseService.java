package com.kipegg.expenses;

import com.kipegg.api.common.CursorCodec;
import com.kipegg.api.common.CursorPage;
import com.kipegg.api.common.DateRangeValidator;
import com.kipegg.api.common.IdempotencyService;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.api.error.ApiFieldError;
import com.kipegg.audit.AuditRecorder;
import com.kipegg.expenses.ExpenseRepository.ExpenseCursor;
import com.kipegg.expenses.ExpenseRepository.ExpenseRecord;
import com.kipegg.expenses.ExpenseRepository.FarmContext;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Domain operations for farm expenses ({@code US-09}). */
@Service
public class ExpenseService {

  private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

  private final ExpenseRepository repository;
  private final FarmAccessService farmAccessService;
  private final IdempotencyService idempotencyService;
  private final AuditRecorder auditRecorder;
  private final Clock clock;

  @Autowired
  public ExpenseService(
      ExpenseRepository repository,
      FarmAccessService farmAccessService,
      IdempotencyService idempotencyService,
      AuditRecorder auditRecorder) {
    this(repository, farmAccessService, idempotencyService, auditRecorder, Clock.systemUTC());
  }

  ExpenseService(
      ExpenseRepository repository,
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

  @Transactional(readOnly = true)
  public CursorPage<ExpenseResponse> listExpenses(
      UUID farmId,
      AuthenticatedUser user,
      LocalDate from,
      LocalDate to,
      UUID lotId,
      String cursor,
      Integer limit) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    DateRangeValidator.validateInclusive(from, to);
    if (lotId != null && !repository.lotExistsInFarm(farmId, lotId)) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }

    int normalizedLimit = CursorCodec.normalizeLimit(limit);
    String scope = cursorScope(user.userId(), farmId, from, to, lotId);
    ExpenseCursor decodedCursor = decodeCursor(cursor, scope);
    List<ExpenseRecord> rows = repository.findExpenses(
        farmId, from, to, lotId, decodedCursor, normalizedLimit + 1);
    boolean hasMore = rows.size() > normalizedLimit;
    List<ExpenseRecord> pageRows = hasMore ? rows.subList(0, normalizedLimit) : rows;
    List<ExpenseResponse> items = pageRows.stream().map(ExpenseRecord::expense).toList();
    String nextCursor = hasMore ? encodeCursor(scope, pageRows.getLast()) : null;
    return new CursorPage<>(items, nextCursor);
  }

  @Transactional
  public ExpenseResponse createExpense(
      UUID farmId, AuthenticatedUser user, UUID idempotencyKey, ExpenseInput input) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    FarmContext farm = findFarmContext(farmId);
    String description = validateInput(farmId, farm, input);
    return idempotencyService.execute(
        farmId,
        user.userId(),
        "POST /expenses",
        idempotencyKey,
        input,
        HttpStatus.CREATED,
        ExpenseResponse.class,
        () -> executeCreate(farmId, user, input, description))
        .body();
  }

  @Transactional
  public ExpenseResponse updateExpense(
      UUID farmId, UUID expenseId, AuthenticatedUser user, ExpenseInput input) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    ExpenseRecord current = repository.lockExpenseForUpdate(farmId, expenseId)
        .orElseThrow(() -> ApiException.notFound("El gasto solicitado no existe en la granja."));
    ensureActive(current.expense());
    String description = validateInput(farmId, findFarmContext(farmId), input);
    ExpenseResponse updated = repository.update(farmId, expenseId, input, description);
    auditRecorder.record(
        farmId,
        user,
        "EXPENSE_UPDATED",
        "EXPENSE",
        expenseId,
        auditDetail(updated));
    return updated;
  }

  @Transactional
  public ExpenseResponse voidExpense(
      UUID farmId,
      UUID expenseId,
      AuthenticatedUser user,
      UUID idempotencyKey,
      VoidExpenseRequest request) {
    farmAccessService.requireRole(farmId, user.userId(), Role.OWNER);
    String reason = request == null || request.reason() == null ? "" : request.reason().trim();
    if (reason.isEmpty() || reason.length() > 255) {
      throw ApiException.validationError(
          "El motivo de anulación no es válido.",
          List.of(new ApiFieldError("reason", "El motivo debe contener entre 1 y 255 caracteres.")));
    }
    return idempotencyService.execute(
        farmId,
        user.userId(),
        "POST /expenses/" + expenseId + "/void",
        idempotencyKey,
        new VoidExpenseRequest(reason),
        HttpStatus.OK,
        ExpenseResponse.class,
        () -> executeVoid(farmId, expenseId, user, reason))
        .body();
  }

  private ExpenseResponse executeCreate(
      UUID farmId, AuthenticatedUser actor, ExpenseInput input, String description) {
    ExpenseResponse created = repository.insert(farmId, actor.userId(), input, description);
    auditRecorder.record(
        farmId, actor, "EXPENSE_CREATED", "EXPENSE", created.id(), auditDetail(created));
    return created;
  }

  private ExpenseResponse executeVoid(
      UUID farmId, UUID expenseId, AuthenticatedUser actor, String reason) {
    ExpenseRecord current = repository.lockExpenseForUpdate(farmId, expenseId)
        .orElseThrow(() -> ApiException.notFound("El gasto solicitado no existe en la granja."));
    ensureActive(current.expense());
    Instant voidedAt = repository.markVoided(farmId, expenseId, actor.userId(), reason);
    ExpenseResponse previous = current.expense();
    ExpenseResponse voided = new ExpenseResponse(
        previous.id(),
        previous.farmId(),
        previous.expenseDate(),
        previous.category(),
        previous.lotId(),
        previous.amount(),
        previous.description(),
        previous.currency(),
        ExpenseStatus.VOIDED,
        voidedAt);
    Map<String, Object> detail = new LinkedHashMap<>(auditDetail(voided));
    detail.put("reason", reason);
    auditRecorder.record(farmId, actor, "EXPENSE_VOIDED", "EXPENSE", expenseId, detail);
    return voided;
  }

  private FarmContext findFarmContext(UUID farmId) {
    return repository.findFarmContext(farmId)
        .orElseThrow(() -> ApiException.notFound("La granja solicitada no existe o no está disponible."));
  }

  private String validateInput(UUID farmId, FarmContext farm, ExpenseInput input) {
    List<ApiFieldError> errors = new ArrayList<>();
    LocalDate farmToday = LocalDate.now(clock.withZone(ZoneId.of(farm.timezone())));
    if (input.expenseDate().isAfter(farmToday)) {
      errors.add(new ApiFieldError(
          "expenseDate", "La fecha del gasto no puede ser posterior a " + farmToday + "."));
    }
    if (input.lotId() != null && !repository.lotExistsInFarm(farmId, input.lotId())) {
      throw ApiException.notFound("El lote indicado no existe en la granja.");
    }
    BigDecimal amount = new BigDecimal(input.amount());
    if (amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(MAX_AMOUNT) > 0) {
      errors.add(new ApiFieldError(
          "amount", "El importe debe ser mayor que cero y no superar 999999999999.99."));
    }
    String description = input.description().trim();
    if (description.isEmpty() || description.length() > 500) {
      errors.add(new ApiFieldError(
          "description", "La descripción debe contener entre 1 y 500 caracteres."));
    }
    if (!errors.isEmpty()) {
      throw ApiException.validationError("El gasto contiene errores de validación.", errors);
    }
    return description;
  }

  private static void ensureActive(ExpenseResponse expense) {
    if (expense.status() == ExpenseStatus.VOIDED) {
      throw ApiException.conflict("EXPENSE_ALREADY_VOIDED", "El gasto ya fue anulado previamente.");
    }
  }

  private static Map<String, Object> auditDetail(ExpenseResponse expense) {
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("expenseDate", expense.expenseDate().toString());
    detail.put("category", expense.category().name());
    detail.put("lotId", expense.lotId());
    detail.put("amount", expense.amount());
    detail.put("currency", expense.currency());
    return detail;
  }

  private static String cursorScope(
      UUID userId, UUID farmId, LocalDate from, LocalDate to, UUID lotId) {
    return "expense:" + userId + ":" + farmId + ":" + from + ":" + to + ":" + lotId;
  }

  private static String encodeCursor(String scope, ExpenseRecord record) {
    ExpenseResponse expense = record.expense();
    return CursorCodec.encode(
        scope + "|" + expense.expenseDate() + "|" + record.createdAt() + "|" + expense.id());
  }

  private static ExpenseCursor decodeCursor(String cursor, String expectedScope) {
    String decoded = CursorCodec.decode(cursor);
    if (decoded == null) {
      return null;
    }
    String[] parts = decoded.split("\\|", -1);
    if (parts.length != 4 || !expectedScope.equals(parts[0])) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
    try {
      return new ExpenseCursor(
          LocalDate.parse(parts[1]), Instant.parse(parts[2]), UUID.fromString(parts[3]));
    } catch (DateTimeParseException | IllegalArgumentException ex) {
      throw ApiException.badRequest("El cursor de paginación es inválido.");
    }
  }
}
