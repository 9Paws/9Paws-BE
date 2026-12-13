package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.notification.ConfirmRecurringNotificationRequest;
import com.ninepaws.backend.dtos.notification.NotificationResponse;
import com.ninepaws.backend.dtos.notification.UnreadCountResponse;
import com.ninepaws.backend.dtos.response.base.PageResponse;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.NotificationService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController extends AbstractBaseController {

  private final NotificationService notificationService;

  @GetMapping
  public ResponseEntity<SingleResponse<PageResponse<NotificationResponse>>> getNotifications(
      @RequestParam(required = false) NotificationType type,
      @RequestParam(required = false) Boolean unreadOnly,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return successPage(
        notificationService.getNotifications(currentUserId, type, unreadOnly, page, size),
        "Lấy danh sách thông báo thành công");
  }

  @GetMapping("/unread-count")
  public ResponseEntity<SingleResponse<UnreadCountResponse>> getUnreadCount() {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        notificationService.getUnreadCount(currentUserId),
        "Lấy số lượng thông báo chưa đọc thành công");
  }

  @PatchMapping("/{id}/read")
  public ResponseEntity<SingleResponse<NotificationResponse>> markAsRead(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        notificationService.markAsRead(currentUserId, id), "Đánh dấu thông báo đã đọc thành công");
  }

  @PatchMapping("/read-all")
  public ResponseEntity<SuccessResponse> markAllAsRead() {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    notificationService.markAllAsRead(currentUserId);
    return success("Đánh dấu tất cả thông báo đã đọc thành công");
  }

  @PostMapping("/{id}/confirm")
  public ResponseEntity<SingleResponse<NotificationResponse>> confirmRecurringNotification(
      @PathVariable UUID id,
      @Valid @RequestBody(required = false) ConfirmRecurringNotificationRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        notificationService.confirmRecurringNotification(currentUserId, id, request),
        "Xác nhận ghi nhận giao dịch định kỳ thành công");
  }

  @PostMapping("/{id}/skip")
  public ResponseEntity<SingleResponse<NotificationResponse>> skipRecurringNotification(
      @PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        notificationService.skipRecurringNotification(currentUserId, id),
        "Đã bỏ qua thông báo giao dịch định kỳ");
  }
}
