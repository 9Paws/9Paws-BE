package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.enums.ChatMode;
import jakarta.persistence.LockModeType;
import java.util.List;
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
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

  Page<ChatMessage> findByUserIdAndChatModeOrderByCreatedAtDesc(
      UUID userId, ChatMode chatMode, Pageable pageable);

  @Query(
      value =
          """
      SELECT cm FROM ChatMessage cm
      LEFT JOIN FETCH cm.confirmedTransaction tx
      WHERE cm.user.id = :userId
        AND (:chatMode IS NULL OR cm.chatMode = :chatMode)
      ORDER BY cm.createdAt DESC, cm.id ASC
      """,
      countQuery =
          """
      SELECT COUNT(cm) FROM ChatMessage cm
      WHERE cm.user.id = :userId
        AND (:chatMode IS NULL OR cm.chatMode = :chatMode)
      """)
  Page<ChatMessage> findHistoryByUserId(
      @Param("userId") UUID userId, @Param("chatMode") ChatMode chatMode, Pageable pageable);

  @Query(
      """
      SELECT cm FROM ChatMessage cm
      LEFT JOIN FETCH cm.confirmedTransaction tx
      WHERE cm.user.id = :userId
        AND cm.chatMode = :chatMode
      ORDER BY cm.createdAt DESC, cm.id DESC
      """)
  List<ChatMessage> findRecentByUserIdAndChatMode(
      @Param("userId") UUID userId, @Param("chatMode") ChatMode chatMode, Pageable pageable);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT cm FROM ChatMessage cm WHERE cm.id = :id AND cm.user.id = :userId")
  Optional<ChatMessage> findByIdAndUserIdForUpdate(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("DELETE FROM ChatMessage cm WHERE cm.user.id = :userId")
  int deleteByUserId(@Param("userId") UUID userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("DELETE FROM ChatMessage cm WHERE cm.user.id = :userId AND cm.chatMode = :chatMode")
  int deleteByUserIdAndChatMode(@Param("userId") UUID userId, @Param("chatMode") ChatMode chatMode);
}
