package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.WalletType;
import jakarta.persistence.LockModeType;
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
public interface WalletRepository extends JpaRepository<Wallet, UUID> {

  List<Wallet> findByUserIdAndIsArchivedFalse(UUID userId);

  Optional<Wallet> findByIdAndUserIdAndIsArchivedFalse(UUID id, UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT w FROM Wallet w WHERE w.id = :id AND w.user.id = :userId AND w.isArchived = false")
  Optional<Wallet> findByIdAndUserIdForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT w FROM Wallet w WHERE w.id = :id AND w.user.id = :userId")
  Optional<Wallet> findByIdAndUserIdForUpdateAnyArchiveState(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Query(
      """
      SELECT w FROM Wallet w
      LEFT JOIN FETCH w.provider p
      WHERE w.user.id = :userId
        AND w.isArchived = false
        AND (:type IS NULL OR w.type = :type)
      ORDER BY w.isDefault DESC, w.createdAt ASC
      """)
  List<Wallet> findAllActiveByUserIdWithProvider(
      @Param("userId") UUID userId, @Param("type") WalletType type);

  @Query(
      """
      SELECT w FROM Wallet w
      LEFT JOIN FETCH w.provider p
      WHERE w.id = :id AND w.user.id = :userId
      """)
  Optional<Wallet> findByIdAndUserIdWithProvider(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE Wallet w SET w.isDefault = false WHERE w.user.id = :userId AND w.isDefault = true")
  int clearDefaultByUserId(@Param("userId") UUID userId);

  boolean existsByUserIdAndIsArchivedFalseAndIsDefaultTrue(UUID userId);

  Optional<Wallet> findFirstByUserIdAndIsArchivedFalseAndTypeNotOrderByUpdatedAtDesc(
      UUID userId, WalletType excludedType);
}
