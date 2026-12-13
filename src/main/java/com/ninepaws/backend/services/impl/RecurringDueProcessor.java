package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecurringDueProcessor {

  private static final int MAX_TITLE_LENGTH = 200;
  private static final DateTimeFormatter VN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
  private static final Locale VN_LOCALE = Locale.of("vi", "VN");

  private final RecurringTransactionRepository recurringTransactionRepository;
  private final NotificationRepository notificationRepository;
  private final RecurringScheduleCalculator recurringScheduleCalculator;

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void processDueTemplate(UUID recurringId, LocalDate today) {
    Optional<RecurringTransaction> optionalTemplate =
        recurringTransactionRepository.findByIdForUpdate(recurringId);
    if (optionalTemplate.isEmpty()) {
      return;
    }

    RecurringTransaction template = optionalTemplate.get();
    if (!template.isActive() || template.getNextOccurrenceDate().isAfter(today)) {
      return;
    }

    Wallet wallet = template.getWallet();
    if (wallet.isArchived()) {
      template.setActive(false);
      recurringTransactionRepository.save(template);
      return;
    }

    Notification notification =
        Notification.builder()
            .user(wallet.getUser())
            .recurringTransaction(template)
            .type(NotificationType.RECURRING_DUE)
            .actionStatus(NotificationActionStatus.PENDING)
            .createdTransaction(null)
            .isRead(false)
            .title(buildTitle(template.getTitle()))
            .content(buildContent(template, wallet))
            .build();
    notificationRepository.save(notification);

    LocalDate nextOccurrence =
        recurringScheduleCalculator.advanceStrictlyPast(
            template.getNextOccurrenceDate(),
            today,
            template.getFrequency(),
            template.getDayOfPeriod(),
            template.getStartDate());
    template.setNextOccurrenceDate(nextOccurrence);

    if (template.getEndDate() != null && nextOccurrence.isAfter(template.getEndDate())) {
      template.setActive(false);
    }
    recurringTransactionRepository.save(template);
  }

  private String buildTitle(String templateTitle) {
    String raw = "Đến hạn: " + templateTitle;
    if (raw.length() <= MAX_TITLE_LENGTH) {
      return raw;
    }
    return raw.substring(0, MAX_TITLE_LENGTH);
  }

  private String buildContent(RecurringTransaction template, Wallet wallet) {
    String typeLabel = template.getType() == TransactionType.EXPENSE ? "Chi tiêu" : "Thu nhập";
    String amountStr = formatVnd(template.getEstimatedAmount());
    String dueDateStr = template.getNextOccurrenceDate().format(VN_DATE_FORMAT);
    String categoryName = template.getCategory().getName();
    return String.format(
        "Giao dịch định kỳ (%s) dự kiến %s cho danh mục %s qua ví %s đến hạn ngày %s. Bạn có thể giữ nguyên hoặc chỉnh sửa số tiền thực tế trước khi xác nhận.",
        typeLabel, amountStr, categoryName, wallet.getName(), dueDateStr);
  }

  private String formatVnd(BigDecimal amount) {
    NumberFormat nf = NumberFormat.getNumberInstance(VN_LOCALE);
    nf.setMaximumFractionDigits(2);
    return nf.format(amount) + " đ";
  }
}
