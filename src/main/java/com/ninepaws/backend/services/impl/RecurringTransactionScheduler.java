package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.utils.PeriodUtils;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class RecurringTransactionScheduler {

  private final RecurringTransactionRepository recurringTransactionRepository;
  private final RecurringDueProcessor recurringDueProcessor;
  private final Clock clock;

  @Autowired
  public RecurringTransactionScheduler(
      RecurringTransactionRepository recurringTransactionRepository,
      RecurringDueProcessor recurringDueProcessor) {
    this(
        recurringTransactionRepository,
        recurringDueProcessor,
        Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public RecurringTransactionScheduler(
      RecurringTransactionRepository recurringTransactionRepository,
      RecurringDueProcessor recurringDueProcessor,
      Clock clock) {
    this.recurringTransactionRepository = recurringTransactionRepository;
    this.recurringDueProcessor = recurringDueProcessor;
    this.clock = clock;
  }

  @Scheduled(cron = "${app.scheduling.recurring-cron:0 0 7 * * *}", zone = "Asia/Ho_Chi_Minh")
  public void processDueRecurringTransactions() {
    LocalDate today = PeriodUtils.today(clock);
    List<UUID> dueIds = recurringTransactionRepository.findDueActiveIds(today);
    for (UUID id : dueIds) {
      try {
        recurringDueProcessor.processDueTemplate(id, today);
      } catch (Exception ex) {
        log.error("Failed to process due recurring template id={}", id, ex);
      }
    }
  }
}
