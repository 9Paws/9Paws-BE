package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.BillParticipant;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BillParticipantRepository extends JpaRepository<BillParticipant, UUID> {

  List<BillParticipant> findByBillId(UUID billId);

  Optional<BillParticipant> findByIdAndBillId(UUID id, UUID billId);

  boolean existsByTransactionId(UUID transactionId);

  List<BillParticipant> findByBillIdOrderByIsHostDescNameAscIdAsc(UUID billId);

  List<BillParticipant> findByBillIdInOrderByIsHostDescNameAscIdAsc(Collection<UUID> billIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT bp FROM BillParticipant bp WHERE bp.id = :id AND bp.bill.id = :billId")
  Optional<BillParticipant> findByIdAndBillIdForUpdate(
      @Param("id") UUID id, @Param("billId") UUID billId);

  boolean existsByBillIdAndTransactionIsNotNull(UUID billId);

  boolean existsByBillIdAndIsHostFalseAndPaymentStatus(
      UUID billId, ParticipantPaymentStatus status);

  boolean existsByBillIdAndIsHostFalseAndPaymentStatusNot(
      UUID billId, ParticipantPaymentStatus status);

  boolean existsByBillIdAndIsHostFalseAndPaymentStatusIn(
      UUID billId, Collection<ParticipantPaymentStatus> statuses);
}
