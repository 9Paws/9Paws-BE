package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.RecurringTransaction;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RecurringTransactionRepository extends JpaRepository<RecurringTransaction, UUID> {

  @Query("SELECT r FROM RecurringTransaction r WHERE r.wallet.user.id = :userId")
  List<RecurringTransaction> findAllByUserId(@Param("userId") UUID userId);

  @Query("SELECT r FROM RecurringTransaction r WHERE r.id = :id AND r.wallet.user.id = :userId")
  Optional<RecurringTransaction> findByIdAndUserId(
      @Param("id") UUID id, @Param("userId") UUID userId);

  List<RecurringTransaction> findByIsActiveTrueAndNextOccurrenceDateLessThanEqual(LocalDate date);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "UPDATE RecurringTransaction r SET r.isActive = false WHERE r.wallet.id = :walletId AND r.isActive = true")
  int deactivateAllByWalletId(@Param("walletId") UUID walletId);

  boolean existsByCategoryId(UUID categoryId);

  @Query(
      """
      SELECT r FROM RecurringTransaction r
      JOIN FETCH r.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH r.category c
      WHERE w.user.id = :userId
        AND (:isActive IS NULL OR r.isActive = :isActive)
      ORDER BY r.isActive DESC, r.nextOccurrenceDate ASC, r.createdAt DESC
      """)
  List<RecurringTransaction> findAllByUserIdWithDetails(
      @Param("userId") UUID userId, @Param("isActive") Boolean isActive);

  @Query(
      """
      SELECT r FROM RecurringTransaction r
      JOIN FETCH r.wallet w
      LEFT JOIN FETCH w.provider p
      JOIN FETCH r.category c
      WHERE r.id = :id AND w.user.id = :userId
      """)
  Optional<RecurringTransaction> findByIdAndUserIdWithDetails(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT r FROM RecurringTransaction r
      WHERE r.id = :id
        AND EXISTS (SELECT 1 FROM Wallet w WHERE w.id = r.wallet.id AND w.user.id = :userId)
      """)
  Optional<RecurringTransaction> findByIdAndUserIdForUpdate(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM RecurringTransaction r WHERE r.id = :id")
  Optional<RecurringTransaction> findByIdForUpdate(@Param("id") UUID id);

  @Query(
      "SELECT r.id FROM RecurringTransaction r WHERE r.isActive = true AND r.nextOccurrenceDate <= :date")
  List<UUID> findDueActiveIds(@Param("date") LocalDate date);
}
