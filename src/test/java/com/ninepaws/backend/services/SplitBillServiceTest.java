package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.splitbill.CreateSplitBillRequest;
import com.ninepaws.backend.dtos.splitbill.CreateSplitItemRequest;
import com.ninepaws.backend.dtos.splitbill.CreateSplitParticipantRequest;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillDetailResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.entities.BillItem;
import com.ninepaws.backend.entities.BillParticipant;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.SplitBill;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.BillItemRepository;
import com.ninepaws.backend.repositories.BillItemShareRepository;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.SplitBillCalculator;
import com.ninepaws.backend.services.impl.SplitBillServiceImpl;
import com.ninepaws.backend.services.impl.VietQrPayloadBuilder;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class SplitBillServiceTest {

  private static final UUID FOOD_CAT_ID = UUID.fromString("b0000001-0000-0000-0000-000000000001");
  private static final UUID COLLECTION_CAT_ID =
      UUID.fromString("b0000002-0000-0000-0000-000000000005");

  @Mock private SplitBillRepository splitBillRepository;
  @Mock private BillParticipantRepository billParticipantRepository;
  @Mock private BillItemRepository billItemRepository;
  @Mock private BillItemShareRepository billItemShareRepository;
  @Mock private WalletRepository walletRepository;
  @Mock private ProviderRepository providerRepository;
  @Mock private TransactionLedgerService transactionLedgerService;

  private SplitBillServiceImpl splitBillService;

  private UUID userId;
  private User hostUser;
  private Provider vcbProvider;
  private Wallet vcbWallet;
  private Wallet cashWallet;

  @BeforeEach
  void setUp() {
    splitBillService =
        new SplitBillServiceImpl(
            splitBillRepository,
            billParticipantRepository,
            billItemRepository,
            billItemShareRepository,
            walletRepository,
            providerRepository,
            transactionLedgerService,
            new SplitBillCalculator(),
            new VietQrPayloadBuilder());

    userId = UUID.randomUUID();
    hostUser = User.builder().id(userId).fullName("Tiến").email("tien@test.com").build();
    vcbProvider =
        Provider.builder()
            .id(UUID.randomUUID())
            .code("VCB")
            .binCode("970436")
            .shortName("Vietcombank")
            .fullName("Ngân hàng Vietcombank")
            .type(ProviderType.BANK)
            .build();
    vcbWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(hostUser)
            .provider(vcbProvider)
            .name("VCB chính")
            .type(WalletType.BANK)
            .balance(new BigDecimal("5000000.00"))
            .isArchived(false)
            .build();
    cashWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(hostUser)
            .provider(null)
            .name("Tiền mặt")
            .type(WalletType.CASH)
            .balance(new BigDecimal("1000000.00"))
            .isArchived(false)
            .build();
  }

  @Test
  @DisplayName(
      "Creates BY_ITEM bill, infers BIN from wallet provider, generates shareToken and records Host EXPENSE when toggled")
  void shouldCreateSplitBillAndRecordHostExpense() {
    Instant eventDate = Instant.parse("2026-10-05T12:30:00Z");
    CreateSplitBillRequest req =
        new CreateSplitBillRequest(
            vcbWallet.getId(),
            "Lẩu Haidilao cuối tuần",
            "Ăn uống",
            new BigDecimal("1000000.00"),
            SplitMethod.BY_ITEM,
            eventDate,
            "Haidilao Landmark 81",
            "720A Điện Biên Phủ",
            10.79,
            106.72,
            null,
            null,
            "1029384756",
            "NGUYEN VAN TIEN",
            null,
            false,
            true,
            null,
            null,
            List.of(
                new CreateSplitParticipantRequest("Tiến", null, true, null, null),
                new CreateSplitParticipantRequest("Nam", null, false, null, null),
                new CreateSplitParticipantRequest("Nam", null, false, null, null)),
            List.of(
                new CreateSplitItemRequest(
                    "Nồi lẩu 2 ngăn", 1, new BigDecimal("1000000.00"), List.of(0, 1, 2))));

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(vcbWallet.getId(), userId))
        .thenReturn(Optional.of(vcbWallet));
    when(splitBillRepository.save(any(SplitBill.class)))
        .thenAnswer(
            inv -> {
              SplitBill sb = inv.getArgument(0);
              if (sb.getId() == null) {
                sb.setId(UUID.randomUUID());
              }
              return sb;
            });
    when(billParticipantRepository.saveAll(anyList()))
        .thenAnswer(
            inv -> {
              List<BillParticipant> list = inv.getArgument(0);
              for (BillParticipant p : list) {
                if (p.getId() == null) {
                  p.setId(UUID.randomUUID());
                }
              }
              return list;
            });
    when(billItemRepository.save(any(BillItem.class)))
        .thenAnswer(
            inv -> {
              BillItem bi = inv.getArgument(0);
              if (bi.getId() == null) {
                bi.setId(UUID.randomUUID());
              }
              return bi;
            });
    when(billItemShareRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
    when(providerRepository.findFirstByBinCodeOrderByIdAsc("970436"))
        .thenReturn(Optional.of(vcbProvider));

    SplitBillDetailResponse res = splitBillService.createSplitBill(userId, req);

    assertThat(res.shareToken()).isNotBlank();
    assertThat(res.shareToken().length()).isGreaterThanOrEqualTo(32);
    assertThat(res.vietqrBankBin()).isEqualTo("970436");
    assertThat(res.vietqrBankName()).isEqualTo("Vietcombank");
    assertThat(res.totalToCollect()).isEqualByComparingTo("666666.00");
    assertThat(res.collectedAmount()).isEqualByComparingTo("0.00");
    assertThat(res.paidFriendsCount()).isEqualTo(0);
    assertThat(res.totalFriendsCount()).isEqualTo(2);
    assertThat(res.allCount()).isEqualTo(3);
    assertThat(res.unpaidCount()).isEqualTo(2);
    assertThat(res.paidCount()).isEqualTo(1);
    assertThat(res.participants().get(0).vietqrPayload()).isNull(); // Host has no QR
    assertThat(res.participants().get(1).vietqrPayload()).startsWith("000201010212");

    verify(transactionLedgerService)
        .recordTransaction(
            userId,
            vcbWallet.getId(),
            FOOD_CAT_ID,
            TransactionType.EXPENSE,
            new BigDecimal("1000000.00"),
            "Lẩu Haidilao cuối tuần",
            eventDate,
            TransactionSource.SPLIT_BILL);
  }

  @Test
  @DisplayName(
      "Rejects CASH receiving wallet without vietqrProviderId or 6-digit BIN with SPLIT_708")
  void shouldRejectMissingVietQrBin() {
    CreateSplitBillRequest req =
        new CreateSplitBillRequest(
            cashWallet.getId(),
            "Cafe",
            "Cà phê",
            new BigDecimal("100000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            null,
            null,
            null,
            null,
            null,
            null,
            "1029384756",
            "NGUYEN VAN TIEN",
            null,
            false,
            false,
            null,
            null,
            List.of(
                new CreateSplitParticipantRequest("Tiến", null, true, null, null),
                new CreateSplitParticipantRequest("Lan", null, false, null, null)),
            null);

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(cashWallet.getId(), userId))
        .thenReturn(Optional.of(cashWallet));

    assertThatThrownBy(() -> splitBillService.createSplitBill(userId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_VIETQR_PROVIDER_REQUIRED);
  }

  @Test
  @DisplayName(
      "Lists bills without N+1 queries and skips participant batch query when page is empty")
  void shouldListSplitBillsBatchAndGuardEmptyPage() {
    when(splitBillRepository.findByUserIdWithFilters(userId, null, null, PageRequest.of(0, 20)))
        .thenReturn(new PageImpl<>(List.of()));

    Page<SplitBillSummaryResponse> emptyPage =
        splitBillService.getSplitBills(userId, null, null, 0, 20);
    assertThat(emptyPage.getContent()).isEmpty();
    verify(billParticipantRepository, never()).findByBillIdInOrderByIsHostDescNameAscIdAsc(any());

    UUID billId = UUID.randomUUID();
    SplitBill bill =
        SplitBill.builder()
            .id(billId)
            .receivingWallet(vcbWallet)
            .title("Haidilao")
            .totalAmount(new BigDecimal("300000.00"))
            .splitMethod(SplitMethod.EQUAL)
            .eventDate(Instant.now())
            .vietqrBankBin("970436")
            .vietqrAccountNo("123456")
            .vietqrAccountName("TIEN")
            .shareToken("tok123")
            .status(SplitBillStatus.COLLECTING)
            .build();
    BillParticipant host =
        BillParticipant.builder()
            .id(UUID.randomUUID())
            .bill(bill)
            .name("Tiến")
            .isHost(true)
            .amountOwed(new BigDecimal("100000.00"))
            .paymentStatus(ParticipantPaymentStatus.PAID_BY_HOST)
            .build();
    BillParticipant friend1 =
        BillParticipant.builder()
            .id(UUID.randomUUID())
            .bill(bill)
            .name("An")
            .isHost(false)
            .amountOwed(new BigDecimal("100000.00"))
            .paymentStatus(ParticipantPaymentStatus.PAID_TRANSFER)
            .build();
    BillParticipant friend2 =
        BillParticipant.builder()
            .id(UUID.randomUUID())
            .bill(bill)
            .name("Bình")
            .isHost(false)
            .amountOwed(new BigDecimal("100000.00"))
            .paymentStatus(ParticipantPaymentStatus.UNPAID)
            .build();

    when(splitBillRepository.findByUserIdWithFilters(userId, null, "hai", PageRequest.of(0, 20)))
        .thenReturn(new PageImpl<>(List.of(bill), PageRequest.of(0, 20), 1));
    when(billParticipantRepository.findByBillIdInOrderByIsHostDescNameAscIdAsc(List.of(billId)))
        .thenReturn(List.of(host, friend1, friend2));

    Page<SplitBillSummaryResponse> page =
        splitBillService.getSplitBills(userId, null, " hai ", 0, 20);
    assertThat(page.getContent()).hasSize(1);
    SplitBillSummaryResponse summary = page.getContent().get(0);
    assertThat(summary.totalToCollect()).isEqualByComparingTo("200000.00");
    assertThat(summary.collectedAmount()).isEqualByComparingTo("100000.00");
    assertThat(summary.paidFriendsCount()).isEqualTo(1);
    assertThat(summary.totalFriendsCount()).isEqualTo(2);
    assertThat(summary.progressPercent()).isEqualByComparingTo("50.0");
  }

  @Test
  @DisplayName(
      "Settles friend payment (INCOME Thu nợ bill), prevents duplicate tx on transfer<->cash switch, reverts safely with FK flush before delete")
  void shouldSettleSwitchAndRevertParticipantPayments() {
    UUID billId = UUID.randomUUID();
    UUID friendId = UUID.randomUUID();
    UUID hostId = UUID.randomUUID();

    SplitBill bill =
        SplitBill.builder()
            .id(billId)
            .receivingWallet(vcbWallet)
            .title("Lẩu")
            .totalAmount(new BigDecimal("200000.00"))
            .splitMethod(SplitMethod.EQUAL)
            .eventDate(Instant.now())
            .vietqrBankBin("970436")
            .vietqrAccountNo("1029384756")
            .vietqrAccountName("TIEN")
            .vietqrTransferMessage("HD Lau")
            .shareToken("abc123")
            .status(SplitBillStatus.COLLECTING)
            .build();
    BillParticipant host =
        BillParticipant.builder()
            .id(hostId)
            .bill(bill)
            .name("Tiến")
            .isHost(true)
            .amountOwed(new BigDecimal("100000.00"))
            .paymentStatus(ParticipantPaymentStatus.PAID_BY_HOST)
            .build();
    BillParticipant friend =
        BillParticipant.builder()
            .id(friendId)
            .bill(bill)
            .name("Nam")
            .isHost(false)
            .amountOwed(new BigDecimal("100000.00"))
            .paymentStatus(ParticipantPaymentStatus.UNPAID)
            .build();

    Transaction incomeTx =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(vcbWallet)
            .category(Category.builder().id(COLLECTION_CAT_ID).name("Thu nợ bill").build())
            .type(TransactionType.INCOME)
            .amount(new BigDecimal("100000.00"))
            .source(TransactionSource.SPLIT_BILL)
            .build();

    when(splitBillRepository.findByIdAndUserIdForUpdate(billId, userId))
        .thenReturn(Optional.of(bill));
    when(billParticipantRepository.findByIdAndBillIdForUpdate(friendId, billId))
        .thenReturn(Optional.of(friend));
    when(transactionLedgerService.recordTransaction(
            eq(userId),
            eq(vcbWallet.getId()),
            eq(COLLECTION_CAT_ID),
            eq(TransactionType.INCOME),
            eq(new BigDecimal("100000.00")),
            eq("Lẩu (Nam)"),
            any(Instant.class),
            eq(TransactionSource.SPLIT_BILL)))
        .thenReturn(incomeTx);
    when(billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatus(
            billId, ParticipantPaymentStatus.UNPAID))
        .thenReturn(false);
    when(splitBillRepository.findByIdAndUserIdWithWallet(billId, userId))
        .thenReturn(Optional.of(bill));
    when(billParticipantRepository.findByBillIdOrderByIsHostDescNameAscIdAsc(billId))
        .thenReturn(List.of(host, friend));
    when(providerRepository.findFirstByBinCodeOrderByIdAsc("970436"))
        .thenReturn(Optional.of(vcbProvider));

    // 1. UNPAID -> PAID_TRANSFER
    SplitBillDetailResponse settled =
        splitBillService.updateParticipantPaymentStatus(
            userId, billId, friendId, ParticipantPaymentStatus.PAID_TRANSFER);
    assertThat(settled.status()).isEqualTo(SplitBillStatus.COMPLETED);
    assertThat(friend.getTransaction()).isEqualTo(incomeTx);

    // 2. PAID_TRANSFER -> PAID_CASH (no 2nd tx)
    splitBillService.updateParticipantPaymentStatus(
        userId, billId, friendId, ParticipantPaymentStatus.PAID_CASH);
    assertThat(friend.getPaymentStatus()).isEqualTo(ParticipantPaymentStatus.PAID_CASH);
    verify(transactionLedgerService, org.mockito.Mockito.times(1))
        .recordTransaction(any(), any(), any(), any(), any(), any(), any(), any());

    // 3. Revert PAID_CASH -> UNPAID (must flush null FK BEFORE deleteTransaction(..., true))
    splitBillService.updateParticipantPaymentStatus(
        userId, billId, friendId, ParticipantPaymentStatus.UNPAID);

    InOrder order = inOrder(billParticipantRepository, transactionLedgerService);
    order.verify(billParticipantRepository).saveAndFlush(friend);
    order.verify(transactionLedgerService).deleteTransaction(userId, incomeTx.getId(), true);
    assertThat(friend.getTransaction()).isNull();
    assertThat(bill.getStatus()).isEqualTo(SplitBillStatus.COLLECTING);

    // Host payment immutable -> SPLIT_706; PAID_BY_HOST target -> SPLIT_709
    when(billParticipantRepository.findByIdAndBillIdForUpdate(hostId, billId))
        .thenReturn(Optional.of(host));
    assertThatThrownBy(
            () ->
                splitBillService.updateParticipantPaymentStatus(
                    userId, billId, hostId, ParticipantPaymentStatus.UNPAID))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_HOST_PAYMENT_IMMUTABLE);

    assertThatThrownBy(
            () ->
                splitBillService.updateParticipantPaymentStatus(
                    userId, billId, friendId, ParticipantPaymentStatus.PAID_BY_HOST))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_STATUS_TRANSITION_INVALID);
  }

  @Test
  @DisplayName(
      "Blocks DELETE when settled payments exist (409 SPLIT_707) and hard-deletes when all friends UNPAID")
  void shouldEnforceDeleteGuard() {
    UUID billId = UUID.randomUUID();
    SplitBill bill = SplitBill.builder().id(billId).receivingWallet(vcbWallet).build();
    when(splitBillRepository.findByIdAndUserIdForUpdate(billId, userId))
        .thenReturn(Optional.of(bill));
    when(billParticipantRepository.existsByBillIdAndTransactionIsNotNull(billId)).thenReturn(true);

    assertThatThrownBy(() -> splitBillService.deleteSplitBill(userId, billId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_BILL_HAS_SETTLED_PAYMENTS);
    verify(splitBillRepository, never()).delete(any());

    when(billParticipantRepository.existsByBillIdAndTransactionIsNotNull(billId)).thenReturn(false);
    when(billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusNot(
            billId, ParticipantPaymentStatus.UNPAID))
        .thenReturn(false);

    splitBillService.deleteSplitBill(userId, billId);
    verify(splitBillRepository).delete(bill);
  }

  @Test
  @DisplayName(
      "Public endpoint exposes VietQR without leaking sensitive fields and returns 404 SPLIT_701 when unknown")
  void shouldReturnPublicViewWithoutLeakingSensitiveFields() {
    UUID billId = UUID.randomUUID();
    SplitBill bill =
        SplitBill.builder()
            .id(billId)
            .receivingWallet(vcbWallet)
            .title("Cafe cuối tuần")
            .totalAmount(new BigDecimal("120000.00"))
            .splitMethod(SplitMethod.EQUAL)
            .eventDate(Instant.now())
            .vietqrBankBin("970436")
            .vietqrAccountNo("1029384756")
            .vietqrAccountName("TIEN")
            .vietqrTransferMessage("HD Cafe")
            .shareToken("public_token_123")
            .status(SplitBillStatus.COLLECTING)
            .build();
    BillParticipant host =
        BillParticipant.builder()
            .id(UUID.randomUUID())
            .bill(bill)
            .name("Tiến")
            .isHost(true)
            .amountOwed(new BigDecimal("60000.00"))
            .paymentStatus(ParticipantPaymentStatus.PAID_BY_HOST)
            .build();
    BillParticipant friend =
        BillParticipant.builder()
            .id(UUID.randomUUID())
            .bill(bill)
            .name("Minh")
            .isHost(false)
            .amountOwed(new BigDecimal("60000.00"))
            .paymentStatus(ParticipantPaymentStatus.UNPAID)
            .build();

    when(splitBillRepository.findByShareTokenWithDetails("public_token_123"))
        .thenReturn(Optional.of(bill));
    when(billParticipantRepository.findByBillIdOrderByIsHostDescNameAscIdAsc(billId))
        .thenReturn(List.of(host, friend));
    when(providerRepository.findFirstByBinCodeOrderByIdAsc("970436"))
        .thenReturn(Optional.of(vcbProvider));

    PublicSplitBillResponse pub = splitBillService.getPublicSplitBill("public_token_123");
    assertThat(pub.title()).isEqualTo("Cafe cuối tuần");
    assertThat(pub.participants()).hasSize(2);
    assertThat(pub.participants().get(0).vietqrPayload()).isNull();
    assertThat(pub.participants().get(1).vietqrPayload()).startsWith("000201010212");

    when(splitBillRepository.findByShareTokenWithDetails("missing")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> splitBillService.getPublicSplitBill("missing"))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND);
  }

  @Test
  @DisplayName(
      "Locks dual wallets in UUID order on create and blocks UNPAID revert/settlement on archived wallet")
  void shouldLockWalletsInOrderAndBlockArchivedWalletRevertOrPay() {
    UUID smallerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID largerId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    Wallet wSmall =
        Wallet.builder()
            .id(smallerId)
            .user(hostUser)
            .provider(vcbProvider)
            .name("Ví A")
            .type(WalletType.BANK)
            .balance(new BigDecimal("5000000.00"))
            .isArchived(false)
            .build();
    Wallet wLarge =
        Wallet.builder()
            .id(largerId)
            .user(hostUser)
            .name("Ví B")
            .type(WalletType.CASH)
            .balance(new BigDecimal("5000000.00"))
            .isArchived(false)
            .build();

    // Receiving = wLarge, hostExpenseWallet = wSmall -> must lock wSmall BEFORE wLarge
    CreateSplitBillRequest dualReq =
        new CreateSplitBillRequest(
            largerId,
            "Nhậu cuối tuần",
            "Ăn uống",
            new BigDecimal("200000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            null,
            null,
            null,
            null,
            vcbProvider.getId(),
            null,
            "1029384756",
            "TIEN",
            null,
            false,
            true,
            smallerId,
            FOOD_CAT_ID,
            List.of(
                new CreateSplitParticipantRequest("Tiến", null, true, null, null),
                new CreateSplitParticipantRequest("Nam", null, false, null, null)),
            null);

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(smallerId, userId))
        .thenReturn(Optional.of(wSmall));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(largerId, userId))
        .thenReturn(Optional.of(wLarge));
    when(providerRepository.findById(vcbProvider.getId())).thenReturn(Optional.of(vcbProvider));
    when(splitBillRepository.save(any(SplitBill.class)))
        .thenAnswer(
            inv -> {
              SplitBill sb = inv.getArgument(0);
              sb.setId(UUID.randomUUID());
              return sb;
            });
    when(billParticipantRepository.saveAll(anyList()))
        .thenAnswer(
            inv -> {
              List<BillParticipant> list = inv.getArgument(0);
              for (BillParticipant p : list) {
                p.setId(UUID.randomUUID());
              }
              return list;
            });
    when(providerRepository.findFirstByBinCodeOrderByIdAsc("970436"))
        .thenReturn(Optional.of(vcbProvider));

    splitBillService.createSplitBill(userId, dualReq);

    InOrder lockOrder = inOrder(walletRepository);
    lockOrder.verify(walletRepository).findByIdAndUserIdForUpdateAnyArchiveState(smallerId, userId);
    lockOrder.verify(walletRepository).findByIdAndUserIdForUpdateAnyArchiveState(largerId, userId);

    // Archived wallet blocks revert to UNPAID and UNPAID -> PAID_TRANSFER even when amountOwed == 0
    Wallet archivedReceiving =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(hostUser)
            .provider(vcbProvider)
            .name("Ví đã lưu trữ")
            .type(WalletType.BANK)
            .balance(BigDecimal.ZERO)
            .isArchived(true)
            .build();
    UUID billId = UUID.randomUUID();
    UUID friendId = UUID.randomUUID();
    SplitBill archivedBill =
        SplitBill.builder()
            .id(billId)
            .receivingWallet(archivedReceiving)
            .title("Bill cũ")
            .totalAmount(BigDecimal.ZERO)
            .splitMethod(SplitMethod.CUSTOM)
            .eventDate(Instant.now())
            .vietqrBankBin("970436")
            .vietqrAccountNo("123")
            .vietqrAccountName("TIEN")
            .shareToken("tok")
            .status(SplitBillStatus.COMPLETED)
            .build();
    BillParticipant paidFriend =
        BillParticipant.builder()
            .id(friendId)
            .bill(archivedBill)
            .name("Nam")
            .isHost(false)
            .amountOwed(BigDecimal.ZERO)
            .paymentStatus(ParticipantPaymentStatus.PAID_TRANSFER)
            .build();

    when(splitBillRepository.findByIdAndUserIdForUpdate(billId, userId))
        .thenReturn(Optional.of(archivedBill));
    when(billParticipantRepository.findByIdAndBillIdForUpdate(friendId, billId))
        .thenReturn(Optional.of(paidFriend));

    assertThatThrownBy(
            () ->
                splitBillService.updateParticipantPaymentStatus(
                    userId, billId, friendId, ParticipantPaymentStatus.UNPAID))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    BillParticipant unpaidZeroFriend =
        BillParticipant.builder()
            .id(friendId)
            .bill(archivedBill)
            .name("Nam")
            .isHost(false)
            .amountOwed(BigDecimal.ZERO)
            .paymentStatus(ParticipantPaymentStatus.UNPAID)
            .build();
    when(billParticipantRepository.findByIdAndBillIdForUpdate(friendId, billId))
        .thenReturn(Optional.of(unpaidZeroFriend));

    assertThatThrownBy(
            () ->
                splitBillService.updateParticipantPaymentStatus(
                    userId, billId, friendId, ParticipantPaymentStatus.PAID_CASH))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);
  }
}
