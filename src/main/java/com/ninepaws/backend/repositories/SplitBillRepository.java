package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.SplitBill;
import com.ninepaws.backend.enums.SplitBillStatus;
import jakarta.persistence.LockModeType;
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
public interface SplitBillRepository extends JpaRepository<SplitBill, UUID> {

  Optional<SplitBill> findByShareToken(String shareToken);

  @Query("SELECT sb FROM SplitBill sb WHERE sb.id = :id AND sb.receivingWallet.user.id = :userId")
  Optional<SplitBill> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

  @Query(
      value =
          "SELECT sb FROM SplitBill sb WHERE sb.receivingWallet.user.id = :userId ORDER BY sb.eventDate DESC",
      countQuery = "SELECT COUNT(sb) FROM SplitBill sb WHERE sb.receivingWallet.user.id = :userId")
  Page<SplitBill> findAllByUserId(@Param("userId") UUID userId, Pageable pageable);

  boolean existsByReceivingWalletIdAndStatus(UUID receivingWalletId, SplitBillStatus status);

  @Query(
      value =
          """
      SELECT sb FROM SplitBill sb
      JOIN FETCH sb.receivingWallet w
      WHERE w.user.id = :userId
        AND (:status IS NULL OR sb.status = :status)
        AND (:keyword IS NULL OR :keyword = ''
             OR LOWER(sb.title) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(COALESCE(sb.locationName, '')) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\')
      ORDER BY sb.eventDate DESC, sb.createdAt DESC
      """,
      countQuery =
          """
      SELECT COUNT(sb) FROM SplitBill sb
      JOIN sb.receivingWallet w
      WHERE w.user.id = :userId
        AND (:status IS NULL OR sb.status = :status)
        AND (:keyword IS NULL OR :keyword = ''
             OR LOWER(sb.title) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(COALESCE(sb.locationName, '')) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\')
      """)
  Page<SplitBill> findByUserIdWithFilters(
      @Param("userId") UUID userId,
      @Param("status") SplitBillStatus status,
      @Param("keyword") String keyword,
      Pageable pageable);

  @Query(
      """
      SELECT sb FROM SplitBill sb
      JOIN FETCH sb.receivingWallet w
      LEFT JOIN FETCH w.provider p
      WHERE sb.id = :id AND w.user.id = :userId
      """)
  Optional<SplitBill> findByIdAndUserIdWithWallet(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT sb FROM SplitBill sb
      WHERE sb.id = :id
        AND EXISTS (SELECT 1 FROM Wallet w WHERE w.id = sb.receivingWallet.id AND w.user.id = :userId)
      """)
  Optional<SplitBill> findByIdAndUserIdForUpdate(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Query(
      """
      SELECT sb FROM SplitBill sb
      JOIN FETCH sb.receivingWallet w
      LEFT JOIN FETCH w.provider p
      WHERE sb.shareToken = :shareToken
      """)
  Optional<SplitBill> findByShareTokenWithDetails(@Param("shareToken") String shareToken);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT sb FROM SplitBill sb WHERE sb.shareToken = :shareToken")
  Optional<SplitBill> findByShareTokenForUpdate(@Param("shareToken") String shareToken);
}
