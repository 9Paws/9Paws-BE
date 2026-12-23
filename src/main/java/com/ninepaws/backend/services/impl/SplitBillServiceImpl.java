package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.splitbill.CreateSplitBillRequest;
import com.ninepaws.backend.dtos.splitbill.CreateSplitItemRequest;
import com.ninepaws.backend.dtos.splitbill.CreateSplitParticipantRequest;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse.PublicParticipant;
import com.ninepaws.backend.dtos.splitbill.SplitBillDetailResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillItemResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillItemResponse.ShareDetail;
import com.ninepaws.backend.dtos.splitbill.SplitBillParticipantResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.entities.BillItem;
import com.ninepaws.backend.entities.BillItemShare;
import com.ninepaws.backend.entities.BillParticipant;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.SplitBill;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.SplitBillParticipantFilter;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.BillItemRepository;
import com.ninepaws.backend.repositories.BillItemShareRepository;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.SplitBillService;
import com.ninepaws.backend.services.TransactionLedgerService;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ComputedItem;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ComputedItemShare;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ComputedParticipant;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ItemInput;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ParticipantInput;
import com.ninepaws.backend.services.impl.SplitBillCalculator.SplitCalculationResult;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.QueryUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SplitBillServiceImpl implements SplitBillService {

  private static final int MAX_PAGE_SIZE = 100;
  private static final int SHARE_TOKEN_BYTES = 24;
  private static final int MAX_NOTE_LENGTH = 255;
  private static final int MAX_NOTIFICATION_TITLE_LENGTH = 200;
  private static final Locale VN_LOCALE = Locale.of("vi", "VN");
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();
  private static final Set<ParticipantPaymentStatus> UNSETTLED_STATUSES =
      EnumSet.of(ParticipantPaymentStatus.UNPAID, ParticipantPaymentStatus.PENDING_CONFIRMATION);
  private static final Set<ParticipantPaymentStatus> SETTLED_STATUSES =
      EnumSet.of(
          ParticipantPaymentStatus.PAID_BY_HOST,
          ParticipantPaymentStatus.PAID_TRANSFER,
          ParticipantPaymentStatus.PAID_CASH);

  private static final UUID SYSTEM_FOOD_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000001");
  private static final UUID SYSTEM_SHOPPING_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000002");
  private static final UUID SYSTEM_SOCIAL_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000012");
  private static final UUID SYSTEM_CAFE_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000014");
  private static final UUID SYSTEM_OTHER_EXPENSE_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000016");
  private static final UUID SYSTEM_BILL_COLLECTION_CATEGORY_ID =
      UUID.fromString("b0000002-0000-0000-0000-000000000005");

  private static final Comparator<BillParticipant> PARTICIPANT_DISPLAY_ORDER =
      Comparator.comparing(BillParticipant::isHost)
          .reversed()
          .thenComparing(BillParticipant::getName, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(BillParticipant::getId, Comparator.nullsLast(Comparator.naturalOrder()));

  private final SplitBillRepository splitBillRepository;
  private final BillParticipantRepository billParticipantRepository;
  private final BillItemRepository billItemRepository;
  private final BillItemShareRepository billItemShareRepository;
  private final WalletRepository walletRepository;
  private final ProviderRepository providerRepository;
  private final NotificationRepository notificationRepository;
  private final TransactionLedgerService transactionLedgerService;
  private final SplitBillCalculator splitBillCalculator;
  private final VietQrPayloadBuilder vietQrPayloadBuilder;

  private record FriendProgressMetrics(
      BigDecimal totalToCollect,
      BigDecimal collectedAmount,
      BigDecimal remainingToCollect,
      int paidFriendsCount,
      int totalFriendsCount,
      BigDecimal progressPercent,
      int allCount,
      int unpaidCount,
      int paidCount) {}

  @Override
  @Transactional(readOnly = true)
  public Page<SplitBillSummaryResponse> getSplitBills(
      UUID userId, SplitBillStatus status, String keyword, int page, int size) {
    int normalizedPage = Math.max(page, 0);
    int normalizedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    String escapedKeyword = QueryUtils.normalizeAndEscapeLike(keyword);

    Page<SplitBill> billPage =
        splitBillRepository.findByUserIdWithFilters(
            userId, status, escapedKeyword, PageRequest.of(normalizedPage, normalizedSize));

    List<UUID> billIds = billPage.getContent().stream().map(SplitBill::getId).toList();
    Map<UUID, List<BillParticipant>> participantsByBill =
        billIds.isEmpty()
            ? Collections.emptyMap()
            : billParticipantRepository
                .findByBillIdInOrderByIsHostDescNameAscIdAsc(billIds)
                .stream()
                .collect(Collectors.groupingBy(bp -> bp.getBill().getId()));

    return billPage.map(
        bill -> {
          List<BillParticipant> participants =
              participantsByBill.getOrDefault(bill.getId(), List.of());
          FriendProgressMetrics metrics = computeMetrics(participants);
          return new SplitBillSummaryResponse(
              bill.getId(),
              bill.getTitle(),
              bill.getTag(),
              bill.getTotalAmount(),
              bill.getSplitMethod(),
              bill.getEventDate(),
              bill.getLocationName(),
              bill.getStatus(),
              bill.getShareToken(),
              metrics.totalToCollect(),
              metrics.collectedAmount(),
              metrics.remainingToCollect(),
              metrics.paidFriendsCount(),
              metrics.totalFriendsCount(),
              metrics.progressPercent(),
              bill.getCreatedAt());
        });
  }

  @Override
  @Transactional(readOnly = true)
  public SplitBillDetailResponse getSplitBillDetail(
      UUID userId, UUID billId, SplitBillParticipantFilter participantFilter) {
    SplitBill bill =
        splitBillRepository
            .findByIdAndUserIdWithWallet(billId, userId)
            .orElseThrow(() -> new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    List<BillParticipant> participants =
        billParticipantRepository.findByBillIdOrderByIsHostDescNameAscIdAsc(billId);
    List<SplitBillItemResponse> itemResponses = loadItemResponses(bill);

    return buildDetailResponse(
        bill,
        participants,
        itemResponses,
        participantFilter != null ? participantFilter : SplitBillParticipantFilter.ALL);
  }

  @Override
  @Transactional
  public SplitBillDetailResponse createSplitBill(UUID userId, CreateSplitBillRequest request) {
    UUID receivingWalletId = request.receivingWalletId();
    UUID expenseWalletId =
        Boolean.TRUE.equals(request.recordHostExpense()) && request.hostExpenseWalletId() != null
            ? request.hostExpenseWalletId()
            : null;

    Wallet receivingWallet;
    if (expenseWalletId != null && !expenseWalletId.equals(receivingWalletId)) {
      // Lock wallets in canonical UUID string order to preserve the global lock DAG
      if (receivingWalletId.toString().compareTo(expenseWalletId.toString()) < 0) {
        receivingWallet = lockActiveWallet(receivingWalletId, userId);
        lockActiveWallet(expenseWalletId, userId);
      } else {
        lockActiveWallet(expenseWalletId, userId);
        receivingWallet = lockActiveWallet(receivingWalletId, userId);
      }
    } else {
      receivingWallet = lockActiveWallet(receivingWalletId, userId);
    }

    SplitCalculationResult calculation =
        splitBillCalculator.calculate(
            request.totalAmount(),
            request.splitMethod(),
            mapParticipantInputs(request.participants()),
            mapItemInputs(request.items()),
            Boolean.TRUE.equals(request.autoBalanceHost()));

    String bankBin = resolveBankBin(request, receivingWallet);
    String transferMessage =
        resolveTransferMessage(request.vietqrTransferMessage(), request.title());

    SplitBill bill =
        SplitBill.builder()
            .receivingWallet(receivingWallet)
            .title(request.title().trim())
            .tag(trimToNull(request.tag()))
            .totalAmount(calculation.totalAmount())
            .splitMethod(request.splitMethod())
            .eventDate(request.eventDate())
            .locationName(trimToNull(request.locationName()))
            .locationAddress(trimToNull(request.locationAddress()))
            .latitude(request.latitude())
            .longitude(request.longitude())
            .vietqrBankBin(bankBin)
            .vietqrAccountNo(request.vietqrAccountNo().trim())
            .vietqrAccountName(request.vietqrAccountName().trim())
            .vietqrTransferMessage(transferMessage)
            .shareToken(generateShareToken())
            .status(SplitBillStatus.COLLECTING)
            .build();
    SplitBill savedBill = splitBillRepository.save(bill);

    Instant now = Instant.now();
    List<BillParticipant> toSaveParticipants = new ArrayList<>(calculation.participants().size());
    for (ComputedParticipant cp : calculation.participants()) {
      toSaveParticipants.add(
          BillParticipant.builder()
              .bill(savedBill)
              .transaction(null)
              .name(cp.name())
              .avatarUrl(cp.avatarUrl())
              .isHost(cp.isHost())
              .isAutoBalanced(cp.isAutoBalanced())
              .amountOwed(cp.amountOwed())
              .customNote(cp.customNote())
              .paymentStatus(
                  cp.isHost()
                      ? ParticipantPaymentStatus.PAID_BY_HOST
                      : ParticipantPaymentStatus.UNPAID)
              .paidAt(cp.isHost() ? now : null)
              .build());
    }
    List<BillParticipant> savedParticipants = billParticipantRepository.saveAll(toSaveParticipants);

    List<SplitBillItemResponse> itemResponses = new ArrayList<>();
    for (ComputedItem ci : calculation.items()) {
      BillItem savedItem =
          billItemRepository.save(
              BillItem.builder()
                  .bill(savedBill)
                  .name(ci.name())
                  .quantity(ci.quantity())
                  .unitPrice(ci.unitPrice())
                  .totalPrice(ci.totalPrice())
                  .build());
      List<BillItemShare> sharesToSave = new ArrayList<>(ci.shares().size());
      for (ComputedItemShare share : ci.shares()) {
        BillParticipant targetParticipant = savedParticipants.get(share.participantIndex());
        sharesToSave.add(
            BillItemShare.builder()
                .billItem(savedItem)
                .participant(targetParticipant)
                .sharedAmount(share.sharedAmount())
                .build());
      }
      List<BillItemShare> savedShares = billItemShareRepository.saveAll(sharesToSave);
      itemResponses.add(mapItemResponse(savedItem, savedShares));
    }

    if (Boolean.TRUE.equals(request.recordHostExpense())) {
      UUID effectiveExpenseWalletId =
          expenseWalletId != null ? expenseWalletId : receivingWallet.getId();
      UUID expenseCategoryId =
          request.hostExpenseCategoryId() != null
              ? request.hostExpenseCategoryId()
              : resolveCategoryByTag(request.tag());
      transactionLedgerService.recordTransaction(
          userId,
          effectiveExpenseWalletId,
          expenseCategoryId,
          TransactionType.EXPENSE,
          calculation.totalAmount(),
          truncate(request.title().trim(), MAX_NOTE_LENGTH),
          request.eventDate(),
          TransactionSource.SPLIT_BILL);
    }

    List<BillParticipant> orderedParticipants =
        savedParticipants.stream().sorted(PARTICIPANT_DISPLAY_ORDER).toList();
    return buildDetailResponse(
        savedBill, orderedParticipants, itemResponses, SplitBillParticipantFilter.ALL);
  }

  @Override
  @Transactional
  public SplitBillDetailResponse updateParticipantPaymentStatus(
      UUID userId, UUID billId, UUID participantId, ParticipantPaymentStatus targetStatus) {
    if (targetStatus == null || targetStatus == ParticipantPaymentStatus.PAID_BY_HOST) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_STATUS_TRANSITION_INVALID);
    }

    SplitBill bill =
        splitBillRepository
            .findByIdAndUserIdForUpdate(billId, userId)
            .orElseThrow(() -> new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    BillParticipant participant =
        billParticipantRepository
            .findByIdAndBillIdForUpdate(participantId, billId)
            .orElseThrow(
                () -> new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANT_NOT_FOUND));

    if (participant.isHost()) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_HOST_PAYMENT_IMMUTABLE);
    }

    ParticipantPaymentStatus currentStatus = participant.getPaymentStatus();
    if (currentStatus == targetStatus) {
      return getSplitBillDetail(userId, billId, SplitBillParticipantFilter.ALL);
    }

    boolean currentlyUnsettled = isUnsettled(currentStatus);
    boolean targetUnsettled = isUnsettled(targetStatus);

    if (currentlyUnsettled != targetUnsettled && bill.getReceivingWallet().isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }

    if (currentlyUnsettled && !targetUnsettled) {
      if (participant.getAmountOwed().compareTo(BigDecimal.ZERO) > 0) {
        String note =
            truncate(bill.getTitle() + " (" + participant.getName() + ")", MAX_NOTE_LENGTH);
        Transaction incomeTx =
            transactionLedgerService.recordTransaction(
                userId,
                bill.getReceivingWallet().getId(),
                SYSTEM_BILL_COLLECTION_CATEGORY_ID,
                TransactionType.INCOME,
                participant.getAmountOwed(),
                note,
                Instant.now(),
                TransactionSource.SPLIT_BILL);
        participant.setTransaction(incomeTx);
      }
      participant.setPaymentStatus(targetStatus);
      participant.setPaidAt(Instant.now());
      billParticipantRepository.saveAndFlush(participant);

      if (!billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusIn(
          billId, UNSETTLED_STATUSES)) {
        bill.setStatus(SplitBillStatus.COMPLETED);
        splitBillRepository.save(bill);
      }
      notificationRepository.updatePendingSplitBillNotifications(
          userId, billId, participantId, NotificationActionStatus.CONFIRMED);
    } else if (!currentlyUnsettled && targetUnsettled) {
      Transaction existingTx = participant.getTransaction();
      UUID txId = existingTx != null ? existingTx.getId() : null;
      participant.setTransaction(null);
      participant.setPaymentStatus(targetStatus);
      participant.setPaidAt(null);
      billParticipantRepository.saveAndFlush(participant);

      if (txId != null) {
        transactionLedgerService.deleteTransaction(userId, txId, true);
      }
      if (bill.getStatus() != SplitBillStatus.COLLECTING) {
        bill.setStatus(SplitBillStatus.COLLECTING);
        splitBillRepository.save(bill);
      }
    } else if (currentlyUnsettled) {
      // PENDING_CONFIRMATION <-> UNPAID: update status without mutating ledger
      participant.setPaymentStatus(targetStatus);
      billParticipantRepository.saveAndFlush(participant);
      if (currentStatus == ParticipantPaymentStatus.PENDING_CONFIRMATION
          && targetStatus == ParticipantPaymentStatus.UNPAID) {
        notificationRepository.updatePendingSplitBillNotifications(
            userId, billId, participantId, NotificationActionStatus.SKIPPED);
      }
    } else {
      // PAID_TRANSFER <-> PAID_CASH: update method cleanly without duplicating income transaction
      participant.setPaymentStatus(targetStatus);
      billParticipantRepository.saveAndFlush(participant);
    }

    return getSplitBillDetail(userId, billId, SplitBillParticipantFilter.ALL);
  }

  private Wallet lockActiveWallet(UUID walletId, UUID userId) {
    Wallet wallet =
        walletRepository
            .findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId)
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
    if (wallet.isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }
    return wallet;
  }

  @Override
  @Transactional
  public void deleteSplitBill(UUID userId, UUID billId) {
    SplitBill bill =
        splitBillRepository
            .findByIdAndUserIdForUpdate(billId, userId)
            .orElseThrow(() -> new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    if (billParticipantRepository.existsByBillIdAndTransactionIsNotNull(billId)
        || billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusIn(
            billId, SETTLED_STATUSES)) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_BILL_HAS_SETTLED_PAYMENTS);
    }

    splitBillRepository.delete(bill);
  }

  @Override
  @Transactional(readOnly = true)
  public PublicSplitBillResponse getPublicSplitBill(String shareToken) {
    if (shareToken == null || shareToken.isBlank()) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND);
    }

    SplitBill bill =
        splitBillRepository
            .findByShareTokenWithDetails(shareToken.trim())
            .orElseThrow(() -> new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    return buildPublicSplitBillResponse(bill);
  }

  @Override
  @Transactional
  public PublicSplitBillResponse confirmPublicTransfer(String shareToken, UUID participantId) {
    if (shareToken == null || shareToken.isBlank()) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND);
    }

    SplitBill bill =
        splitBillRepository
            .findByShareTokenForUpdate(shareToken.trim())
            .orElseThrow(() -> new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    BillParticipant participant =
        billParticipantRepository
            .findByIdAndBillIdForUpdate(participantId, bill.getId())
            .orElseThrow(
                () -> new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANT_NOT_FOUND));

    if (participant.isHost()) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_HOST_PAYMENT_IMMUTABLE);
    }

    ParticipantPaymentStatus currentStatus = participant.getPaymentStatus();
    if (currentStatus == ParticipantPaymentStatus.PENDING_CONFIRMATION) {
      return buildPublicSplitBillResponse(bill);
    }
    if (isSettled(currentStatus)) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANT_ALREADY_PAID);
    }

    participant.setPaymentStatus(ParticipantPaymentStatus.PENDING_CONFIRMATION);
    billParticipantRepository.saveAndFlush(participant);

    Notification notification =
        Notification.builder()
            .user(bill.getReceivingWallet().getUser())
            .splitBill(bill)
            .billParticipant(participant)
            .type(NotificationType.SPLIT_BILL_TRANSFER_PENDING)
            .title(
                truncate(
                    participant.getName() + " báo đã chuyển khoản", MAX_NOTIFICATION_TITLE_LENGTH))
            .content(
                String.format(
                    "%s báo đã chuyển %s cho hóa đơn \"%s\". Vui lòng kiểm tra tài khoản và xác nhận.",
                    participant.getName(), formatVnd(participant.getAmountOwed()), bill.getTitle()))
            .actionStatus(NotificationActionStatus.PENDING)
            .isRead(false)
            .build();
    notificationRepository.saveAndFlush(notification);

    return buildPublicSplitBillResponse(bill);
  }

  private PublicSplitBillResponse buildPublicSplitBillResponse(SplitBill bill) {
    List<BillParticipant> participants =
        billParticipantRepository.findByBillIdOrderByIsHostDescNameAscIdAsc(bill.getId());
    FriendProgressMetrics metrics = computeMetrics(participants);
    List<SplitBillItemResponse> items = loadItemResponses(bill);
    String bankName = resolveBankName(bill.getVietqrBankBin());

    List<PublicParticipant> publicParticipants =
        participants.stream()
            .map(
                p ->
                    new PublicParticipant(
                        p.getId(),
                        p.getName(),
                        p.getAvatarUrl(),
                        p.isHost(),
                        p.getAmountOwed(),
                        p.getCustomNote(),
                        p.getPaymentStatus(),
                        p.getPaidAt(),
                        buildVietQrForParticipant(bill, p)))
            .toList();

    return new PublicSplitBillResponse(
        bill.getTitle(),
        bill.getTag(),
        bill.getTotalAmount(),
        bill.getSplitMethod(),
        bill.getEventDate(),
        bill.getLocationName(),
        bill.getLocationAddress(),
        bill.getLatitude(),
        bill.getLongitude(),
        bill.getStatus(),
        bill.getVietqrBankBin(),
        bankName,
        bill.getVietqrAccountNo(),
        bill.getVietqrAccountName(),
        bill.getVietqrTransferMessage(),
        metrics.totalToCollect(),
        metrics.collectedAmount(),
        metrics.remainingToCollect(),
        metrics.paidFriendsCount(),
        metrics.totalFriendsCount(),
        metrics.progressPercent(),
        publicParticipants,
        items);
  }

  private SplitBillDetailResponse buildDetailResponse(
      SplitBill bill,
      List<BillParticipant> participants,
      List<SplitBillItemResponse> itemResponses,
      SplitBillParticipantFilter filter) {
    FriendProgressMetrics metrics = computeMetrics(participants);
    String bankName = resolveBankName(bill.getVietqrBankBin());

    List<SplitBillParticipantResponse> filteredParticipants =
        participants.stream()
            .filter(p -> matchesFilter(p, filter))
            .map(
                p ->
                    new SplitBillParticipantResponse(
                        p.getId(),
                        p.getName(),
                        p.getAvatarUrl(),
                        p.isHost(),
                        p.isAutoBalanced(),
                        p.getAmountOwed(),
                        p.getCustomNote(),
                        p.getPaymentStatus(),
                        p.getPaidAt(),
                        p.getTransaction() != null ? p.getTransaction().getId() : null,
                        buildVietQrForParticipant(bill, p)))
            .toList();

    return new SplitBillDetailResponse(
        bill.getId(),
        bill.getTitle(),
        bill.getTag(),
        bill.getTotalAmount(),
        bill.getSplitMethod(),
        bill.getEventDate(),
        bill.getLocationName(),
        bill.getLocationAddress(),
        bill.getLatitude(),
        bill.getLongitude(),
        bill.getStatus(),
        bill.getShareToken(),
        TransactionWalletSummary.from(bill.getReceivingWallet()),
        bill.getVietqrBankBin(),
        bankName,
        bill.getVietqrAccountNo(),
        bill.getVietqrAccountName(),
        bill.getVietqrTransferMessage(),
        metrics.totalToCollect(),
        metrics.collectedAmount(),
        metrics.remainingToCollect(),
        metrics.paidFriendsCount(),
        metrics.totalFriendsCount(),
        metrics.progressPercent(),
        metrics.allCount(),
        metrics.unpaidCount(),
        metrics.paidCount(),
        filteredParticipants,
        itemResponses,
        bill.getCreatedAt(),
        bill.getUpdatedAt());
  }

  private List<SplitBillItemResponse> loadItemResponses(SplitBill bill) {
    if (bill.getSplitMethod() != SplitMethod.BY_ITEM) {
      return List.of();
    }
    List<BillItem> items = billItemRepository.findByBillIdOrderByNameAscIdAsc(bill.getId());
    if (items.isEmpty()) {
      return List.of();
    }
    Map<UUID, List<BillItemShare>> sharesByItem =
        billItemShareRepository.findByBillIdWithDetails(bill.getId()).stream()
            .collect(Collectors.groupingBy(s -> s.getBillItem().getId()));
    return items.stream()
        .map(item -> mapItemResponse(item, sharesByItem.getOrDefault(item.getId(), List.of())))
        .toList();
  }

  private SplitBillItemResponse mapItemResponse(BillItem item, List<BillItemShare> shares) {
    List<ShareDetail> shareDetails =
        shares.stream()
            .map(
                s ->
                    new ShareDetail(
                        s.getParticipant().getId(),
                        s.getParticipant().getName(),
                        s.getSharedAmount()))
            .toList();
    return new SplitBillItemResponse(
        item.getId(),
        item.getName(),
        item.getQuantity(),
        item.getUnitPrice(),
        item.getTotalPrice(),
        shareDetails);
  }

  private FriendProgressMetrics computeMetrics(List<BillParticipant> participants) {
    BigDecimal totalToCollect = MoneyUtils.ZERO;
    BigDecimal collected = MoneyUtils.ZERO;
    int paidFriendsCount = 0;
    int totalFriendsCount = 0;
    int unpaidCount = 0;
    int paidCount = 0;

    for (BillParticipant p : participants) {
      boolean isPaid = isSettled(p.getPaymentStatus());
      if (isPaid) {
        paidCount++;
      } else {
        unpaidCount++;
      }
      if (!p.isHost()) {
        totalFriendsCount++;
        totalToCollect = MoneyUtils.scale(totalToCollect.add(p.getAmountOwed()));
        if (isPaid) {
          paidFriendsCount++;
          collected = MoneyUtils.scale(collected.add(p.getAmountOwed()));
        }
      }
    }

    BigDecimal remaining = MoneyUtils.scale(totalToCollect.subtract(collected));
    BigDecimal progress;
    if (totalFriendsCount == 0) {
      progress = new BigDecimal("100.0");
    } else if (totalToCollect.compareTo(BigDecimal.ZERO) > 0) {
      progress =
          collected.multiply(new BigDecimal("100")).divide(totalToCollect, 1, RoundingMode.HALF_UP);
    } else {
      progress =
          BigDecimal.valueOf(paidFriendsCount * 100L)
              .divide(BigDecimal.valueOf(totalFriendsCount), 1, RoundingMode.HALF_UP);
    }

    return new FriendProgressMetrics(
        totalToCollect,
        collected,
        remaining,
        paidFriendsCount,
        totalFriendsCount,
        progress,
        participants.size(),
        unpaidCount,
        paidCount);
  }

  private boolean matchesFilter(BillParticipant p, SplitBillParticipantFilter filter) {
    return switch (filter) {
      case ALL -> true;
      case UNPAID -> isUnsettled(p.getPaymentStatus());
      case PAID -> isSettled(p.getPaymentStatus());
    };
  }

  private boolean isUnsettled(ParticipantPaymentStatus status) {
    return status != null && UNSETTLED_STATUSES.contains(status);
  }

  private boolean isSettled(ParticipantPaymentStatus status) {
    return status != null && SETTLED_STATUSES.contains(status);
  }

  private String formatVnd(BigDecimal amount) {
    NumberFormat nf = NumberFormat.getNumberInstance(VN_LOCALE);
    nf.setMaximumFractionDigits(2);
    return nf.format(amount != null ? amount : BigDecimal.ZERO) + " đ";
  }

  private String buildVietQrForParticipant(SplitBill bill, BillParticipant participant) {
    if (participant.isHost()
        || !isUnsettled(participant.getPaymentStatus())
        || participant.getAmountOwed().compareTo(BigDecimal.ZERO) <= 0) {
      return null;
    }
    String baseMsg = bill.getVietqrTransferMessage() != null ? bill.getVietqrTransferMessage() : "";
    String fullMsg = (baseMsg + " " + participant.getName()).trim();
    return vietQrPayloadBuilder.buildPayload(
        bill.getVietqrBankBin(), bill.getVietqrAccountNo(), participant.getAmountOwed(), fullMsg);
  }

  private String resolveBankBin(CreateSplitBillRequest request, Wallet receivingWallet) {
    if (request.vietqrProviderId() != null) {
      Provider provider =
          providerRepository
              .findById(request.vietqrProviderId())
              .orElseThrow(() -> new BaseAppException(WalletErrorCode.PROVIDER_NOT_FOUND));
      if (provider.getBinCode() == null || provider.getBinCode().isBlank()) {
        throw new BaseAppException(SplitBillErrorCode.SPLIT_VIETQR_PROVIDER_REQUIRED);
      }
      return provider.getBinCode().trim();
    }
    if (receivingWallet.getProvider() != null
        && receivingWallet.getProvider().getBinCode() != null
        && !receivingWallet.getProvider().getBinCode().isBlank()) {
      return receivingWallet.getProvider().getBinCode().trim();
    }
    if (request.vietqrBankBin() != null && request.vietqrBankBin().trim().matches("\\d{6}")) {
      return request.vietqrBankBin().trim();
    }
    throw new BaseAppException(SplitBillErrorCode.SPLIT_VIETQR_PROVIDER_REQUIRED);
  }

  private String resolveBankName(String bankBin) {
    if (bankBin == null || bankBin.isBlank()) {
      return null;
    }
    return providerRepository
        .findFirstByBinCodeOrderByIdAsc(bankBin)
        .map(Provider::getShortName)
        .orElse(null);
  }

  private String resolveTransferMessage(String rawMessage, String billTitle) {
    if (rawMessage != null && !rawMessage.isBlank()) {
      return truncate(rawMessage.trim(), 100);
    }
    return vietQrPayloadBuilder.sanitizeAscii("HD " + billTitle, 50);
  }

  private String generateShareToken() {
    byte[] bytes = new byte[SHARE_TOKEN_BYTES];
    SECURE_RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private UUID resolveCategoryByTag(String tag) {
    if (tag == null || tag.isBlank()) {
      return SYSTEM_OTHER_EXPENSE_CATEGORY_ID;
    }
    String normalized = tag.trim().toLowerCase(Locale.ROOT);
    return switch (normalized) {
      case "ăn uống" -> SYSTEM_FOOD_CATEGORY_ID;
      case "cà phê" -> SYSTEM_CAFE_CATEGORY_ID;
      case "mua sắm" -> SYSTEM_SHOPPING_CATEGORY_ID;
      case "du lịch" -> SYSTEM_SOCIAL_CATEGORY_ID;
      default -> SYSTEM_OTHER_EXPENSE_CATEGORY_ID;
    };
  }

  private List<ParticipantInput> mapParticipantInputs(
      List<CreateSplitParticipantRequest> requests) {
    if (requests == null) {
      return List.of();
    }
    return requests.stream()
        .map(
            r ->
                new ParticipantInput(
                    r.name(), r.avatarUrl(), r.isHost(), r.amountOwed(), r.customNote()))
        .toList();
  }

  private List<ItemInput> mapItemInputs(List<CreateSplitItemRequest> requests) {
    if (requests == null) {
      return List.of();
    }
    return requests.stream()
        .map(
            r -> new ItemInput(r.name(), r.quantity(), r.unitPrice(), r.sharedParticipantIndexes()))
        .toList();
  }

  private String trimToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private String truncate(String value, int maxLength) {
    if (value == null || value.length() <= maxLength) {
      return value;
    }
    return value.substring(0, maxLength);
  }
}
