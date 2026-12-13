package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
  Optional<User> findByEmail(String email);

  boolean existsByEmail(String email);

  Optional<User> findByOauthId(String oauthId);

  boolean existsByOauthId(String oauthId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT u FROM User u WHERE u.id = :id")
  Optional<User> findByIdForUpdate(@Param("id") UUID id);

  @Query(
      """
      SELECT u FROM User u
      WHERE u.dailyReminderEnabled = true
        AND u.dailyReminderTime <= :currentTime
        AND NOT EXISTS (
            SELECT 1 FROM Notification n
            WHERE n.user.id = u.id
              AND n.type = com.ninepaws.backend.enums.NotificationType.DAILY_REMINDER
              AND n.createdAt >= :dayStart
              AND n.createdAt < :dayEnd
        )
      """)
  List<User> findUsersNeedingDailyReminder(
      @Param("currentTime") LocalTime currentTime,
      @Param("dayStart") Instant dayStart,
      @Param("dayEnd") Instant dayEnd);
}
