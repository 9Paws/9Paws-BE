package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.recurring.CreateRecurringTransactionRequest;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.recurring.UpdateRecurringTransactionRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.RecurringTransactionService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.PeriodUtils;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecurringTransactionServiceImpl implements RecurringTransactionService {

  private static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");

  private final RecurringTransactionRepository recurringTransactionRepository;
  private final WalletRepository walletRepository;
  private final CategoryRepository categoryRepository;
  private final RecurringScheduleCalculator scheduleCalculator;
  private final Clock clock;

  @Autowired
  public RecurringTransactionServiceImpl(
      RecurringTransactionRepository recurringTransactionRepository,
      WalletRepository walletRepository,
      CategoryRepository categoryRepository,
      RecurringScheduleCalculator scheduleCalculator) {
    this(
        recurringTransactionRepository,
        walletRepository,
        categoryRepository,
        scheduleCalculator,
        Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public RecurringTransactionServiceImpl(
      RecurringTransactionRepository recurringTransactionRepository,
      WalletRepository walletRepository,
      CategoryRepository categoryRepository,
      RecurringScheduleCalculator scheduleCalculator,
      Clock clock) {
    this.recurringTransactionRepository = recurringTransactionRepository;
    this.walletRepository = walletRepository;
    this.categoryRepository = categoryRepository;
    this.scheduleCalculator = scheduleCalculator;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public List<RecurringTransactionResponse> getRecurringTransactions(
      UUID userId, Boolean isActive) {
    return recurringTransactionRepository.findAllByUserIdWithDetails(userId, isActive).stream()
        .map(RecurringTransactionResponse::from)
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public RecurringTransactionResponse getRecurringTransactionById(UUID userId, UUID recurringId) {
    RecurringTransaction recurring =
        recurringTransactionRepository
            .findByIdAndUserIdWithDetails(recurringId, userId)
            .orElseThrow(() -> new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));
    return RecurringTransactionResponse.from(recurring);
  }

  @Override
  @Transactional
  public RecurringTransactionResponse createRecurringTransaction(
      UUID userId, CreateRecurringTransactionRequest request) {
    ValidatedSchedule resolved =
        validateAndResolve(
            userId,
            request.walletId(),
            request.categoryId(),
            request.type(),
            request.estimatedAmount(),
            request.frequency(),
            request.dayOfPeriod(),
            request.startDate(),
            request.endDate());

    boolean active = request.isActive() == null || request.isActive();
    if (active
        && resolved.endDate() != null
        && resolved.nextOccurrence().isAfter(resolved.endDate())) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_IN_PAST_ENDED);
    }

    RecurringTransaction entity =
        RecurringTransaction.builder()
            .wallet(resolved.wallet())
            .category(resolved.category())
            .title(request.title().trim())
            .type(request.type())
            .estimatedAmount(resolved.amount())
            .frequency(request.frequency())
            .dayOfPeriod(resolved.normalizedDay())
            .startDate(request.startDate())
            .endDate(resolved.endDate())
            .nextOccurrenceDate(resolved.nextOccurrence())
            .isActive(active)
            .build();

    RecurringTransaction saved = recurringTransactionRepository.saveAndFlush(entity);
    return RecurringTransactionResponse.from(saved);
  }

  @Override
  @Transactional
  public RecurringTransactionResponse updateRecurringTransaction(
      UUID userId, UUID recurringId, UpdateRecurringTransactionRequest request) {
    RecurringTransaction existing =
        recurringTransactionRepository
            .findByIdAndUserIdForUpdate(recurringId, userId)
            .orElseThrow(() -> new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));

    ValidatedSchedule resolved =
        validateAndResolve(
            userId,
            request.walletId(),
            request.categoryId(),
            request.type(),
            request.estimatedAmount(),
            request.frequency(),
            request.dayOfPeriod(),
            request.startDate(),
            request.endDate());

    boolean active = request.isActive() != null ? request.isActive() : existing.isActive();
    LocalDate today = PeriodUtils.today(clock);
    boolean scheduleUnchanged =
        Objects.equals(existing.getStartDate(), request.startDate())
            && existing.getFrequency() == request.frequency()
            && Objects.equals(existing.getDayOfPeriod(), resolved.normalizedDay());
    LocalDate nextOccurrence;
    if (scheduleUnchanged) {
      nextOccurrence = existing.getNextOccurrenceDate();
      if (!existing.isActive() && active && nextOccurrence.isBefore(today)) {
        nextOccurrence =
            scheduleCalculator.resolveFirstOnOrAfter(
                nextOccurrence,
                today,
                request.frequency(),
                resolved.normalizedDay(),
                request.startDate());
      }
    } else if (Objects.equals(existing.getStartDate(), request.startDate())
        && resolved.nextOccurrence().isBefore(today)) {
      nextOccurrence =
          scheduleCalculator.resolveFirstOnOrAfter(
              resolved.nextOccurrence(),
              today,
              request.frequency(),
              resolved.normalizedDay(),
              request.startDate());
    } else {
      nextOccurrence = resolved.nextOccurrence();
    }
    if (active && resolved.endDate() != null && nextOccurrence.isAfter(resolved.endDate())) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_IN_PAST_ENDED);
    }

    existing.setWallet(resolved.wallet());
    existing.setCategory(resolved.category());
    existing.setTitle(request.title().trim());
    existing.setType(request.type());
    existing.setEstimatedAmount(resolved.amount());
    existing.setFrequency(request.frequency());
    existing.setDayOfPeriod(resolved.normalizedDay());
    existing.setStartDate(request.startDate());
    existing.setEndDate(resolved.endDate());
    existing.setNextOccurrenceDate(nextOccurrence);
    existing.setActive(active);

    RecurringTransaction saved = recurringTransactionRepository.saveAndFlush(existing);
    return RecurringTransactionResponse.from(saved);
  }

  @Override
  @Transactional
  public RecurringTransactionResponse toggleRecurringTransaction(
      UUID userId, UUID recurringId, Boolean isActive) {
    RecurringTransaction existing =
        recurringTransactionRepository
            .findByIdAndUserIdForUpdate(recurringId, userId)
            .orElseThrow(() -> new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));

    boolean targetActive = isActive != null ? isActive : !existing.isActive();
    if (targetActive) {
      if (existing.getWallet().isArchived()) {
        throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
      }
      LocalDate today = PeriodUtils.today(clock);
      LocalDate adjustedNext =
          scheduleCalculator.resolveFirstOnOrAfter(
              existing.getNextOccurrenceDate(),
              today,
              existing.getFrequency(),
              existing.getDayOfPeriod(),
              existing.getStartDate());
      if (existing.getEndDate() != null && adjustedNext.isAfter(existing.getEndDate())) {
        throw new BaseAppException(RecurringErrorCode.RECURRING_IN_PAST_ENDED);
      }
      existing.setNextOccurrenceDate(adjustedNext);
    }

    existing.setActive(targetActive);
    recurringTransactionRepository.saveAndFlush(existing);
    RecurringTransaction hydrated =
        recurringTransactionRepository
            .findByIdAndUserIdWithDetails(recurringId, userId)
            .orElseThrow(() -> new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));
    return RecurringTransactionResponse.from(hydrated);
  }

  @Override
  @Transactional
  public void deleteRecurringTransaction(UUID userId, UUID recurringId) {
    RecurringTransaction existing =
        recurringTransactionRepository
            .findByIdAndUserIdForUpdate(recurringId, userId)
            .orElseThrow(() -> new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));
    recurringTransactionRepository.delete(existing);
  }

  private ValidatedSchedule validateAndResolve(
      UUID userId,
      UUID walletId,
      UUID categoryId,
      TransactionType type,
      BigDecimal rawAmount,
      RecurringFrequency frequency,
      Integer dayOfPeriod,
      LocalDate startDate,
      LocalDate endDate) {
    if (rawAmount == null
        || rawAmount.compareTo(MIN_AMOUNT) < 0
        || rawAmount.compareTo(MAX_AMOUNT) > 0
        || rawAmount.stripTrailingZeros().scale() > 2) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_AMOUNT_INVALID);
    }

    Wallet wallet =
        walletRepository
            .findByIdAndUserIdWithProvider(walletId, userId)
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
    if (wallet.isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }

    Category category =
        categoryRepository
            .findAvailableByIdForUser(categoryId, userId)
            .orElseThrow(() -> new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    if (category.getType() != type) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_CATEGORY_TYPE_MISMATCH);
    }

    if (endDate != null && endDate.isBefore(startDate)) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_DATE_RANGE_INVALID);
    }

    Integer normalizedDay =
        scheduleCalculator.normalizeDayOfPeriod(frequency, dayOfPeriod, startDate);
    LocalDate nextOccurrence =
        scheduleCalculator.computeInitialNextOccurrence(startDate, frequency, normalizedDay);

    return new ValidatedSchedule(
        wallet, category, MoneyUtils.scale(rawAmount), normalizedDay, endDate, nextOccurrence);
  }

  private record ValidatedSchedule(
      Wallet wallet,
      Category category,
      BigDecimal amount,
      Integer normalizedDay,
      LocalDate endDate,
      LocalDate nextOccurrence) {}
}
