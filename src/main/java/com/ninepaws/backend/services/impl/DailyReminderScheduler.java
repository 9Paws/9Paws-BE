package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.utils.PeriodUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class DailyReminderScheduler {

  private final UserRepository userRepository;
  private final NotificationRepository notificationRepository;
  private final Clock clock;

  @Autowired
  public DailyReminderScheduler(
      UserRepository userRepository, NotificationRepository notificationRepository) {
    this(userRepository, notificationRepository, Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public DailyReminderScheduler(
      UserRepository userRepository, NotificationRepository notificationRepository, Clock clock) {
    this.userRepository = userRepository;
    this.notificationRepository = notificationRepository;
    this.clock = clock;
  }

  @Scheduled(
      cron = "${app.scheduling.daily-reminder-cron:0 */15 * * * *}",
      zone = "Asia/Ho_Chi_Minh")
  public void sendDailyReminders() {
    ZonedDateTime nowVn = ZonedDateTime.now(clock.withZone(PeriodUtils.BUSINESS_ZONE));
    LocalDate todayVn = nowVn.toLocalDate();
    LocalTime currentTime = nowVn.toLocalTime();
    Instant dayStart = todayVn.atStartOfDay(PeriodUtils.BUSINESS_ZONE).toInstant();
    Instant dayEnd = todayVn.plusDays(1).atStartOfDay(PeriodUtils.BUSINESS_ZONE).toInstant();

    List<User> targets =
        userRepository.findUsersNeedingDailyReminder(currentTime, dayStart, dayEnd);
    for (User user : targets) {
      try {
        Notification reminder =
            Notification.builder()
                .user(user)
                .type(NotificationType.DAILY_REMINDER)
                .actionStatus(null)
                .isRead(false)
                .title("Miu Miu nhắc nhẹ hôm nay ✨")
                .content(
                    "Đừng quên ghi lại các khoản thu chi hôm nay cùng Miu Miu để sổ tay luôn ấm cúng và chính xác nhé!")
                .build();
        notificationRepository.save(reminder);
      } catch (Exception ex) {
        log.error("Failed to create daily reminder for user id={}", user.getId(), ex);
      }
    }
  }
}
