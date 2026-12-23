package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

  Page<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

  Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

  long countByUserIdAndIsReadFalse(UUID userId);

  boolean existsByBudgetIdAndTypeAndTitleStartingWith(
      UUID budgetId, NotificationType type, String titlePrefix);

  @Query(
      value =
          """
      SELECT n FROM Notification n
      LEFT JOIN FETCH n.recurringTransaction rt
      LEFT JOIN FETCH rt.wallet w
      LEFT JOIN FETCH w.provider p
      LEFT JOIN FETCH rt.category c
      LEFT JOIN FETCH n.createdTransaction tx
      LEFT JOIN FETCH n.splitBill sb
      LEFT JOIN FETCH n.billParticipant bp
      WHERE n.user.id = :userId
        AND (:type IS NULL OR n.type = :type)
        AND (:unreadOnly IS NULL OR :unreadOnly = false OR n.isRead = false)
      ORDER BY n.createdAt DESC, n.id ASC
      """,
      countQuery =
          """
      SELECT COUNT(n) FROM Notification n
      WHERE n.user.id = :userId
        AND (:type IS NULL OR n.type = :type)
        AND (:unreadOnly IS NULL OR :unreadOnly = false OR n.isRead = false)
      """)
  Page<Notification> findFilteredByUserId(
      @Param("userId") UUID userId,
      @Param("type") NotificationType type,
      @Param("unreadOnly") Boolean unreadOnly,
      Pageable pageable);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT n FROM Notification n WHERE n.id = :id AND n.user.id = :userId")
  Optional<Notification> findByIdAndUserIdForUpdate(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE Notification n SET n.isRead = true WHERE n.user.id = :userId AND n.isRead = false")
  int markAllAsReadByUserId(@Param("userId") UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      UPDATE Notification n
      SET n.actionStatus = :targetStatus, n.isRead = true
      WHERE n.user.id = :userId
        AND n.splitBill.id = :splitBillId
        AND n.billParticipant.id = :participantId
        AND n.type = com.ninepaws.backend.enums.NotificationType.SPLIT_BILL_TRANSFER_PENDING
        AND n.actionStatus = com.ninepaws.backend.enums.NotificationActionStatus.PENDING
      """)
  int updatePendingSplitBillNotifications(
      @Param("userId") UUID userId,
      @Param("splitBillId") UUID splitBillId,
      @Param("participantId") UUID participantId,
      @Param("targetStatus") NotificationActionStatus targetStatus);
}
