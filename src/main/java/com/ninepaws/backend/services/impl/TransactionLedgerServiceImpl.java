package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.TransactionLedgerService;
import com.ninepaws.backend.utils.MoneyUtils;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionLedgerServiceImpl implements TransactionLedgerService {

  public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");

  private final WalletRepository walletRepository;
  private final CategoryRepository categoryRepository;
  private final TransactionRepository transactionRepository;
  private final BillParticipantRepository billParticipantRepository;
  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional
  public Transaction recordTransaction(
      UUID userId,
      UUID walletId,
      UUID categoryId,
      TransactionType type,
      BigDecimal amount,
      String note,
      Instant transactionDate,
      TransactionSource source) {
    validateAmountPositive(amount);
    BigDecimal normalizedAmount = MoneyUtils.scale(amount);

    Wallet wallet = lockWalletAnyStateOrThrow(walletId, userId);
    if (wallet.isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }

    Category category = resolveAndValidateCategory(categoryId, userId, type);
    Instant effectiveDate = transactionDate != null ? transactionDate : Instant.now();

    applyBalanceDelta(wallet, type, normalizedAmount);
    walletRepository.save(wallet);

    Transaction tx =
        Transaction.builder()
            .wallet(wallet)
            .category(category)
            .type(type)
            .amount(normalizedAmount)
            .note(normalizeNote(note))
            .transactionDate(effectiveDate)
            .source(source != null ? source : TransactionSource.MANUAL)
            .build();

    Transaction saved = transactionRepository.saveAndFlush(tx);

    if (type == TransactionType.EXPENSE) {
      publishExpenseEvent(userId, Set.of(category.getId()), Set.of(toYearMonth(effectiveDate)));
    }

    log.info(
        "Recorded transaction id={} source={} type={} amount={} wallet={}",
        saved.getId(),
        saved.getSource(),
        type,
        amount,
        walletId);
    return saved;
  }

  @Override
  @Transactional
  public Transaction updateTransaction(
      UUID userId, UUID transactionId, UpdateTransactionRequest request) {
    validateAmountPositive(request.amount());
    BigDecimal normalizedAmount = MoneyUtils.scale(request.amount());

    Transaction tx = lockOwnedTransactionOrThrow(transactionId, userId);
    guardSplitBillSettlement(transactionId);

    UUID oldWalletId = tx.getWallet().getId();
    UUID targetWalletId = request.walletId() != null ? request.walletId() : oldWalletId;

    TransactionType oldType = tx.getType();
    BigDecimal oldAmount = tx.getAmount();
    UUID oldCategoryId = tx.getCategory().getId();
    Instant oldDate = tx.getTransactionDate();

    Category newCategory = resolveAndValidateCategory(request.categoryId(), userId, request.type());

    Wallet oldWallet;
    Wallet targetWallet;

    if (oldWalletId.equals(targetWalletId)) {
      oldWallet = lockWalletAnyStateOrThrow(oldWalletId, userId);
      targetWallet = oldWallet;
    } else {
      // Deterministic lexicographical UUID locking order (unsigned, matches PostgreSQL UUID order)
      UUID firstId =
          oldWalletId.toString().compareTo(targetWalletId.toString()) < 0
              ? oldWalletId
              : targetWalletId;
      UUID secondId = firstId.equals(oldWalletId) ? targetWalletId : oldWalletId;

      Wallet firstWallet = lockWalletAnyStateOrThrow(firstId, userId);
      Wallet secondWallet = lockWalletAnyStateOrThrow(secondId, userId);

      oldWallet = firstId.equals(oldWalletId) ? firstWallet : secondWallet;
      targetWallet = firstId.equals(targetWalletId) ? firstWallet : secondWallet;

      if (targetWallet.isArchived()) {
        throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
      }
    }

    // Step 1: Revert old impact on oldWallet
    revertBalanceDelta(oldWallet, oldType, oldAmount);
    // Step 2: Apply new impact on targetWallet
    applyBalanceDelta(targetWallet, request.type(), normalizedAmount);

    walletRepository.save(oldWallet);
    if (!oldWalletId.equals(targetWalletId)) {
      walletRepository.save(targetWallet);
    }

    tx.setWallet(targetWallet);
    tx.setCategory(newCategory);
    tx.setType(request.type());
    tx.setAmount(normalizedAmount);
    tx.setNote(normalizeNote(request.note()));
    tx.setTransactionDate(request.transactionDate());

    Transaction saved = transactionRepository.saveAndFlush(tx);

    if (oldType == TransactionType.EXPENSE || request.type() == TransactionType.EXPENSE) {
      Set<UUID> categories = new HashSet<>();
      Set<YearMonth> months = new HashSet<>();
      if (oldType == TransactionType.EXPENSE) {
        categories.add(oldCategoryId);
        months.add(toYearMonth(oldDate));
      }
      if (request.type() == TransactionType.EXPENSE) {
        categories.add(newCategory.getId());
        months.add(toYearMonth(request.transactionDate()));
      }
      publishExpenseEvent(userId, categories, months);
    }

    return saved;
  }

  @Override
  @Transactional
  public Transaction quickChangeCategory(UUID userId, UUID transactionId, UUID newCategoryId) {
    Transaction tx = lockOwnedTransactionOrThrow(transactionId, userId);
    guardSplitBillSettlement(transactionId);

    UUID oldCategoryId = tx.getCategory().getId();
    Category newCategory = resolveAndValidateCategory(newCategoryId, userId, tx.getType());

    tx.setCategory(newCategory);
    Transaction saved = transactionRepository.saveAndFlush(tx);

    if (tx.getType() == TransactionType.EXPENSE) {
      Set<UUID> categories = new HashSet<>();
      categories.add(oldCategoryId);
      categories.add(newCategory.getId());
      publishExpenseEvent(userId, categories, Set.of(toYearMonth(tx.getTransactionDate())));
    }

    return saved;
  }

  @Override
  @Transactional
  public void deleteTransaction(UUID userId, UUID transactionId, boolean bypassSplitBillGuard) {
    Transaction tx = lockOwnedTransactionOrThrow(transactionId, userId);
    if (!bypassSplitBillGuard) {
      guardSplitBillSettlement(transactionId);
    }

    Wallet wallet = lockWalletAnyStateOrThrow(tx.getWallet().getId(), userId);
    revertBalanceDelta(wallet, tx.getType(), tx.getAmount());
    walletRepository.save(wallet);

    TransactionType deletedType = tx.getType();
    UUID deletedCategoryId = tx.getCategory().getId();
    Instant deletedDate = tx.getTransactionDate();

    transactionRepository.delete(tx);
    transactionRepository.flush();

    if (deletedType == TransactionType.EXPENSE) {
      publishExpenseEvent(userId, Set.of(deletedCategoryId), Set.of(toYearMonth(deletedDate)));
    }
    log.info("Deleted transaction id={} for user={}", transactionId, userId);
  }

  private void validateAmountPositive(BigDecimal amount) {
    if (amount == null
        || amount.compareTo(MIN_AMOUNT) < 0
        || amount.compareTo(MAX_AMOUNT) > 0
        || amount.stripTrailingZeros().scale() > 2) {
      throw new BaseAppException(TransactionErrorCode.TRANSACTION_AMOUNT_INVALID);
    }
  }

  private Transaction lockOwnedTransactionOrThrow(UUID transactionId, UUID userId) {
    return transactionRepository
        .findByIdAndUserIdForUpdate(transactionId, userId)
        .orElseThrow(() -> new BaseAppException(TransactionErrorCode.TRANSACTION_NOT_FOUND));
  }

  private void guardSplitBillSettlement(UUID transactionId) {
    if (billParticipantRepository.existsByTransactionId(transactionId)) {
      throw new BaseAppException(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE);
    }
  }

  private Wallet lockWalletAnyStateOrThrow(UUID walletId, UUID userId) {
    return walletRepository
        .findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId)
        .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
  }

  private Category resolveAndValidateCategory(
      UUID categoryId, UUID userId, TransactionType expectedType) {
    Category category =
        categoryRepository
            .findAvailableByIdForUser(categoryId, userId)
            .orElseThrow(() -> new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    if (category.getType() != expectedType) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_TYPE_MISMATCH);
    }
    return category;
  }

  private void applyBalanceDelta(Wallet wallet, TransactionType type, BigDecimal amount) {
    BigDecimal current =
        wallet.getBalance() != null ? MoneyUtils.scale(wallet.getBalance()) : MoneyUtils.ZERO;
    if (type == TransactionType.EXPENSE) {
      wallet.setBalance(current.subtract(amount));
    } else {
      wallet.setBalance(current.add(amount));
    }
  }

  private void revertBalanceDelta(Wallet wallet, TransactionType oldType, BigDecimal oldAmount) {
    BigDecimal current =
        wallet.getBalance() != null ? MoneyUtils.scale(wallet.getBalance()) : MoneyUtils.ZERO;
    if (oldType == TransactionType.EXPENSE) {
      wallet.setBalance(current.add(oldAmount));
    } else {
      wallet.setBalance(current.subtract(oldAmount));
    }
  }

  private YearMonth toYearMonth(Instant instant) {
    return YearMonth.from(instant.atZone(BUSINESS_ZONE));
  }

  private void publishExpenseEvent(UUID userId, Set<UUID> categories, Set<YearMonth> months) {
    eventPublisher.publishEvent(new TransactionChangedEvent(userId, categories, months));
  }

  private String normalizeNote(String note) {
    if (note == null || note.isBlank()) {
      return null;
    }
    return note.trim();
  }
}
