-- ==============================================================================
-- Migration: V4__add_split_bill_refs_to_notifications.sql
-- Description: Thêm khóa ngoại split_bill_id và participant_id (nullable) vào bảng
--              notifications để hỗ trợ thông báo SPLIT_BILL_TRANSFER_PENDING khi
--              bạn bè báo đã chuyển khoản qua link chia bill công khai.
-- ==============================================================================

ALTER TABLE notifications
    ADD COLUMN split_bill_id UUID REFERENCES split_bills(id) ON DELETE SET NULL,
    ADD COLUMN participant_id UUID REFERENCES bill_participants(id) ON DELETE SET NULL;

CREATE INDEX idx_notifications_split_bill_participant
    ON notifications (split_bill_id, participant_id)
    WHERE split_bill_id IS NOT NULL;
