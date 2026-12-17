package com.kipegg.dashboard;

import static java.math.RoundingMode.HALF_UP;
import static java.util.stream.Collectors.groupingBy;

import com.kipegg.api.common.DateRangeValidator;
import com.kipegg.api.common.Role;
import com.kipegg.api.error.ApiException;
import com.kipegg.dashboard.DashboardRepository.Day;
import com.kipegg.dashboard.DashboardRepository.Lot;
import com.kipegg.dashboard.DashboardRepository.Movement;
import com.kipegg.inventory.InventoryService;
import com.kipegg.security.AuthenticatedUser;
import com.kipegg.security.FarmAccessService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {
  private static final BigDecimal PERCENT = BigDecimal.valueOf(100);

  private final FarmAccessService access;
  private final DashboardRepository repository;
  private final InventoryService inventory;

  public DashboardService(FarmAccessService access, DashboardRepository repository,
      InventoryService inventory) {
    this.access = access;
    this.repository = repository;
    this.inventory = inventory;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public DashboardMetrics get(UUID farmId, AuthenticatedUser user, LocalDate from,
      LocalDate to, UUID lotId) {
    access.requireRole(farmId, user.userId(), Role.OWNER, Role.ADMIN);
    DateRangeValidator.validateInclusive(from, to);
    var farm = repository.findFarm(farmId);
    var lots = repository.findLots(farmId, lotId);
    if (lotId != null && lots.isEmpty()) {
      throw ApiException.notFound("El lote solicitado no existe en la granja.");
    }

    ZoneId zone = ZoneId.of(farm.timezone());
    LocalDate today = LocalDate.now(zone);
    var days = repository.findDays(farmId, lotId, from, to);
    var finance = repository.findFinance(farmId, lotId, from, to);
    var totals = accumulate(lots, days, repository.findMovements(farmId, lotId),
        Set.copyOf(repository.findUnlinkedMortality(farmId, lotId, to)), zone, today, from, to);
    Set<String> warnings = new LinkedHashSet<>();
    if (totals.missingDays) warnings.add("MISSING_DAILY_RECORDS");
    if (totals.unreliablePopulation) warnings.add("INCONSISTENT_POPULATION");
    if (totals.unreliableProduction) warnings.add("INCONSISTENT_PRODUCTION");
    Long available = availableEggs(farmId, user, to, lotId, warnings);
    if (lotId != null && finance.generalExpenses()) warnings.add("UNASSIGNED_FARM_EXPENSES");
    if (totals.birdDays == 0 || totals.goodEggs == 0) warnings.add("ZERO_DENOMINATOR");

    Long birdDays = (totals.missingDays || totals.unreliablePopulation) ? null : totals.birdDays;
    Long liveBirds = (totals.unreliableLiveBirds || to.isAfter(today)) ? null : totals.liveBirds;
    String layingRate = birdDays == null || totals.unreliableProduction ? null
        : divide(BigDecimal.valueOf(totals.eggs).multiply(PERCENT), birdDays, 4);
    String deathRate = birdDays == null ? null
        : divide(BigDecimal.valueOf(totals.deaths).multiply(PERCENT), birdDays, 4);
    Long eggDenominator = totals.unreliableProduction ? null : totals.goodEggs;

    return new DashboardMetrics(from, to, lotId, farm.currency(), totals.eggs, totals.goodEggs,
        decimal(totals.feed, 4), totals.deaths, birdDays, liveBirds, available, layingRate, deathRate,
        eggDenominator == null ? null : divide(totals.feed, eggDenominator, 4),
        eggDenominator == null ? null : divide(finance.feedCost(), eggDenominator, 2),
        decimal(finance.revenue(), 2), decimal(finance.expenses(), 2),
        decimal(finance.revenue().subtract(finance.expenses()), 2), List.copyOf(warnings));
  }

  private Long availableEggs(UUID farmId, AuthenticatedUser user, LocalDate to, UUID lotId,
      Set<String> warnings) {
    try {
      return inventory.getInventory(farmId, user, to, null, lotId, null).items()
          .stream().mapToLong(item -> item.available()).sum();
    } catch (ApiException exception) {
      if (!"INVENTORY_RECONCILIATION_REQUIRED".equals(exception.getCode())) {
        throw exception;
      }
      warnings.add("LEGACY_UNALLOCATED");
      return null;
    }
  }

  private static Totals accumulate(List<Lot> lots, List<Day> days, List<Movement> movements,
      Set<UUID> unlinked, ZoneId zone, LocalDate today, LocalDate from, LocalDate to) {
    Totals totals = new Totals();
    var daysByLot = days.stream().collect(groupingBy(Day::lotId));
    var movementsByLot = movements.stream().collect(groupingBy(Movement::lotId));
    for (Lot lot : lots) {
      if (lot.entry().isAfter(to)) continue;
      LocalDate close = lot.closedAt() == null ? null : lot.closedAt().atZone(zone).toLocalDate();
      accumulateLot(lot, close, daysByLot.getOrDefault(lot.id(), List.of()),
          movementsByLot.getOrDefault(lot.id(), List.of()), unlinked.contains(lot.id()),
          from, to, earlier(to, today), totals);
    }
    return totals;
  }

  private static void accumulateLot(Lot lot, LocalDate close, List<Day> days,
      List<Movement> movements, boolean unlinked, LocalDate from, LocalDate to,
      LocalDate through, Totals totals) {
    LocalDate start = lot.entry().isAfter(from) ? lot.entry() : from;
    LocalDate end = close == null ? through : earlier(close, through);
    if (close != null && close.isBefore(from)) return;

    Map<LocalDate, Movement> byDate = movements.stream()
        .collect(Collectors.toMap(Movement::date, Function.identity()));
    long finalLedger = lot.initial();
    long opening = lot.initial();
    long atCutoff = lot.initial();
    boolean invalid = unlinked || (lot.closed() && close == null);
    for (Movement movement : movements) {
      finalLedger += movement.delta();
      if (movement.date().isBefore(lot.entry()) || finalLedger < 0) invalid = true;
      if (movement.date().isBefore(start)) opening += movement.delta();
      if (!movement.date().isAfter(to)) atCutoff += movement.delta();
      if (!movement.date().isBefore(from) && !movement.date().isAfter(end)) {
        totals.deaths += movement.deaths();
      }
    }
    if (finalLedger != lot.current()) invalid = true;
    totals.unreliablePopulation |= invalid;
    if (close == null || !close.isBefore(to)) {
      totals.unreliableLiveBirds |= invalid;
      totals.liveBirds += atCutoff;
    }

    Map<LocalDate, Day> records = days.stream().collect(Collectors.toMap(Day::date, Function.identity()));
    for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
      Day record = records.get(date);
      if (record == null) {
        totals.missingDays = true;
      } else {
        totals.birdDays += opening;
        totals.eggs += record.eggs();
        totals.goodEggs += Math.max(0, record.eggs() - record.cracked());
        totals.feed = totals.feed.add(record.feed());
        totals.unreliableProduction |= record.cracked() > record.eggs();
      }
      Movement movement = byDate.get(date);
      if (movement != null) opening += movement.delta();
    }
    totals.unreliableProduction |= days.stream()
        .anyMatch(day -> day.date().isBefore(start) || day.date().isAfter(end));
  }

  private static LocalDate earlier(LocalDate first, LocalDate second) {
    return first.isBefore(second) ? first : second;
  }

  private static String divide(BigDecimal numerator, long denominator, int scale) {
    return denominator <= 0 ? null
        : numerator.divide(BigDecimal.valueOf(denominator), scale, HALF_UP).toPlainString();
  }

  private static String decimal(BigDecimal value, int scale) {
    return value.setScale(scale, HALF_UP).toPlainString();
  }

  private static final class Totals {
    private long eggs;
    private long goodEggs;
    private BigDecimal feed = BigDecimal.ZERO;
    private long deaths;
    private long birdDays;
    private long liveBirds;
    private boolean missingDays;
    private boolean unreliablePopulation;
    private boolean unreliableLiveBirds;
    private boolean unreliableProduction;
  }
}
