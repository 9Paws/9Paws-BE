#!/usr/bin/env bash
# ==============================================================================
# 9Paws Backend — Batch HTTP Smoke-Test Script (curl + python3)
# Kiểm thử end-to-end hạ tầng thật: PostgreSQL + Redis + MinIO S3 + Google Gemini
#
# Cách dùng:
#   ./scripts/smoke-test-api.sh
#   ./scripts/smoke-test-api.sh --keep-data
#   BASE_URL=http://localhost:8080 ./scripts/smoke-test-api.sh
# ==============================================================================
set -u -o pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
KEEP_DATA=false
for arg in "$@"; do
  case "$arg" in
    --keep-data) KEEP_DATA=true ;;
    -h|--help)
      echo "Usage: BASE_URL=http://localhost:8080 $0 [--keep-data]"
      exit 0
      ;;
    *)
      echo "Unknown argument: $arg" >&2
      exit 1
      ;;
  esac
done

DEMO_PASS="Demo@123456"
USER_A_EMAIL="mai.demo@9paws.test"
USER_B_EMAIL="minh.demo@9paws.test"

SEED_VCB_WALLET_ID="f0000002-0000-0000-0000-000000000001"
SEED_MOMO_WALLET_ID="f0000002-0000-0000-0000-000000000002"
SEED_TX_ID="f0000009-0000-0000-0000-000000000002"
SEED_RECURRING_NOTI_ID="f0000006-0000-0000-0000-000000000001"
SEED_SPLIT_BILL_ID="f0000007-0000-0000-0000-000000000001"
FOOD_CAT_ID="b0000001-0000-0000-0000-000000000001"
SHOPPING_CAT_ID="b0000001-0000-0000-0000-000000000002"
ENTERTAINMENT_CAT_ID="b0000001-0000-0000-0000-000000000006"
BILLS_CAT_ID="b0000001-0000-0000-0000-000000000007"

TMP_DIR="$(mktemp -d)"
RESP_FILE="$TMP_DIR/resp.body"
HTTP_CODE=""

PASS_COUNT=0
FAIL_COUNT=0
WARN_COUNT=0

if [[ -t 1 ]]; then
  GREEN='\033[0;32m'
  RED='\033[0;31m'
  YELLOW='\033[0;33m'
  CYAN='\033[0;36m'
  BOLD='\033[1m'
  RESET='\033[0m'
else
  GREEN='' RED='' YELLOW='' CYAN='' BOLD='' RESET=''
fi

# Temp resource tracking for cleanup
TEMP_WALLET_ID=""
TEMP_CAT_ID=""
TEMP_TX_IDS=()
TEMP_BUDGET_ID=""
TEMP_RECURRING_ID=""
TEMP_SPLIT_BILL_ID=""
CLEAR_AI_CHAT=false
RESTORE_USER_A=false
USER_A_ORIG_NAME=""
USER_A_ORIG_PHONE=""
TOKEN_A=""
TOKEN_B=""

cleanup() {
  if [[ "$KEEP_DATA" == false && -n "$TOKEN_A" ]]; then
    echo -e "\n${CYAN}== Cleanup dữ liệu tạm phát sinh trong quá trình test ==${RESET}"
    for tid in "${TEMP_TX_IDS[@]}"; do
      [[ -n "$tid" ]] && curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/transactions/$tid" -H "Authorization: Bearer $TOKEN_A" || true
    done
    if [[ -n "$TEMP_SPLIT_BILL_ID" ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/split-bills/$TEMP_SPLIT_BILL_ID" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ -n "$TEMP_BUDGET_ID" ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/budgets/$TEMP_BUDGET_ID" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ -n "$TEMP_RECURRING_ID" ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/recurring-transactions/$TEMP_RECURRING_ID" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ -n "$TEMP_WALLET_ID" ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/wallets/$TEMP_WALLET_ID" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ -n "$TEMP_CAT_ID" ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/categories/$TEMP_CAT_ID" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ "$CLEAR_AI_CHAT" == true ]]; then
      curl -sS -o /dev/null -X DELETE "$BASE_URL/api/v1/chat/messages" -H "Authorization: Bearer $TOKEN_A" || true
    fi
    if [[ "$RESTORE_USER_A" == true && -n "$USER_A_ORIG_NAME" ]]; then
      curl -sS -o /dev/null -X PUT "$BASE_URL/api/v1/users/me" \
        -H "Authorization: Bearer $TOKEN_A" \
        -H "Content-Type: application/json" \
        -d "{\"fullName\":\"$USER_A_ORIG_NAME\",\"phoneNumber\":\"${USER_A_ORIG_PHONE:-0901234567}\"}" || true
      curl -sS -o /dev/null -X PATCH "$BASE_URL/api/v1/users/me/settings" \
        -H "Authorization: Bearer $TOKEN_A" \
        -H "Content-Type: application/json" \
        -d '{"biometricEnabled":false,"dailyReminderEnabled":true,"dailyReminderTime":"21:00","currency":"VND","language":"vi"}' || true
    fi
  elif [[ "$KEEP_DATA" == true ]]; then
    echo -e "\n${YELLOW}--keep-data được bật: giữ nguyên toàn bộ dữ liệu test để bạn xem trên Scalar.${RESET}"
  fi
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

section() {
  echo -e "\n${BOLD}${CYAN}=== $1 ===${RESET}"
}

pass() {
  PASS_COUNT=$((PASS_COUNT + 1))
  echo -e "  ${GREEN}[PASS]${RESET} $1"
}

fail() {
  FAIL_COUNT=$((FAIL_COUNT + 1))
  echo -e "  ${RED}[FAIL]${RESET} $1"
  if [[ -s "$RESP_FILE" ]]; then
    echo -e "         ${RED}Response ($HTTP_CODE):${RESET} $(head -c 500 "$RESP_FILE")"
  fi
}

warn() {
  WARN_COUNT=$((WARN_COUNT + 1))
  echo -e "  ${YELLOW}[WARN]${RESET} $1"
}

# request METHOD PATH [TOKEN] [JSON_BODY]
request() {
  local method="$1"
  local path="$2"
  local token="${3:-}"
  local body="${4:-}"
  local curl_args=(-sS -o "$RESP_FILE" -w "%{http_code}" -X "$method" "$BASE_URL$path")
  if [[ -n "$token" ]]; then
    curl_args+=(-H "Authorization: Bearer $token")
  fi
  if [[ -n "$body" ]]; then
    curl_args+=(-H "Content-Type: application/json" -d "$body")
  fi
  HTTP_CODE="$(curl "${curl_args[@]}" || echo "000")"
}

json_get() {
  python3 - "$RESP_FILE" "$1" <<'PYEOF'
import json, sys
with open(sys.argv[1], 'r', encoding='utf-8') as f:
    data = json.load(f)
cur = data
for part in sys.argv[2].split('.'):
    if part == '':
        continue
    if isinstance(cur, list):
        cur = cur[int(part)]
    elif isinstance(cur, dict):
        cur = cur.get(part)
    else:
        cur = None
        break
if cur is None:
    print("")
elif isinstance(cur, bool):
    print("true" if cur else "false")
elif isinstance(cur, (dict, list)):
    print(json.dumps(cur, ensure_ascii=False))
else:
    print(cur)
PYEOF
}

assert_status() {
  local expected="$1"
  local label="$2"
  if [[ "$HTTP_CODE" == "$expected" ]]; then
    pass "$label (HTTP $HTTP_CODE)"
    return 0
  else
    fail "$label (expected HTTP $expected, got HTTP $HTTP_CODE)"
    return 1
  fi
}

assert_error_code() {
  local expected_status="$1"
  local expected_code="$2"
  local label="$3"
  local actual_code
  actual_code="$(json_get "errorCode" 2>/dev/null || echo "")"
  if [[ "$HTTP_CODE" == "$expected_status" && "$actual_code" == "$expected_code" ]]; then
    pass "$label (HTTP $HTTP_CODE, $actual_code)"
  else
    fail "$label (expected HTTP $expected_status/$expected_code, got HTTP $HTTP_CODE/$actual_code)"
  fi
}

assert_decimal_eq() {
  local actual="$1"
  local expected="$2"
  local label="$3"
  local ok
  ok="$(python3 - "$actual" "$expected" <<'PYEOF'
from decimal import Decimal
import sys
try:
    a = Decimal(str(sys.argv[1]))
    e = Decimal(str(sys.argv[2]))
    print("1" if a == e else "0")
except Exception:
    print("0")
PYEOF
)"
  if [[ "$ok" == "1" ]]; then
    pass "$label ($actual)"
  else
    fail "$label (expected $expected, got $actual)"
  fi
}

decimal_calc() {
  python3 - "$1" "$2" "$3" <<'PYEOF'
from decimal import Decimal
import sys
a = Decimal(str(sys.argv[1]))
op = sys.argv[2]
b = Decimal(str(sys.argv[3]))
res = (a + b) if op == "+" else (a - b)
print(f"{res:.2f}")
PYEOF
}

# ==============================================================================
# GROUP 0: Health, Docs & Unauthenticated Security Guard
# ==============================================================================
section "0. Health, Scalar Docs & Security Guards"

request GET "/actuator/health"
assert_status 200 "GET /actuator/health"

request GET "/docs"
assert_status 200 "GET /docs (Scalar UI)"

request GET "/api/v1/users/me"
assert_status 401 "GET /api/v1/users/me without JWT -> 401"

request GET "/api/v1/wallets"
assert_status 401 "GET /api/v1/wallets without JWT -> 401"

request GET "/api/v1/chat/messages"
assert_status 401 "GET /api/v1/chat/messages without JWT -> 401"

# ==============================================================================
# GROUP 1: Auth, Profile & LIVE MinIO S3 Avatar
# ==============================================================================
section "1. Auth, User Profile & LIVE MinIO S3 Avatar"

request POST "/api/v1/auth/login" "" "{\"email\":\"$USER_A_EMAIL\",\"password\":\"$DEMO_PASS\"}"
if ! assert_status 200 "Login User A ($USER_A_EMAIL)"; then
  echo -e "\n${RED}Không thể đăng nhập User A. Hãy đảm bảo app dev đã khởi động với db/seed (R__seed_dev_test_data.sql) và PostgreSQL/Redis đang chạy.${RESET}"
  exit 1
fi
TOKEN_A="$(json_get "data.accessToken")"

request POST "/api/v1/auth/login" "" "{\"email\":\"$USER_B_EMAIL\",\"password\":\"$DEMO_PASS\"}"
assert_status 200 "Login User B ($USER_B_EMAIL)"
TOKEN_B="$(json_get "data.accessToken")"

request GET "/api/v1/users/me" "$TOKEN_A"
assert_status 200 "GET /api/v1/users/me"
USER_A_ID="$(json_get "data.id")"
USER_A_ORIG_NAME="$(json_get "data.fullName")"
USER_A_ORIG_PHONE="$(json_get "data.phoneNumber")"

request PUT "/api/v1/users/me" "$TOKEN_A" '{"fullName":"Mai Nguyễn Smoke","phoneNumber":"0901234567"}'
assert_status 200 "PUT /api/v1/users/me"
RESTORE_USER_A=true

request PATCH "/api/v1/users/me/settings" "$TOKEN_A" '{"biometricEnabled":true,"dailyReminderTime":"20:30"}'
assert_status 200 "PATCH /api/v1/users/me/settings"

# Generate valid 1x1 transparent PNG via Python
PNG_FILE="$TMP_DIR/avatar.png"
SVG_FILE="$TMP_DIR/evil.png"
python3 - "$PNG_FILE" "$SVG_FILE" <<'PYEOF'
import base64, sys
png_b64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
with open(sys.argv[1], "wb") as f:
    f.write(base64.b64decode(png_b64))
with open(sys.argv[2], "wb") as f:
    f.write(b"<svg xmlns='http://www.w3.org/2000/svg' onload='alert(1)'></svg>")
PYEOF

HTTP_CODE="$(curl -sS -o "$RESP_FILE" -w "%{http_code}" -X POST "$BASE_URL/api/v1/users/me/avatar" \
  -H "Authorization: Bearer $TOKEN_A" \
  -F "file=@$PNG_FILE;type=image/png")"
assert_status 200 "POST /api/v1/users/me/avatar (Real PNG -> MinIO)"
AVATAR_URL="$(json_get "data.avatarUrl")"
if [[ "$AVATAR_URL" == *"/avatars/$USER_A_ID/"* && "$AVATAR_URL" == *.png ]]; then
  pass "Avatar URL format valid: $AVATAR_URL"
else
  fail "Unexpected avatarUrl: $AVATAR_URL"
fi

# Direct public-read check on MinIO URL
MINIO_META="$(curl -sS -o /dev/null -w "%{http_code} %{content_type}" "$AVATAR_URL" || echo "000 unknown")"
MINIO_CODE="${MINIO_META%% *}"
MINIO_CT="${MINIO_META#* }"
if [[ "$MINIO_CODE" == "200" && "$MINIO_CT" == image/png* ]]; then
  pass "LIVE MinIO public-read check ($MINIO_CODE, $MINIO_CT)"
else
  fail "LIVE MinIO public-read failed ($MINIO_META) — kiểm tra bucket policy public-read hoặc TLS/S3_ENDPOINT"
fi

# Spoofed SVG disguised as image/png
HTTP_CODE="$(curl -sS -o "$RESP_FILE" -w "%{http_code}" -X POST "$BASE_URL/api/v1/users/me/avatar" \
  -H "Authorization: Bearer $TOKEN_A" \
  -F "file=@$SVG_FILE;type=image/png")"
assert_error_code 400 "FILE_902" "POST /api/v1/users/me/avatar rejects spoofed SVG"

request DELETE "/api/v1/users/me/avatar" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/users/me/avatar"
if [[ -z "$(json_get "data.avatarUrl")" ]]; then
  pass "Avatar URL cleared in DB profile"
else
  fail "Avatar URL not cleared after DELETE"
fi

MINIO_DEL_CODE="$(curl -sS -o /dev/null -w "%{http_code}" "$AVATAR_URL" || echo "000")"
if [[ "$MINIO_DEL_CODE" == "404" || "$MINIO_DEL_CODE" == "403" ]]; then
  pass "LIVE MinIO object removed after DELETE (HTTP $MINIO_DEL_CODE)"
else
  warn "MinIO returned HTTP $MINIO_DEL_CODE on deleted avatar URL (expected 404)"
fi

# ==============================================================================
# GROUP 2: Providers, Wallets & Categories
# ==============================================================================
section "2. Providers, Wallets & Categories"

request GET "/api/v1/providers?type=BANK&vietqrOnly=true" "$TOKEN_A"
assert_status 200 "GET /api/v1/providers?type=BANK&vietqrOnly=true"

request GET "/api/v1/wallets" "$TOKEN_A"
assert_status 200 "GET /api/v1/wallets (seeded 4 wallet types)"
WALLET_COUNT="$(json_get "data.totalCount")"
if [[ "$WALLET_COUNT" -ge 4 ]]; then
  pass "Seeded wallets loaded ($WALLET_COUNT wallets)"
else
  fail "Expected >= 4 seeded wallets, got $WALLET_COUNT"
fi

request POST "/api/v1/wallets" "$TOKEN_A" '{"name":"Ví Test Tạm","type":"CASH","balance":500000.00,"isDefault":false}'
assert_status 201 "POST /api/v1/wallets (temp CASH wallet)"
TEMP_WALLET_ID="$(json_get "data.id")"

request PUT "/api/v1/wallets/$TEMP_WALLET_ID" "$TOKEN_A" '{"name":"Ví Test Đã Sửa"}'
assert_status 200 "PUT /api/v1/wallets/{id}"

request DELETE "/api/v1/wallets/$TEMP_WALLET_ID" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/wallets/{id} (archive)"
TEMP_WALLET_ID=""

request GET "/api/v1/categories?type=EXPENSE" "$TOKEN_A"
assert_status 200 "GET /api/v1/categories?type=EXPENSE"

request PUT "/api/v1/categories/$FOOD_CAT_ID" "$TOKEN_A" '{"name":"Hack","groupName":"X","iconUrl":"Cat","colorCode":"#000000"}'
assert_error_code 403 "CAT_302" "System category edit blocked (403 CAT_302)"

request POST "/api/v1/categories" "$TOKEN_A" '{"name":"Smoke Custom Cat","type":"EXPENSE","groupName":"Khác","iconUrl":"Star","colorCode":"#123456"}'
assert_status 201 "POST /api/v1/categories (create custom)"
TEMP_CAT_ID="$(json_get "data.id")"

request DELETE "/api/v1/categories/$TEMP_CAT_ID" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/categories/{id}"
TEMP_CAT_ID=""

# ==============================================================================
# GROUP 3: Core Ledger Atomic Sync
# ==============================================================================
section "3. Core Ledger Atomic Balance Sync"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
VCB_START_BAL="$(json_get "data.balance")"
request GET "/api/v1/wallets/$SEED_MOMO_WALLET_ID" "$TOKEN_A"
MOMO_START_BAL="$(json_get "data.balance")"

request POST "/api/v1/transactions" "$TOKEN_A" "{\"walletId\":\"$SEED_VCB_WALLET_ID\",\"categoryId\":\"$SHOPPING_CAT_ID\",\"type\":\"EXPENSE\",\"amount\":150000.00,\"note\":\"Smoke Test Ledger\"}"
assert_status 201 "POST /api/v1/transactions (EXPENSE 150,000 on VCB)"
LEDGER_TX_ID="$(json_get "data.id")"
TEMP_TX_IDS+=("$LEDGER_TX_ID")

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$VCB_START_BAL" "-" "150000")" "VCB balance debited -150,000"

NOW_ISO="$(python3 -c "from datetime import datetime, timezone; print(datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ'))")"
request PUT "/api/v1/transactions/$LEDGER_TX_ID" "$TOKEN_A" "{\"walletId\":\"$SEED_MOMO_WALLET_ID\",\"categoryId\":\"$SHOPPING_CAT_ID\",\"type\":\"EXPENSE\",\"amount\":200000.00,\"note\":\"Moved to MoMo\",\"transactionDate\":\"$NOW_ISO\"}"
assert_status 200 "PUT /api/v1/transactions/{id} (200,000 moved VCB -> MoMo)"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$VCB_START_BAL" "VCB balance restored on wallet switch"

request GET "/api/v1/wallets/$SEED_MOMO_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$MOMO_START_BAL" "-" "200000")" "MoMo balance debited -200,000"

request PATCH "/api/v1/transactions/$LEDGER_TX_ID/category" "$TOKEN_A" "{\"categoryId\":\"$ENTERTAINMENT_CAT_ID\"}"
assert_status 200 "PATCH /api/v1/transactions/{id}/category"

request GET "/api/v1/transactions?keyword=Moved" "$TOKEN_A"
assert_status 200 "GET /api/v1/transactions?keyword=Moved"

request DELETE "/api/v1/transactions/$LEDGER_TX_ID" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/transactions/{id}"
TEMP_TX_IDS=("${TEMP_TX_IDS[@]/$LEDGER_TX_ID}")

request GET "/api/v1/wallets/$SEED_MOMO_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$MOMO_START_BAL" "MoMo balance restored after delete"

# ==============================================================================
# GROUP 4: Dashboard, Budgets & Budget Alert
# ==============================================================================
section "4. Dashboard, Budgets & BUDGET_ALERT"

request GET "/api/v1/dashboard?periodType=MONTHLY" "$TOKEN_A"
assert_status 200 "GET /api/v1/dashboard?periodType=MONTHLY"

request GET "/api/v1/dashboard?periodType=YEARLY" "$TOKEN_A"
assert_status 200 "GET /api/v1/dashboard?periodType=YEARLY"

request GET "/api/v1/budgets" "$TOKEN_A"
assert_status 200 "GET /api/v1/budgets"

request GET "/api/v1/budgets/category-trend?categoryId=$FOOD_CAT_ID" "$TOKEN_A"
assert_status 200 "GET /api/v1/budgets/category-trend"

CUR_MONTH="$(python3 -c "from datetime import datetime, timedelta, timezone; print((datetime.now(timezone(timedelta(hours=7)))).month)")"
CUR_YEAR="$(python3 -c "from datetime import datetime, timedelta, timezone; print((datetime.now(timezone(timedelta(hours=7)))).year)")"

request POST "/api/v1/budgets" "$TOKEN_A" "{\"categoryId\":\"$ENTERTAINMENT_CAT_ID\",\"month\":$CUR_MONTH,\"year\":$CUR_YEAR,\"amountLimit\":200000.00,\"alertThreshold\":80}"
if [[ "$HTTP_CODE" == "201" ]]; then
  pass "POST /api/v1/budgets (temp Giải trí 200,000)"
  TEMP_BUDGET_ID="$(json_get "data.id")"
else
  warn "POST /api/v1/budgets Giải trí returned HTTP $HTTP_CODE (có thể đã tồn tại từ --keep-data trước)"
fi

if [[ -n "$TEMP_BUDGET_ID" ]]; then
  request PUT "/api/v1/budgets/$TEMP_BUDGET_ID" "$TOKEN_A" '{"amountLimit":220000.00,"alertThreshold":80}'
  assert_status 200 "PUT /api/v1/budgets/{id}"

  request POST "/api/v1/transactions" "$TOKEN_A" "{\"walletId\":\"$SEED_VCB_WALLET_ID\",\"categoryId\":\"$ENTERTAINMENT_CAT_ID\",\"type\":\"EXPENSE\",\"amount\":190000.00,\"note\":\"Smoke Budget Alert\"}"
  assert_status 201 "POST expense 190,000 -> trigger >= 80% Giải trí budget"
  BUDGET_TX_ID="$(json_get "data.id")"
  TEMP_TX_IDS+=("$BUDGET_TX_ID")

  request GET "/api/v1/notifications?type=BUDGET_ALERT" "$TOKEN_A"
  assert_status 200 "GET /api/v1/notifications?type=BUDGET_ALERT"
  ALERT_COUNT="$(json_get "data.totalElements")"
  if [[ "$ALERT_COUNT" -ge 1 ]]; then
    pass "BUDGET_ALERT notification created (total=$ALERT_COUNT)"
  else
    fail "Expected BUDGET_ALERT notification, got 0"
  fi
fi

# ==============================================================================
# GROUP 5: Recurring Transactions & Notifications
# ==============================================================================
section "5. Recurring Transactions & Notifications"

TODAY_ISO_DATE="$(python3 -c "from datetime import datetime, timedelta, timezone; print((datetime.now(timezone(timedelta(hours=7)))).strftime('%Y-%m-%d'))")"
request POST "/api/v1/recurring-transactions" "$TOKEN_A" "{\"walletId\":\"$SEED_VCB_WALLET_ID\",\"categoryId\":\"$BILLS_CAT_ID\",\"title\":\"Smoke Recurring\",\"type\":\"EXPENSE\",\"estimatedAmount\":100000.00,\"frequency\":\"MONTHLY\",\"dayOfPeriod\":15,\"startDate\":\"$TODAY_ISO_DATE\",\"isActive\":true}"
assert_status 201 "POST /api/v1/recurring-transactions"
TEMP_RECURRING_ID="$(json_get "data.id")"

request PATCH "/api/v1/recurring-transactions/$TEMP_RECURRING_ID/toggle" "$TOKEN_A" '{"isActive":false}'
assert_status 200 "PATCH /api/v1/recurring-transactions/{id}/toggle"

request DELETE "/api/v1/recurring-transactions/$TEMP_RECURRING_ID" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/recurring-transactions/{id}"
TEMP_RECURRING_ID=""

request GET "/api/v1/notifications?type=RECURRING_DUE" "$TOKEN_A"
assert_status 200 "GET /api/v1/notifications?type=RECURRING_DUE"
NOTI_STATUS="$(python3 - "$RESP_FILE" "$SEED_RECURRING_NOTI_ID" <<'PYEOF'
import json, sys
data = json.load(open(sys.argv[1]))
for item in data.get("data", {}).get("items", []):
    if item.get("id") == sys.argv[2]:
        print(item.get("actionStatus", ""))
        sys.exit(0)
print("")
PYEOF
)"

if [[ "$NOTI_STATUS" == "PENDING" ]]; then
  request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
  BEFORE_REC_BAL="$(json_get "data.balance")"
  request POST "/api/v1/notifications/$SEED_RECURRING_NOTI_ID/confirm" "$TOKEN_A" '{"actualAmount":260000.00,"note":"Internet FPT smoke"}'
  assert_status 200 "POST /api/v1/notifications/{id}/confirm (actualAmount=260,000)"
  REC_TX_ID="$(json_get "data.createdTransactionId")"
  [[ -n "$REC_TX_ID" ]] && TEMP_TX_IDS+=("$REC_TX_ID")
  request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
  assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$BEFORE_REC_BAL" "-" "260000")" "VCB balance debited -260,000 after recurring confirm"
fi

# Double confirm idempotency guard -> 409 NOTI_653
request POST "/api/v1/notifications/$SEED_RECURRING_NOTI_ID/confirm" "$TOKEN_A"
assert_error_code 409 "NOTI_653" "Re-confirming recurring notification blocked (409 NOTI_653)"

# ==============================================================================
# GROUP 6: Split Bill & Public VietQR
# ==============================================================================
section "6. Split Bill & Public VietQR"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
BEFORE_BILL_BAL="$(json_get "data.balance")"

request POST "/api/v1/split-bills" "$TOKEN_A" "{\"receivingWalletId\":\"$SEED_VCB_WALLET_ID\",\"title\":\"Smoke Coffee Split\",\"tag\":\"Cà phê\",\"totalAmount\":600000.00,\"splitMethod\":\"BY_ITEM\",\"eventDate\":\"$NOW_ISO\",\"locationName\":\"Highlands Smoke\",\"vietqrAccountNo\":\"1029384756\",\"vietqrAccountName\":\"NGUYEN THI MAI\",\"recordHostExpense\":true,\"hostExpenseCategoryId\":\"$ENTERTAINMENT_CAT_ID\",\"participants\":[{\"name\":\"Mai\",\"isHost\":true},{\"name\":\"Nam\",\"isHost\":false},{\"name\":\"Linh\",\"isHost\":false}],\"items\":[{\"name\":\"Combo cà phê\",\"quantity\":1,\"unitPrice\":600000.00,\"sharedParticipantIndexes\":[0,1,2]}]}"
assert_status 201 "POST /api/v1/split-bills (BY_ITEM + recordHostExpense)"
TEMP_SPLIT_BILL_ID="$(json_get "data.id")"
SHARE_TOKEN="$(json_get "data.shareToken")"
FRIEND_PARTICIPANT_ID="$(python3 - "$RESP_FILE" <<'PYEOF'
import json, sys
data = json.load(open(sys.argv[1])).get("data", {})
for p in data.get("participants", []):
    if not p.get("isHost"):
        print(p.get("id", ""))
        break
PYEOF
)"

# Find the host expense tx ID for cleanup later (note starting with "Chia bill: Smoke Coffee Split")
request GET "/api/v1/transactions?keyword=Smoke%20Coffee%20Split" "$TOKEN_A"
HOST_EXPENSE_TX_ID="$(python3 - "$RESP_FILE" <<'PYEOF'
import json, sys
data = json.load(open(sys.argv[1])).get("data", {})
for g in data.get("dailyGroups", []):
    for tx in g.get("transactions", []):
        if tx.get("type") == "EXPENSE":
            print(tx.get("id", ""))
            sys.exit(0)
print("")
PYEOF
)"
[[ -n "$HOST_EXPENSE_TX_ID" ]] && TEMP_TX_IDS+=("$HOST_EXPENSE_TX_ID")

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$BEFORE_BILL_BAL" "-" "600000")" "VCB debited -600,000 for host expense"

# Public endpoint WITHOUT Authorization header
request GET "/api/v1/public/split-bills/$SHARE_TOKEN"
assert_status 200 "GET /api/v1/public/split-bills/{shareToken} (Public, no JWT)"
PUBLIC_OK="$(python3 - "$RESP_FILE" <<'PYEOF'
import json, re, sys
d = json.load(open(sys.argv[1])).get("data", {})
has_secret = any(k in d for k in ("receivingWalletId", "receivingWallet", "userId"))
qr = next((p.get("vietqrPayload", "") for p in d.get("participants", []) if not p.get("isHost")), "")
qr_ok = bool(re.match(r"^000201010212.*6304[0-9A-F]{4}$", qr))
print("1" if (not has_secret and qr_ok) else f"0 secret={has_secret} qr={qr}")
PYEOF
)"
if [[ "$PUBLIC_OK" == "1" ]]; then
  pass "Public VietQR payload valid & sensitive owner fields omitted"
else
  fail "Public split bill check failed ($PUBLIC_OK)"
fi

request PATCH "/api/v1/split-bills/$TEMP_SPLIT_BILL_ID/participants/$FRIEND_PARTICIPANT_ID/status" "$TOKEN_A" '{"paymentStatus":"PAID_TRANSFER"}'
assert_status 200 "PATCH participant -> PAID_TRANSFER (+200,000 INCOME)"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$BEFORE_BILL_BAL" "-" "400000")" "VCB credited +200,000 from participant VietQR settlement"

request DELETE "/api/v1/split-bills/$TEMP_SPLIT_BILL_ID" "$TOKEN_A"
assert_status 409 "DELETE split bill with settled participant blocked (409)"

request PATCH "/api/v1/split-bills/$TEMP_SPLIT_BILL_ID/participants/$FRIEND_PARTICIPANT_ID/status" "$TOKEN_A" '{"paymentStatus":"UNPAID"}'
assert_status 200 "Revert participant -> UNPAID (atomic delete settlement tx)"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
assert_decimal_eq "$(json_get "data.balance")" "$(decimal_calc "$BEFORE_BILL_BAL" "-" "600000")" "VCB debited -200,000 on UNPAID revert"

request DELETE "/api/v1/split-bills/$TEMP_SPLIT_BILL_ID" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/split-bills/{id} after reverting to UNPAID"
TEMP_SPLIT_BILL_ID=""

# ==============================================================================
# GROUP 7: LIVE Trợ lý AI Miu Miu (Google Gemini)
# ==============================================================================
section "7. LIVE Miu Miu AI Assistant (Google Gemini)"

request GET "/api/v1/chat/suggestions" "$TOKEN_A"
assert_status 200 "GET /api/v1/chat/suggestions"

# Xóa sạch history AI trước khi test slot-filling để tránh sót context cũ
request DELETE "/api/v1/chat/messages" "$TOKEN_A"
assert_status 200 "DELETE /api/v1/chat/messages (reset context)"
CLEAR_AI_CHAT=true

# 7A. ADVISOR_RAG live call with tools
request POST "/api/v1/chat/messages" "$TOKEN_A" '{"chatMode":"ADVISOR_RAG","content":"Tháng này mình đã tiêu nhóm Ẩm thực bao nhiêu rồi Miu Miu? Ngân sách Ẩm thực còn bao nhiêu và mình có hóa đơn chia tiền nào đang chờ thu không?"}'
if assert_status 201 "POST /api/v1/chat/messages (ADVISOR_RAG live Gemini)"; then
  BOT_ADV_CONTENT="$(json_get "data.botMessage.content")"
  BOT_ADV_ADVICE="$(json_get "data.botMessage.metadata.advice")"
  echo -e "         ${CYAN}Miu Miu Reply:${RESET} ${BOT_ADV_CONTENT//$'\n'/ }"
  [[ -n "$BOT_ADV_ADVICE" ]] && echo -e "         ${CYAN}Miu Miu Advice:${RESET} ${BOT_ADV_ADVICE//$'\n'/ }"
fi

# 7B. ADD_TRANSACTION — thiếu thông tin (hỏi lại slot-filling)
request POST "/api/v1/chat/messages" "$TOKEN_A" '{"chatMode":"ADD_TRANSACTION","content":"Chi 50k"}'
if assert_status 201 "POST /api/v1/chat/messages (ADD_TRANSACTION missing info)"; then
  CLARIFY_META="$(json_get "data.botMessage.metadata")"
  CLARIFY_TEXT="$(json_get "data.botMessage.content")"
  echo -e "         ${CYAN}Miu Miu Clarification:${RESET} ${CLARIFY_TEXT//$'\n'/ }"
  if [[ -z "$CLARIFY_META" ]]; then
    pass "Slot-filling held draft (metadata == null) for ambiguous input 'Chi 50k'"
  else
    warn "Gemini created metadata directly for 'Chi 50k': $CLARIFY_META"
  fi
fi

# 7C. ADD_TRANSACTION — đủ thông tin -> Draft PENDING -> PATCH -> Confirm AI_CHAT
request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
BEFORE_AI_BAL="$(json_get "data.balance")"

request POST "/api/v1/chat/messages" "$TOKEN_A" '{"chatMode":"ADD_TRANSACTION","content":"Trưa nay ăn bún bò Huế 55k thanh toán bằng ví Vietcombank Chính nha Miu Miu"}'
if assert_status 201 "POST /api/v1/chat/messages (ADD_TRANSACTION full extraction)"; then
  BOT_DRAFT_ID="$(json_get "data.botMessage.id")"
  DRAFT_STATUS="$(json_get "data.botMessage.metadata.draftStatus")"
  CONFIRMED_TX="$(json_get "data.botMessage.confirmedTransactionId")"
  echo -e "         ${CYAN}Extracted Draft Metadata:${RESET} $(json_get "data.botMessage.metadata")"
  if [[ "$DRAFT_STATUS" == "PENDING" && -z "$CONFIRMED_TX" ]]; then
    pass "Draft Card created with draftStatus=PENDING & confirmedTransactionId=null"
  else
    fail "Expected PENDING draft without confirmedTransactionId, got status=$DRAFT_STATUS tx=$CONFIRMED_TX"
  fi

  request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_A"
  assert_decimal_eq "$(json_get "data.balance")" "$BEFORE_AI_BAL" "Wallet balance untouched before confirmation"

  if [[ -n "$BOT_DRAFT_ID" && "$DRAFT_STATUS" == "PENDING" ]]; then
    request PATCH "/api/v1/chat/messages/$BOT_DRAFT_ID/draft" "$TOKEN_A" '{"amount":60000.00,"note":"Bún bò Huế đặc biệt"}'
    assert_status 200 "PATCH /api/v1/chat/messages/{id}/draft (60,000)"
    assert_decimal_eq "$(json_get "data.metadata.amount")" "60000.00" "Updated draft amount matches 60000.00"

    request POST "/api/v1/chat/messages/$BOT_DRAFT_ID/confirm-transaction" "$TOKEN_A"
    if assert_status 200 "POST /api/v1/chat/messages/{id}/confirm-transaction"; then
      AI_TX_ID="$(json_get "data.transaction.id")"
      [[ -n "$AI_TX_ID" ]] && TEMP_TX_IDS+=("$AI_TX_ID")
      WALLET_BAL_AFTER="$(json_get "data.walletBalanceAfter")"
      TX_SOURCE="$(json_get "data.transaction.source")"
      EXPECTED_AI_BAL="$(decimal_calc "$BEFORE_AI_BAL" "-" "60000")"
      assert_decimal_eq "$WALLET_BAL_AFTER" "$EXPECTED_AI_BAL" "AI confirm synced walletBalanceAfter"
      if [[ "$TX_SOURCE" == "AI_CHAT" ]]; then
        pass "Confirmed transaction source=AI_CHAT"
      else
        fail "Expected source=AI_CHAT, got $TX_SOURCE"
      fi

      request POST "/api/v1/chat/messages/$BOT_DRAFT_ID/confirm-transaction" "$TOKEN_A"
      assert_error_code 409 "CHAT_803" "Double confirm AI draft blocked (409 CHAT_803)"

      request DELETE "/api/v1/chat/messages" "$TOKEN_A"
      assert_status 200 "DELETE /api/v1/chat/messages"

      request GET "/api/v1/transactions/$AI_TX_ID" "$TOKEN_A"
      assert_status 200 "Confirmed AI_CHAT transaction preserved after clearing chat history"
    fi
  fi
fi

# ==============================================================================
# GROUP 8: Cross-User Isolation & Token Blacklist Lifecycle
# ==============================================================================
section "8. Cross-User Isolation & Refresh/Logout Token Blacklist"

request GET "/api/v1/wallets/$SEED_VCB_WALLET_ID" "$TOKEN_B"
assert_status 404 "User B GET User A wallet -> 404"

request GET "/api/v1/transactions/$SEED_TX_ID" "$TOKEN_B"
assert_status 404 "User B GET User A transaction -> 404"

request GET "/api/v1/split-bills/$SEED_SPLIT_BILL_ID" "$TOKEN_B"
assert_status 404 "User B GET User A split bill -> 404"

# Fresh login User B to test refresh + logout blacklist without invalidating TOKEN_A
request POST "/api/v1/auth/login" "" "{\"email\":\"$USER_B_EMAIL\",\"password\":\"$DEMO_PASS\"}"
assert_status 200 "User B fresh login for token lifecycle"
B_ACCESS="$(json_get "data.accessToken")"
B_REFRESH="$(json_get "data.refreshToken")"

request POST "/api/v1/auth/refresh-token" "" "{\"refreshToken\":\"$B_REFRESH\"}"
assert_status 200 "POST /api/v1/auth/refresh-token"
B_ACCESS_2="$(json_get "data.accessToken")"
B_REFRESH_2="$(json_get "data.refreshToken")"

request POST "/api/v1/auth/logout" "$B_ACCESS_2" "{\"refreshToken\":\"$B_REFRESH_2\"}"
assert_status 200 "POST /api/v1/auth/logout"

request GET "/api/v1/users/me" "$B_ACCESS_2"
assert_status 401 "Logged-out accessToken rejected (401 Redis blacklist)"

# ==============================================================================
# SUMMARY
# ==============================================================================
echo -e "\n${BOLD}============================================================${RESET}"
echo -e "${BOLD}9PAWS SMOKE TEST SUMMARY ($BASE_URL)${RESET}"
echo -e "  ${GREEN}PASSED:${RESET}   $PASS_COUNT"
echo -e "  ${YELLOW}WARNINGS:${RESET} $WARN_COUNT"
echo -e "  ${RED}FAILED:${RESET}   $FAIL_COUNT"
echo -e "${BOLD}============================================================${RESET}"

if [[ "$FAIL_COUNT" -gt 0 ]]; then
  exit 1
fi
exit 0
