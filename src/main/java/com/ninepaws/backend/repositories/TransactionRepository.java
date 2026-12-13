package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.repositories.projection.CategorySpendingProjection;
import com.ninepaws.backend.repositories.projection.MonthlyExpenseProjection;
import com.ninepaws.backend.repositories.projection.TransactionTypeTotalProjection;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

  @Query(
      """
        SELECT t FROM Transaction t
        JOIN FETCH t.wallet w
        LEFT JOIN FETCH w.provider p
        JOIN FETCH t.category c
        WHERE t.id = :id AND w.user.id = :userId
        """)
  Optional<Transaction> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT t FROM Transaction t
      WHERE t.id = :id
        AND EXISTS (SELECT 1 FROM Wallet w WHERE w.id = t.wallet.id AND w.user.id = :userId)
      """)
  Optional<Transaction> findByIdAndUserIdForUpdate(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Query(
      value =
          """
        SELECT t FROM Transaction t
        JOIN t.wallet w
        WHERE w.user.id = :userId
        ORDER BY t.transactionDate DESC
        """,
      countQuery =
          """
        SELECT COUNT(t) FROM Transaction t
        JOIN t.wallet w
        WHERE w.user.id = :userId
        """)
  Page<Transaction> findAllByUserId(@Param("userId") UUID userId, Pageable pageable);

  @Query(
      """
      SELECT t FROM Transaction t
      JOIN FETCH t.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH t.category c
      WHERE w.user.id = :userId
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
        AND (:type IS NULL OR t.type = :type)
        AND (:categoryId IS NULL OR c.id = :categoryId)
        AND (:walletId IS NULL OR w.id = :walletId)
        AND (:keyword IS NULL OR :keyword = ''
             OR LOWER(COALESCE(t.note, '')) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(w.name) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\')
      ORDER BY t.transactionDate DESC, t.createdAt DESC
      """)
  List<Transaction> findMonthlyHistory(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("type") TransactionType type,
      @Param("categoryId") UUID categoryId,
      @Param("walletId") UUID walletId,
      @Param("keyword") String keyword);

  boolean existsByCategoryId(UUID categoryId);

  @Query(
      """
      SELECT t.type AS type, COALESCE(SUM(t.amount), 0) AS totalAmount
      FROM Transaction t
      JOIN t.wallet w
      WHERE w.user.id = :userId
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
      GROUP BY t.type
      """)
  List<TransactionTypeTotalProjection> summarizeAmountsByType(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant);

  @Query(
      """
      SELECT c.id AS categoryId,
             c.name AS categoryName,
             c.iconUrl AS iconUrl,
             c.colorCode AS colorCode,
             SUM(t.amount) AS totalAmount,
             COUNT(t) AS transactionCount
      FROM Transaction t
      JOIN t.wallet w
      JOIN t.category c
      WHERE w.user.id = :userId
        AND t.type = com.ninepaws.backend.enums.TransactionType.EXPENSE
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
      GROUP BY c.id, c.name, c.iconUrl, c.colorCode
      ORDER BY SUM(t.amount) DESC, c.name ASC
      """)
  List<CategorySpendingProjection> summarizeExpenseByCategory(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant);

  @Query(
      """
      SELECT COALESCE(SUM(t.amount), 0)
      FROM Transaction t
      JOIN t.wallet w
      WHERE w.user.id = :userId
        AND t.type = com.ninepaws.backend.enums.TransactionType.EXPENSE
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
        AND (:categoryId IS NULL OR t.category.id = :categoryId)
      """)
  BigDecimal sumExpenseBetween(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("categoryId") UUID categoryId);

  @Query(
      value =
          """
      SELECT CAST(EXTRACT(YEAR FROM (t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh')) AS INTEGER) AS year,
             CAST(EXTRACT(MONTH FROM (t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh')) AS INTEGER) AS month,
             COALESCE(SUM(t.amount), 0) AS "totalAmount"
      FROM transactions t
      INNER JOIN wallets w ON w.id = t.wallet_id
      WHERE w.user_id = :userId
        AND t.type = 'EXPENSE'
        AND t.transaction_date >= :startInstant
        AND t.transaction_date < :endInstant
        AND (CAST(:categoryId AS uuid) IS NULL OR t.category_id = CAST(:categoryId AS uuid))
      GROUP BY CAST(EXTRACT(YEAR FROM (t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh')) AS INTEGER),
               CAST(EXTRACT(MONTH FROM (t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh')) AS INTEGER)
      ORDER BY year ASC, month ASC
      """,
      nativeQuery = true)
  List<MonthlyExpenseProjection> findMonthlyExpenseBuckets(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("categoryId") UUID categoryId);

  @Query(
      """
      SELECT t FROM Transaction t
      JOIN FETCH t.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH t.category c
      WHERE w.user.id = :userId
        AND t.type = com.ninepaws.backend.enums.TransactionType.EXPENSE
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
        AND (:categoryId IS NULL OR c.id = :categoryId)
      ORDER BY t.transactionDate DESC, t.createdAt DESC
      """)
  List<Transaction> findExpenseTransactionsForBudget(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("categoryId") UUID categoryId);

  @Query(
      """
      SELECT t FROM Transaction t
      JOIN FETCH t.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH t.category c
      WHERE w.user.id = :userId
        AND t.type = com.ninepaws.backend.enums.TransactionType.EXPENSE
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
        AND (:categoryId IS NULL OR c.id = :categoryId)
        AND t.amount >= :minAmount
      ORDER BY t.amount DESC, t.transactionDate DESC, t.createdAt DESC
      """)
  List<Transaction> findLargeExpenseTransactionsForBudget(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("categoryId") UUID categoryId,
      @Param("minAmount") BigDecimal minAmount);

  @Query(
      """
      SELECT t FROM Transaction t
      JOIN FETCH t.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH t.category c
      WHERE w.user.id = :userId
        AND t.type = com.ninepaws.backend.enums.TransactionType.EXPENSE
        AND t.transactionDate >= :startInstant
        AND t.transactionDate < :endInstant
        AND (:categoryId IS NULL OR c.id = :categoryId)
      ORDER BY t.amount DESC, t.transactionDate DESC, t.createdAt DESC
      """)
  List<Transaction> findTopExpenseTransactionsForBudget(
      @Param("userId") UUID userId,
      @Param("startInstant") Instant startInstant,
      @Param("endInstant") Instant endInstant,
      @Param("categoryId") UUID categoryId,
      Pageable pageable);
}
