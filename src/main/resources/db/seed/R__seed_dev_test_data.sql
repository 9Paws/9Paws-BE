-- ==============================================================================
-- Repeatable Dev Seed: R__seed_dev_test_data.sql
-- Description: Dữ liệu mẫu chỉ dành cho môi trường DEV (nạp qua application-dev.yml)
--              phục vụ kiểm thử API trên Scalar & scripts/smoke-test-api.sh.
--              Mật khẩu chung cho 2 tài khoản mẫu: Demo@123456
--              Tuyệt đối KHÔNG đưa file này vào db/migration (prod).
-- ==============================================================================

-- 1. TÀI KHOẢN MẪU (password: Demo@123456 — BCrypt cost 12, email_verified = TRUE)
INSERT INTO users (
    id, full_name, email, phone_number, password_hash, auth_provider,
    oauth_id, avatar_url, email_verified, biometric_enabled,
    daily_reminder_enabled, daily_reminder_time, currency, language,
    created_at, updated_at
) VALUES
(
    'f0000001-0000-0000-0000-000000000001',
    'Mai Nguyễn',
    'mai.demo@9paws.test',
    '0901234567',
    '$2a$12$q.ifr/9we6c5LFjUINgOX.TkUHbK5EuAzu4DyayO7zTCnLP.buhRC',
    'LOCAL',
    NULL,
    NULL,
    TRUE,
    FALSE,
    TRUE,
    '21:00:00',
    'VND',
    'vi',
    NOW() - INTERVAL '45 days',
    NOW()
),
(
    'f0000001-0000-0000-0000-000000000002',
    'Minh Trần',
    'minh.demo@9paws.test',
    '0907654321',
    '$2a$12$q.ifr/9we6c5LFjUINgOX.TkUHbK5EuAzu4DyayO7zTCnLP.buhRC',
    'LOCAL',
    NULL,
    NULL,
    TRUE,
    FALSE,
    TRUE,
    '21:00:00',
    'VND',
    'vi',
    NOW() - INTERVAL '15 days',
    NOW()
)
ON CONFLICT DO NOTHING;

-- 2. 4 LOẠI VÍ CHO USER A (BANK, E_WALLET, CASH, PIGGY_BANK)
INSERT INTO wallets (
    id, user_id, provider_id, name, type, balance, is_default,
    target_amount, target_date, icon_url, is_archived, created_at, updated_at
) VALUES
(
    'f0000002-0000-0000-0000-000000000001',
    'f0000001-0000-0000-0000-000000000001',
    'a0000001-0000-0000-0000-000000000001',
    'Vietcombank Chính',
    'BANK',
    15000000.00,
    TRUE,
    NULL,
    NULL,
    'Landmark',
    FALSE,
    NOW() - INTERVAL '40 days',
    NOW()
),
(
    'f0000002-0000-0000-0000-000000000002',
    'f0000001-0000-0000-0000-000000000001',
    'a0000001-0000-0000-0000-000000000064',
    'MoMo Chi tiêu vặt',
    'E_WALLET',
    2500000.00,
    FALSE,
    NULL,
    NULL,
    'Smartphone',
    FALSE,
    NOW() - INTERVAL '35 days',
    NOW()
),
(
    'f0000002-0000-0000-0000-000000000003',
    'f0000001-0000-0000-0000-000000000001',
    NULL,
    'Tiền mặt',
    'CASH',
    1200000.00,
    FALSE,
    NULL,
    NULL,
    'Banknote',
    FALSE,
    NOW() - INTERVAL '30 days',
    NOW()
),
(
    'f0000002-0000-0000-0000-000000000004',
    'f0000001-0000-0000-0000-000000000001',
    NULL,
    'Du lịch Đà Lạt cuối năm',
    'PIGGY_BANK',
    3500000.00,
    FALSE,
    10000000.00,
    (DATE_TRUNC('year', CURRENT_DATE) + INTERVAL '11 months 30 days')::DATE,
    'Plane',
    FALSE,
    NOW() - INTERVAL '25 days',
    NOW()
)
ON CONFLICT DO NOTHING;

-- 3. DANH MỤC TỰ TẠO CHO USER A
INSERT INTO categories (
    id, user_id, name, type, group_name, icon_url, color_code, is_popular, created_at
) VALUES
(
    'f0000003-0000-0000-0000-000000000001',
    'f0000001-0000-0000-0000-000000000001',
    'Thú cưng',
    'EXPENSE',
    'Chi phí linh hoạt',
    'Cat',
    '#F97316',
    FALSE,
    NOW() - INTERVAL '20 days'
)
ON CONFLICT DO NOTHING;

-- 4. GIAO DỊCH MẪU THÁNG HIỆN TẠI & THÁNG TRƯỚC (KHÔNG CÓ user_id THEO 3NF)
INSERT INTO transactions (
    id, wallet_id, category_id, type, amount, note, transaction_date, source, created_at, updated_at
) VALUES
(
    'f0000009-0000-0000-0000-000000000001',
    'f0000002-0000-0000-0000-000000000001',
    'b0000002-0000-0000-0000-000000000001',
    'INCOME',
    24500000.00,
    'Tiền lương tháng',
    DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '10 minutes',
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000002',
    'f0000002-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000001',
    'EXPENSE',
    450000.00,
    'Phở bò & Ăn sáng tuần',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '20 minutes',
        NOW() - INTERVAL '3 days'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000003',
    'f0000002-0000-0000-0000-000000000002',
    'b0000001-0000-0000-0000-000000000001',
    'EXPENSE',
    550000.00,
    'Cơm trưa văn phòng',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '30 minutes',
        NOW() - INTERVAL '2 days'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000004',
    'f0000002-0000-0000-0000-000000000003',
    'b0000001-0000-0000-0000-000000000001',
    'EXPENSE',
    300000.00,
    'Bún chả & Nước ép',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '40 minutes',
        NOW() - INTERVAL '1 day'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000005',
    'f0000002-0000-0000-0000-000000000002',
    'b0000001-0000-0000-0000-000000000014',
    'EXPENSE',
    120000.00,
    'Highlands Coffee',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '50 minutes',
        NOW() - INTERVAL '1 day'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000006',
    'f0000002-0000-0000-0000-000000000003',
    'b0000001-0000-0000-0000-000000000003',
    'EXPENSE',
    250000.00,
    'Đổ xăng & Grab',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '1 hour',
        NOW() - INTERVAL '6 hours'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000007',
    'f0000002-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000004',
    'EXPENSE',
    800000.00,
    'Sách Thiết kế & UX',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '70 minutes',
        NOW() - INTERVAL '4 hours'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000008',
    'f0000002-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000007',
    'EXPENSE',
    650000.00,
    'Tiền điện sinh hoạt',
    GREATEST(
        DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' + INTERVAL '80 minutes',
        NOW() - INTERVAL '2 hours'
    ),
    'MANUAL',
    NOW(),
    NOW()
),
(
    'f0000009-0000-0000-0000-000000000009',
    'f0000002-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000001',
    'EXPENSE',
    1800000.00,
    'Ăn uống tháng trước',
    DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' - INTERVAL '5 days',
    'MANUAL',
    NOW() - INTERVAL '5 days',
    NOW() - INTERVAL '5 days'
),
(
    'f0000009-0000-0000-0000-000000000010',
    'f0000002-0000-0000-0000-000000000002',
    'b0000001-0000-0000-0000-000000000002',
    'EXPENSE',
    950000.00,
    'Mua sắm đồ gia dụng tháng trước',
    DATE_TRUNC('month', NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh' - INTERVAL '10 days',
    'MANUAL',
    NOW() - INTERVAL '10 days',
    NOW() - INTERVAL '10 days'
)
ON CONFLICT DO NOTHING;

-- 5. NGÂN SÁCH THÁNG HIỆN TẠI (TỔNG NGÂN SÁCH + ẨM THỰC)
INSERT INTO budgets (
    id, user_id, category_id, month, year, amount_limit, alert_threshold, created_at, updated_at
) VALUES
(
    'f0000004-0000-0000-0000-000000000001',
    'f0000001-0000-0000-0000-000000000001',
    NULL,
    EXTRACT(MONTH FROM (NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh'))::INT,
    EXTRACT(YEAR FROM (NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh'))::INT,
    10000000.00,
    80,
    NOW(),
    NOW()
),
(
    'f0000004-0000-0000-0000-000000000002',
    'f0000001-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000001',
    EXTRACT(MONTH FROM (NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh'))::INT,
    EXTRACT(YEAR FROM (NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh'))::INT,
    2000000.00,
    80,
    NOW(),
    NOW()
)
ON CONFLICT DO NOTHING;

-- 6. GIAO DỊCH ĐỊNH KỲ & THÔNG BÁO ĐẾN HẠN (PENDING)
INSERT INTO recurring_transactions (
    id, wallet_id, category_id, title, type, estimated_amount,
    frequency, day_of_period, start_date, end_date, next_occurrence_date,
    is_active, created_at, updated_at
) VALUES
(
    'f0000005-0000-0000-0000-000000000001',
    'f0000002-0000-0000-0000-000000000001',
    'b0000001-0000-0000-0000-000000000007',
    'Tiền Internet FPT',
    'EXPENSE',
    250000.00,
    'MONTHLY',
    15,
    (CURRENT_DATE - INTERVAL '30 days')::DATE,
    NULL,
    CURRENT_DATE,
    TRUE,
    NOW(),
    NOW()
)
ON CONFLICT DO NOTHING;

INSERT INTO notifications (
    id, user_id, recurring_trans_id, budget_id, created_transaction_id,
    type, title, content, action_status, is_read, created_at
) VALUES
(
    'f0000006-0000-0000-0000-000000000001',
    'f0000001-0000-0000-0000-000000000001',
    'f0000005-0000-0000-0000-000000000001',
    NULL,
    NULL,
    'RECURRING_DUE',
    'Giao dịch định kỳ đến hạn: Tiền Internet FPT',
    'Khoản chi Tiền Internet FPT dự kiến 250.000 đ đã đến hạn hôm nay. Bấm xác nhận để ghi nhận vào sổ.',
    'PENDING',
    FALSE,
    NOW()
)
ON CONFLICT DO NOTHING;

-- 7. HÓA ĐƠN CHIA BILL ĐANG CHỜ THU (COLLECTING) + 3 THÀNH VIÊN
INSERT INTO split_bills (
    id, receiving_wallet_id, title, tag, total_amount, split_method,
    event_date, location_name, location_address, latitude, longitude,
    vietqr_bank_bin, vietqr_account_no, vietqr_account_name, vietqr_transfer_message,
    share_token, status, created_at, updated_at
) VALUES
(
    'f0000007-0000-0000-0000-000000000001',
    'f0000002-0000-0000-0000-000000000001',
    'Lẩu Haidilao cuối tuần',
    'Ăn uống',
    1500000.00,
    'EQUAL',
    NOW() - INTERVAL '2 days',
    'Haidilao Landmark 81',
    '720A Điện Biên Phủ, Bình Thạnh, TP.HCM',
    NULL,
    NULL,
    '970436',
    '1029384756',
    'NGUYEN THI MAI',
    'CHIA BILL LAU HAIDILAO',
    'demo-seed-haidilao-share-token-00000001',
    'COLLECTING',
    NOW() - INTERVAL '2 days',
    NOW()
)
ON CONFLICT DO NOTHING;

INSERT INTO bill_participants (
    id, bill_id, transaction_id, name, avatar_url, is_host,
    is_auto_balanced, amount_owed, custom_note, payment_status, paid_at
) VALUES
(
    'f0000008-0000-0000-0000-000000000001',
    'f0000007-0000-0000-0000-000000000001',
    NULL,
    'Mai (Chủ xị)',
    NULL,
    TRUE,
    TRUE,
    500000.00,
    NULL,
    'PAID_TRANSFER',
    NOW() - INTERVAL '2 days'
),
(
    'f0000008-0000-0000-0000-000000000002',
    'f0000007-0000-0000-0000-000000000001',
    NULL,
    'An',
    NULL,
    FALSE,
    FALSE,
    500000.00,
    NULL,
    'PAID_TRANSFER',
    NOW() - INTERVAL '1 day'
),
(
    'f0000008-0000-0000-0000-000000000003',
    'f0000007-0000-0000-0000-000000000001',
    NULL,
    'Bình',
    NULL,
    FALSE,
    FALSE,
    500000.00,
    NULL,
    'UNPAID',
    NULL
)
ON CONFLICT DO NOTHING;
