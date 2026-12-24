# Tài liệu cơ sở dữ liệu – Family

Cập nhật: 24/11/2026 · nguồn: `finance1.sql` (schema `finance1`)

## Tổng quan

Cơ sở dữ liệu là PostgreSQL 14, schema `finance1` (database `finance`), gồm 41 bảng, 40 function nghiệp vụ, 13 stored procedure, 11 trigger function và 2 view. Nguồn đối chiếu: file dump `finance1.sql` (Navicat, 24/11/2026) — đúng schema mà backend Spring Boot đang trỏ tới trong `application.yml`.

Ý tưởng cốt lõi: **sổ cái chỉ ghi thêm (append-only)**. Mọi thay đổi tiền đều được ghi thành bút toán mới trong `ledger_entries` / `ledger_lines`; không bao giờ sửa hay xóa bút toán cũ. Các cột như `accounts.balance` hay `liabilities.remaining_amount` chỉ là *cache*, được tính lại từ sổ cái và bị trigger chặn sửa tay.

Các bảng chia thành 9 nhóm nghiệp vụ:

| Nhóm | Bảng | Vai trò |
| --- | --- | --- |
| Người dùng & gia đình | `users`, `families`, `family_invitations`, `family_activities`, `user_sessions`, `password_reset_tokens`, `auth_throttle` | Đăng nhập, phiên, mời thành viên, nhật ký gia đình |
| Tài khoản & quỹ | `accounts`, `savings_details`, `funds`, `fund_movements` | Nơi giữ tiền và cách chia tiền trong một tài khoản thành các quỹ |
| Giao dịch & sổ cái | `transactions`, `ledger_entries`, `ledger_lines` | Thu / chi / chuyển khoản và bút toán kép phía sau |
| Tạm ứng | `advance_allocations` | Lần hoàn trả tạm ứng trả cho những khoản ứng nào |
| Nợ & khoản vay | `liabilities`, `liability_movements`, `liability_baseline`, `loan_terms`, `loan_term_changes`, `loan_payments`, `auto_configs` | Dư nợ, gốc / lãi từng kỳ, đơn mua trả sau |
| Chốt sổ tháng | `accounting_periods`, `monthly_closing`, `monthly_closing_balances` | Khóa tháng, lưu kết quả và số dư cuối tháng |
| Khoản định kỳ | `recurring_items`, `recurring_amount_patterns`, `recurring_decisions` | Gợi ý thu / chi lặp lại hằng tháng |
| Gmail & đơn hàng | `gmail_account`, `gmail_oauth_states`, `gmail_sync_settings`, `gmail_sync_runs`, `gmail_sync_run_items`, `gmail_messages`, `orders`, `order_items` | Đọc email xác nhận đơn hàng, tạo đơn tự động |
| Dashboard | `dashboard_configs`, `dashboard_config_revisions` | Cấu hình biểu đồ dùng chung và lịch sử phiên bản |

Quy ước chung: tiền lưu bằng `int8` (đồng, không có phần thập phân); tháng hạch toán là chuỗi `YYYY-MM`; hầu hết bảng có `family_id` để tách dữ liệu từng gia đình; khóa chính phần lớn là `uuid`.

## Sơ đồ quan hệ

![Sơ đồ quan hệ: 41 bảng, 9 nhóm, khóa ngoại chính](erd-nhom-bang.png)

Nhóm *Giao dịch và sổ cái* là trung tâm: `ledger_lines` trỏ lên `accounts`, `transactions` / `ledger_entries` trỏ xuống `liabilities`. Các mũi tên ngang: `monthly_closing_balances` → `accounts`; `transactions` → `recurring_items` (ngược lại `recurring_decisions` → `transactions`); `advance_allocations` → `transactions` và `ledger_entries`; `orders` → `liabilities` (đơn mua trả sau). Trong từng nhóm, bảng con trỏ về bảng chính (ví dụ `funds` → `accounts`, `loan_terms` → `liabilities`).

## Giải thích từng bảng

Mỗi nhóm một bảng tra cứu. Cột "Điểm cần biết" chỉ nêu cột và ràng buộc quan trọng; cột kỹ thuật như `created_at`, `updated_at`, `created_by` có ở hầu hết bảng nên không nhắc lại.

### 1. Người dùng & gia đình

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `users` | Tài khoản đăng nhập. Mỗi người thuộc tối đa 1 gia đình. | `username` duy nhất (không phân biệt hoa thường); `email` duy nhất nếu có; `password` là hash. `family_id` và `role` (ADMIN / MEMBER) phải cùng có hoặc cùng NULL (chưa vào gia đình). `registration_request_id` chống đăng ký trùng khi bấm gửi lại. |
| `families` | Một gia đình — đơn vị sở hữu toàn bộ dữ liệu tài chính. | `name` dài 2–60 ký tự; `create_request_id` duy nhất để chống tạo trùng. |
| `family_invitations` | Mã mời 8 ký tự để người khác vào gia đình. | `code` duy nhất, chỉ dùng ký tự dễ đọc (bỏ I, L, O, 0, 1); `role` cấp khi vào; `status` PENDING → USED / REVOKED / EXPIRED; USED thì bắt buộc có `used_by`, `used_at`. |
| `family_activities` | Nhật ký hoạt động của gia đình. | `type`: FAMILY\_CREATED, FAMILY\_RENAMED, INVITATION\_CREATED / REVOKED / EXPIRED, MEMBER\_JOINED, ROLE\_CHANGED, MEMBER\_REMOVED, MEMBER\_LEFT. `actor_user_id` người làm, `target_user_id` người bị tác động, `details` jsonb. Xóa gia đình thì xóa theo. |
| `user_sessions` | Phiên đăng nhập lưu phía server, mỗi lần login một dòng. | `remember_me`, `expires_at`, `last_seen_at`; thu hồi bằng `revoked_at` + `revoke_reason` (LOGOUT, LOGOUT\_OTHERS, PASSWORD\_CHANGED, PASSWORD\_RESET). |
| `password_reset_tokens` | Yêu cầu quên mật khẩu. | Chỉ lưu `token_hash` (64 ký tự hex), không lưu token gốc; `status` PENDING / USED / SUPERSEDED; `mail_status` QUEUED / SENT / FAILED theo dõi việc gửi mail. |
| `auth_throttle` | Bộ đếm chống dò mật khẩu. | `key` dạng `login:user:<id>` (hoặc hash của tên đăng nhập không tồn tại); `attempts` trong cửa sổ `window_started_at`; `locked_until` khi vượt ngưỡng. |

### 2. Tài khoản & quỹ

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `accounts` | Nơi giữ tiền: tiền mặt, ngân hàng, sổ tiết kiệm, quỹ, tạm ứng, lương. | `type` ∈ CASH, BANK, SAVINGS, FUND, ADVANCE, SALARY. `balance` là cache = tổng `ledger_lines` của tài khoản, trigger chặn sửa tay. Tên duy nhất trong gia đình khi chưa đóng (`closed_at` NULL). Đã có giao dịch thì không đổi được `type`. Chỉ loại ADVANCE được phép âm. |
| `savings_details` | Thông tin sổ tiết kiệm, 1–1 với tài khoản loại SAVINGS. | `deposit_no`, `bank`, `deposit_date`, `term_months` (1–120), `annual_rate` (0–100 %). Trigger kiểm tra tài khoản phải là SAVINGS. |
| `funds` | Quỹ con chia tiền *bên trong* một tài khoản (ví dụ quỹ trả nợ, quỹ biếu bố mẹ). | `account_id` tài khoản chứa quỹ; `type` GENERAL / YEARLY / DEBT / PARENTS; `locked` = cấm chi từ quỹ; `target_amount` mục tiêu; `liability_id` nếu là quỹ trả nợ. Tên duy nhất trong cùng tài khoản. |
| `fund_movements` | Chuyển tiền giữa các quỹ của cùng một tài khoản; số dư tài khoản không đổi. | `from_fund_id` / `to_fund_id` (NULL = phần "chưa phân bổ" của tài khoản); `batch_id` gom các dòng của một lần phân bổ; `reverses_movement_id` khi hủy lô; `idempotency_key`. Chỉ ghi thêm. |

### 3. Giao dịch & sổ cái

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `transactions` | Giao dịch người dùng nhìn thấy: thu (INCOME), chi (EXPENSE), chuyển (TRANSFER). | `account_from` / `account_to`; `closing_month` tháng hạch toán; `owner_type` HUSBAND / WIFE / FAMILY; `source` MANUAL / RECURRING / MIGRATION / ADJUSTMENT; tùy chọn `fund_id`, `liability_id`, `recurring_item_id`. `status` ACTIVE / VOIDED — xóa là hủy mềm. `version` tăng mỗi lần sửa. `adjusts_transaction_id` trỏ giao dịch gốc khi đây là bản điều chỉnh. Mỗi khoản định kỳ chỉ có 1 giao dịch ACTIVE mỗi tháng. |
| `ledger_entries` | Bút toán — nhật ký bất biến phía sau `transactions`. Mỗi lần tạo / sửa / xóa giao dịch sinh thêm bút toán, không sửa bút toán cũ. | `kind`: ORIGINAL (tạo mới), REVERSAL (đảo bút toán cũ, trỏ `reverses_entry_id`), REPLACEMENT (bản mới sau khi sửa), ADJUSTMENT (điều chỉnh tháng đã khóa), OPENING (số dư ban đầu, không có giao dịch). `transaction_version` ghi phiên bản giao dịch. `idempotency_key` duy nhất theo gia đình. Trigger chặn UPDATE / DELETE. |
| `ledger_lines` | Dòng ghi sổ theo từng tài khoản của một bút toán: số dương là tiền vào, số âm là tiền ra. | INCOME → 1 dòng dương; EXPENSE → 1 dòng âm; TRANSFER → 2 dòng (−nguồn, +đích); REVERSAL → đảo dấu các dòng cũ. Số dư tài khoản = `SUM(amount)`. `amount` ≠ 0. |

### 4. Tạm ứng

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `advance_allocations` | Một lần hoàn trả tạm ứng (giao dịch chuyển tiền *vào* tài khoản ADVANCE) trả cho những khoản ứng nào, mỗi khoản bao nhiêu. Khoản ứng là tiền đi *ra* từ tài khoản ADVANCE. | `repay_transaction_id` giao dịch hoàn trả. Mỗi dòng trỏ đúng một trong hai: `item_transaction_id` (khoản ứng là giao dịch) hoặc `item_entry_id` (khoản ứng là số dư ban đầu). `amount` > 0, `line_no` thứ tự dòng. Chỉ ghi thêm. |

### 5. Nợ & khoản vay

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `liabilities` | Khoản nợ: ngân hàng, bố mẹ, người quen, ví mua trả sau. | `creditor_type` BANK / PARENTS / PERSON. `principal_amount`, `remaining_amount`, `status` (ACTIVE / PAID\_OFF) là cache tính từ `liability_movements` và sổ cái, trigger chặn sửa tay. `ledger_ready` = đã chuyển sang mô hình sổ cái. |
| `liability_movements` | Biến động *số gốc* của khoản nợ — phần nợ tăng / giảm không do trả tiền. | `kind`: INITIAL\_PRINCIPAL (gốc ban đầu), ORDER\_ATTACH (+ gắn đơn mua trả sau), ORDER\_DETACH (− gỡ đơn, phải trỏ `reverses_movement_id`), MIGRATION\_ADJUST, MANUAL\_ADJUST (bắt buộc ghi lý do). `effective_month`; `order_id`. Chỉ ghi thêm. |
| `liability_baseline` | Ảnh chụp số gốc / số còn lại trước khi chuyển sang sổ cái. | Chỉ script `003_liability_migration.sql` dùng; backend không đọc. |
| `loan_terms` | Hợp đồng vay ngân hàng, 1–1 với một khoản nợ. | `contract_no` duy nhất theo gia đình; `loan_amount`, `loan_date`, `maturity_date`, `payment_day` (1–31); `tracking_start_balance` / `tracking_start_due_date` = dư nợ và kỳ bắt đầu theo dõi trong app; chỉ VND. Trigger cấm sửa số tiền / ngày và cấm xóa. |
| `loan_term_changes` | Lịch sử lãi suất và gốc trả mỗi kỳ. | `kind` RATE (%/năm) hoặc INSTALLMENT\_PRINCIPAL (gốc mỗi kỳ); `effective_date`; `source` INITIAL (tạo cùng hợp đồng) / USER (bắt buộc lý do) / PREPAYMENT. Chỉ ghi thêm. |
| `loan_payments` | Gắn một giao dịch với khoản vay, cho biết đó là gốc, lãi hay trả trước. | Khóa chính = `transaction_id`. `payment_group` gom gốc + lãi của cùng một lần trả. `component` PRINCIPAL / INTEREST (phải có `installment_no`) hoặc PREPAYMENT (phải có `prepay_mode` SHORTEN\_TERM / REDUCE\_INSTALLMENT). Chỉ ghi thêm. |
| `auto_configs` | Đơn hàng đọc từ Gmail tự gắn vào khoản nợ nào. | Duy nhất (`family_id`, `type`); `liability_id`; `enabled`. |

### 6. Chốt sổ tháng

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `accounting_periods` | Trạng thái từng tháng hạch toán: OPEN hay CLOSED. | Khóa chính (`family_id`, `month`). Dòng tự sinh khi lần đầu ghi vào tháng. Mọi tháng ≤ tháng chốt muộn nhất đều coi là khóa. |
| `monthly_closing` | Kết quả chốt một tháng. | `carry_in` (chuyển từ tháng trước), `total_income`, `total_expense`, `total_allocation`, `total_withdrawal`, `adjustment_net`, `result`; `carry_over_to_next` = `result` mang sang tháng sau. `status` ACTIVE / SUPERSEDED: mở lại tháng thì bản cũ chuyển SUPERSEDED, không xóa. Mỗi tháng tối đa một bản ACTIVE. |
| `monthly_closing_balances` | Số dư từng tài khoản tại lần chốt. | Khóa chính (`closing_id`, `account_id`); đầu kỳ, tổng tăng, tổng giảm, cuối kỳ. Chỉ ghi thêm. |

### 7. Khoản định kỳ

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `recurring_items` | Mẫu thu / chi / chuyển lặp lại (lương, tiền nhà, điện…). | `type`, `owner_type`, tài khoản, `fund_id`, `liability_id`. `pattern_type` FIXED (dùng `fixed_amount`) hoặc CYCLIC (`cycle_length` 2–12, số tiền lấy từ bảng dưới). `suggestion_day` ngày gợi ý; `start_month`, `first_suggestion_month`; `archived_at`. |
| `recurring_amount_patterns` | Số tiền theo từng vị trí trong chu kỳ của khoản CYCLIC. | Duy nhất (`recurring_item_id`, `cycle_index`); `amount` > 0. |
| `recurring_decisions` | Quyết định của người dùng với gợi ý của một tháng. | Khóa chính (`recurring_item_id`, `month`). `status` ACCEPTED (đã tạo giao dịch, bắt buộc có `transaction_id`) hoặc SKIPPED. |

### 8. Gmail & đơn hàng

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `gmail_account` | Hộp thư Gmail đã liên kết với gia đình và trạng thái đồng bộ. | `email` duy nhất; `access_token` / `refresh_token`; `status` INITIAL\_SYNC / ACTIVE / TEMP\_ERROR / NEEDS\_RECONNECT; `paused`; `next_sync_at`, `consecutive_failures`, `last_error_code`; `current_run_id` + `lease_until` đảm bảo mỗi hộp thư chỉ một lần đồng bộ chạy cùng lúc. |
| `gmail_oauth_states` | Trạng thái tạm của luồng OAuth (PKCE) khi kết nối Gmail. | Khóa chính `state`; `code_verifier`; `purpose` CONNECT / RECONNECT (RECONNECT phải có `link_id`); `expires_at`, `used_at`. |
| `gmail_sync_settings` | Cài đặt đồng bộ của gia đình. | `auto_sync_enabled`; `interval_minutes` ∈ 15 / 30 / 60 / 360; `initial_lookback_days` ∈ 7 / 30 / 90. |
| `gmail_sync_runs` | Mỗi lần chạy đồng bộ. | `trigger` INITIAL / AUTO / MANUAL / RETRY; `status` RUNNING / SUCCESS / PARTIAL / FAILED / CANCELLED; các bộ đếm found / created / skipped / failed / pending. |
| `gmail_sync_run_items` | Kết quả xử lý từng email trong một lần chạy. | `outcome` ORDER\_CREATED / DUPLICATE / FAILED / DEFERRED; `order_id`; `auto_attached` = đã tự gắn vào khoản nợ chưa. |
| `gmail_messages` | Hàng đợi các email đã thấy. | Duy nhất (`family_id`, `mailbox_email`, `message_id`); `status` PENDING / ORDER\_CREATED / DUPLICATE / FAILED / IGNORED; `attempts`; `order_id` đơn đã tạo. |
| `orders` | Đơn hàng Shopee đọc ra từ email. | `order_id` mã đơn trên sàn; `seller`; tiền hàng, voucher, phí ship, `total_payment`; `email_id` duy nhất theo gia đình (chống tạo trùng); `transaction_id` nếu đã ghi thành giao dịch; `liabilities_id` nếu mua trả sau. |
| `order_items` | Từng sản phẩm trong đơn. | `product_name`, `quantity`, `price`, `image_url`. |

### 9. Dashboard

| Bảng | Ý nghĩa | Điểm cần biết |
| --- | --- | --- |
| `dashboard_configs` | Cấu hình dashboard hiện tại, một dòng mỗi gia đình. | `content` jsonb tối đa 256 KB; `version` tăng mỗi lần lưu. |
| `dashboard_config_revisions` | Lịch sử mọi phiên bản cấu hình. | `action` SAVE / RESTORE / RESET\_DEFAULT; `restored_from_version`; duy nhất (`family_id`, `version`). Trigger cấm UPDATE. |

## Các function

40 function chia theo mục đích. Quy ước đặt tên: `fn_assert_*` kiểm tra và ném lỗi nếu sai; `fn_*_series` trả dữ liệu theo từng tháng cho biểu đồ; tham số bắt đầu `p_`. Mọi lỗi nghiệp vụ đều ném qua `fn_raise` dưới dạng `MÃ_LỖI: thông điệp`, backend tách mã lỗi để trả cho giao diện.

### Tiện ích, kiểm tra và khóa

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_raise(code, msg)` | Ném lỗi mã P0001 với nội dung `code: msg`. | — |
| `fn_assert_month(month)` | Kiểm tra chuỗi tháng đúng dạng `YYYY-MM`; sai → `MONTH_INVALID`. | — |
| `fn_prev_month(month)` | Tháng liền trước (`2026-01` → `2025-12`). | text |
| `fn_account_group(type)` | Xếp loại tài khoản: SALARY / CASH / BANK → SPENDABLE (tiền tiêu được); SAVINGS / FUND → RESERVE (dự trữ); ADVANCE → ADVANCE. Dùng để biết một lần chuyển tiền là "phân bổ" hay "rút". | text |
| `fn_lock_family(family, exclusive)` | Advisory lock theo gia đình trong phạm vi transaction. Ghi giao dịch lấy khóa *chia sẻ*; chốt / mở lại tháng lấy khóa *độc quyền* — nên không thể ghi giao dịch trong lúc đang chốt tháng. | — |
| `fn_lock_loan_liability(family, liability)` | Khóa dòng khoản nợ (`FOR UPDATE`), kiểm tra thuộc gia đình. | tên khoản nợ |
| `fn_assert_liability_ready(liability, name)` | Khoản nợ phải `ledger_ready = true`; không thì `LEDGER_MISSING`. | — |

### Kỳ kế toán (mở / khóa tháng)

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_ensure_period(family, month, lock)` | Tạo dòng `accounting_periods` trạng thái OPEN nếu chưa có, rồi khóa dòng đó (SHARE hoặc UPDATE). | trạng thái kỳ |
| `fn_latest_closed_month(family)` | Tháng CLOSED muộn nhất. | text hoặc NULL |
| `fn_period_locked(family, month)` | Tháng có bị khóa không: `month ≤ tháng chốt muộn nhất`. | boolean |
| `fn_assert_period_open(family, month)` | Tháng đã khóa → `PERIOD_CLOSED` ("hãy dùng chức năng điều chỉnh"). Mọi thao tác ghi tiền đều gọi hàm này trước. | — |
| `fn_close_blocker(family, month)` | Lý do chưa chốt được: `MONTH_ALREADY_CLOSED`, hoặc `PREV_MONTH_NOT_CLOSED` (có dữ liệu tháng trước mà tháng trước chưa chốt). NULL = chốt được. | text |

### Lõi sổ cái

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_resolve_accounts(...)` | Chuẩn hóa tài khoản theo loại giao dịch: có quỹ thì dùng tài khoản chứa quỹ; INCOME bỏ `from`, EXPENSE bỏ `to`. Kiểm tra số tiền > 0, đủ tài khoản, nguồn ≠ đích, cùng gia đình. | `o_from`, `o_to` |
| `fn_post_entry(...)` | **Hàm ghi sổ lõi.** Thêm 1 dòng `ledger_entries`, sinh `ledger_lines` theo loại (thu: +đích; chi: −nguồn; chuyển: −nguồn +đích; đảo: đảo dấu dòng cũ), rồi cập nhật cache `accounts.balance` (bật cờ `finance.ledger_posting` để vượt trigger bảo vệ). | id bút toán |
| `fn_effective_entry(tx)` | Bút toán đang có hiệu lực của giao dịch (ORIGINAL / REPLACEMENT / ADJUSTMENT mới nhất, chưa bị đảo). Khi sửa / xóa, đây là bút toán cần đảo. | uuid |
| `fn_check_negative(entries[])` | Sau khi ghi: tài khoản nào bị trừ tiền mà số dư sổ cái < 0 (trừ loại ADVANCE) → `NEGATIVE_BALANCE`. | — |
| `fn_ledger_balance(account)` | Số dư thật của tài khoản = `SUM(ledger_lines.amount)`. | bigint |
| `fn_adjust_transaction(...)` | Điều chỉnh giao dịch thuộc tháng **đã khóa**: ghi bút toán đảo loại ADJUSTMENT vào tháng đang mở, hủy giao dịch gốc, và nếu có số tiền mới thì tạo giao dịch thay thế (source ADJUSTMENT, trỏ `adjusts_transaction_id`). Bắt buộc lý do; nếu tháng gốc chưa khóa → `ADJUST_TARGET_OPEN`. Được `sp_save_transaction` gọi. | — |

### Quỹ

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_fund_balance(fund)` | Số dư quỹ = bút toán gắn quỹ trên tài khoản chứa quỹ + tiền chuyển vào quỹ − tiền chuyển ra. | bigint |
| `fn_fund_unallocated(account)` | Phần chưa phân bổ = số dư tài khoản − tổng số dư các quỹ trong tài khoản. | bigint |
| `fn_assert_fund_sources(account, batch)` | Sau một lô chuyển quỹ: quỹ nguồn hoặc phần chưa phân bổ bị âm → `FUND_INSUFFICIENT`, kèm số tối đa chuyển được. | — |

### Nợ & khoản vay

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_liability_principal(l)` | Tổng gốc = `SUM(liability_movements.amount)`. | bigint |
| `fn_liability_paid(l)` | Tổng đã trả = bút toán EXPENSE / TRANSFER gắn khoản nợ (bút toán đảo tính âm). | bigint |
| `fn_liability_remaining(l)` | Còn nợ = gốc − đã trả. | bigint |
| `fn_refresh_liability(l)` | Ghi lại cache `principal_amount`, `remaining_amount`, `status` (còn 0 → PAID\_OFF). | — |
| `fn_liability_progress(l, from, to)` | Theo từng tháng: đã trả trong tháng và còn nợ cuối tháng. | bảng (month, paid, remaining) |
| `fn_loan_interest_month(family, month)` | Tổng tiền lãi vay đã trả trong tháng (giao dịch có `loan_payments.component = INTEREST`). | bigint |
| `fn_loan_interest_total(l)` | Tổng lãi đã trả của một khoản vay. | bigint |

### Tạm ứng

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_advance_items(account)` | Danh sách khoản ứng của tài khoản ADVANCE: giao dịch ACTIVE đi ra từ tài khoản + số dư ban đầu âm. | bảng khoản ứng |
| `fn_advance_inflows(account)` | Danh sách tiền đi vào tài khoản ADVANCE (các lần hoàn trả) + số dư ban đầu dương. | bảng tiền vào |
| `fn_advance_current_item(tx)` | Lần theo chuỗi `adjusts_transaction_id` (tối đa 20 bước) để tìm bản ACTIVE mới nhất của một khoản ứng sau khi bị điều chỉnh; NULL nếu đã hủy hẳn. | uuid |

### Báo cáo, chốt tháng và dashboard

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_month_summary(family, month)` | Số liệu chốt tháng tính trên sổ cái: `carry_in`, thu, chi, phân bổ (tiền vào RESERVE), rút (tiền ra từ RESERVE), điều chỉnh kỳ trước. `spendable = carry_in + thu − chi − phân bổ + rút + điều chỉnh`. | 1 dòng |
| `fn_month_account_balances(family, month)` | Từng tài khoản: đầu kỳ (lấy từ bản chốt tháng trước, không có thì cộng sổ cái), tổng tăng, tổng giảm, cuối kỳ. | bảng theo tài khoản |
| `fn_month_flow_items(family, from, to)` | Gán từng giao dịch ACTIVE (MANUAL / RECURRING) vào một "rổ": INCOME, DEBT (trả nợ), EXP\_FIXED (chi định kỳ), EXP\_MANUAL, ADVANCE (hoàn ứng), ALLOC\_FUND, ALLOC\_SAVINGS, WITHDRAWAL. | bảng giao dịch + rổ |
| `fn_month_flow(family, from, to, owners)` | Cộng theo tháng từ `fn_month_flow_items`, lọc theo người (chồng / vợ / gia đình): thu, chi cố định, chi tay, trả nợ, hoàn ứng, phân bổ, rút, còn lại, mua trả sau (từ ORDER\_ATTACH), còn lại sau trả sau, lãi vay. | bảng theo tháng |
| `fn_account_balance_series(family, from, to, until)` | Số dư từng tài khoản cuối mỗi tháng (ưu tiên số trong bản chốt, không có thì cộng dồn sổ cái). `until` chặn không vượt quá tháng hiện tại. | bảng (month, account) |
| `fn_fund_balance_series(...)` | Số dư từng quỹ theo tháng, kèm một dòng `fund_id` NULL cho phần chưa phân bổ của mỗi tài khoản chứa quỹ. | bảng (month, fund) |
| `fn_liability_balance_series(...)` | Dư nợ và số đã trả theo tháng cho mọi khoản nợ (gọi `fn_liability_progress`). | bảng (month, liability) |

### Gia đình

| Function | Làm gì | Trả về |
| --- | --- | --- |
| `fn_family_has_financial_data(family)` | Gia đình đã có bất kỳ dữ liệu tài chính nào chưa (tài khoản, giao dịch, nợ, quỹ, Gmail, chốt tháng…). | boolean |
| `fn_dissolve_empty_family(family)` | Giải tán gia đình khi thành viên cuối rời đi: chỉ khi chưa có dữ liệu tài chính và không còn ai; xóa dữ liệu phụ (Gmail, dashboard, auto\_configs) rồi xóa `families`. | — |

### Trigger bảo vệ dữ liệu

11 trigger function đảm bảo không ai (kể cả code backend viết sai) phá được quy tắc sổ cái.

| Trigger function | Gắn vào | Tác dụng |
| --- | --- | --- |
| `trg_ledger_immutable` | `ledger_entries`, `ledger_lines`, `fund_movements`, `liability_movements`, `loan_payments`, `loan_term_changes`, `advance_allocations`, `monthly_closing_balances` | Chặn mọi UPDATE / DELETE (`LEDGER_IMMUTABLE`): các bảng này chỉ được thêm. |
| `trg_accounts_balance_guard` | `accounts.balance` | Chỉ `fn_post_entry` (khi cờ `finance.ledger_posting = on`) mới đổi được số dư (`BALANCE_READONLY`). |
| `trg_accounts_type_guard` | `accounts.type` | Đã có dòng sổ cái thì không đổi loại tài khoản. |
| `trg_liabilities_cache_guard` | `liabilities` | Chỉ `fn_refresh_liability` đổi được gốc / còn lại / trạng thái (`LIABILITY_READONLY`). |
| `trg_ledger_entries_007_guard` | trước khi thêm `ledger_entries` | Quỹ đã đóng → `FUND_CLOSED`; chi từ quỹ đang khóa → `FUND_LOCKED`; tài khoản đã đóng → `ACCOUNT_CLOSED`. |
| `trg_ledger_entries_liability` | sau khi thêm `ledger_entries` có `liability_id` | Kiểm tra khoản nợ cùng gia đình và sẵn sàng, không trả vượt (`LIABILITY_OVERPAID`), rồi làm mới cache khoản nợ. |
| `trg_liability_movements_reason` | `liability_movements` | MANUAL\_ADJUST phải có ghi chú lý do. |
| `trg_loan_terms_guard` | `loan_terms` | Cấm xóa và cấm sửa số tiền, ngày, ngày trả; chỉ sửa được số hợp đồng và bên cho vay. |
| `trg_monthly_closing_guard` | `monthly_closing` | Cấm xóa; chỉ cho đổi ACTIVE → SUPERSEDED và giữ nguyên mọi số liệu. |
| `trg_savings_details_type` | `savings_details` | Chỉ tài khoản SAVINGS mới có thông tin sổ. |
| `trg_dashboard_revision_no_update` | `dashboard_config_revisions` | Cấm UPDATE lịch sử cấu hình. |

### View đối soát

| View | Dùng để |
| --- | --- |
| `v_account_reconciliation` | So cache `accounts.balance` với tổng `ledger_lines`; cột `diff` ≠ 0 nghĩa là cache bị lệch. |
| `v_liability_reconciliation` | So cache `remaining_amount` với `fn_liability_remaining`. |

## Các stored procedure

13 stored procedure là cửa ghi dữ liệu tiền: backend gọi `CALL sp_...` thay vì tự INSERT / UPDATE, nên mọi kiểm tra nằm trong một transaction của DB. Phần lớn SP chạy theo cùng khuôn: khóa gia đình → chống ghi trùng (idempotency) → kiểm tra tháng còn mở → ghi → kiểm tra số dư sau khi ghi. Cột "Gọi từ" là class Java gọi SP.

| Stored procedure | Làm gì (các bước chính) | Gọi từ |
| --- | --- | --- |
| `sp_save_transaction` | Tạo mới hoặc sửa giao dịch. Khóa gia đình (chia sẻ) → bỏ qua nếu `idempotency_key` đã ghi → có `adjusts_transaction_id` thì chuyển sang `fn_adjust_transaction` → `fn_resolve_accounts`. **Tạo mới:** tháng phải mở, thêm `transactions`, ghi bút toán ORIGINAL. **Sửa:** kiểm tra `version`, tháng cũ và tháng mới đều mở, ghi REVERSAL đảo bút toán cũ + REPLACEMENT bản mới, tăng `version`. Cuối cùng `fn_check_negative`. | `TransactionService`, `RecurringSuggestionService`, `SavingsService` |
| `sp_delete_transaction` | Hủy mềm giao dịch: kiểm tra `version` và tháng còn mở → ghi bút toán REVERSAL → `status = VOIDED`. Không xóa dòng nào. | `TransactionService` |
| `sp_create_account` | Tạo tài khoản. Gửi lại cùng `id` thì bỏ qua; tên trùng → `ACCOUNT_NAME_DUPLICATE`; chỉ ADVANCE được số dư ban đầu âm. Có số dư ban đầu thì ghi bút toán OPENING (tháng phải mở). | `AccountService` |
| `sp_record_fund_movements` | Ghi một lô chuyển tiền giữa các quỹ trong một tài khoản. `p_lines` là JSON `[{from, to, amount}]`. Kiểm tra quỹ thuộc tài khoản và chưa đóng, tháng mở; cuối cùng `fn_assert_fund_sources`. | `FundMovementRepo` |
| `sp_reverse_fund_batch` | Hủy một lô phân bổ bằng lô mới đảo chiều (from ↔ to) ghi vào tháng hiện tại. Lô thuộc tháng đã khóa thì không hủy được; mỗi lô chỉ hủy một lần. | `FundMovementRepo` |
| `sp_record_advance_allocations` | Ghi lần hoàn ứng trả cho khoản nào. `p_lines` là JSON `[{itemType, itemId, amount}]`. Kiểm tra: tài khoản là ADVANCE, giao dịch hoàn trả hợp lệ và chưa phân bổ, mỗi dòng thuộc tài khoản, tổng dòng = số tiền hoàn trả, không khoản nào bị hoàn vượt số gốc (`ADVANCE_ITEM_OVERPAID`). | `TransactionService` |
| `sp_create_liability` | Tạo khoản nợ (cache = 0, `ledger_ready = true`), rồi nếu gốc > 0 thì gọi `sp_record_liability_movement` với INITIAL\_PRINCIPAL. | `LiabilityService`, `TransactionService` |
| `sp_record_liability_movement` | Ghi biến động gốc. ORDER\_ATTACH: đơn chưa gắn khoản nợ nào; ORDER\_DETACH: phải khớp đúng biến động gắn đơn. Giảm gốc không được làm dư nợ âm. Cuối cùng `fn_refresh_liability`. | `TransactionService`, `LiabilityMovementRepo` |
| `sp_create_loan_terms` | Khai báo hợp đồng vay cho một khoản nợ: chưa có hợp đồng, số hợp đồng không trùng, dữ liệu hợp lệ. Thêm `loan_terms` và 2 dòng `loan_term_changes` nguồn INITIAL (lãi suất, gốc mỗi kỳ). | `LoanService` |
| `sp_record_loan_term_change` | Đổi lãi suất hoặc gốc mỗi kỳ từ một ngày hiệu lực (trong thời hạn vay). Nguồn USER bắt buộc có lý do. | `LoanService` |
| `sp_record_loan_payment` | Gắn giao dịch đã ghi với khoản vay. PRINCIPAL / PREPAYMENT: giao dịch phải gắn đúng khoản nợ (làm giảm dư nợ). INTEREST: giao dịch *không* gắn khoản nợ (lãi là chi phí, không giảm nợ). | `LoanPaymentRepo` |
| `sp_close_month` | Chốt tháng. Khóa gia đình **độc quyền** → `fn_close_blocker` → `fn_month_summary` → thêm `monthly_closing` (ACTIVE) + `monthly_closing_balances` từ `fn_month_account_balances` → kỳ chuyển CLOSED. | `MonthClosingService` |
| `sp_reopen_month` | Mở lại tháng: bắt buộc lý do; chỉ mở được tháng chốt muộn nhất; bản chốt cũ chuyển SUPERSEDED (không xóa); kỳ về OPEN. | `MonthClosingService` |

## Luồng nghiệp vụ chính

### Ghi, sửa, xóa giao dịch

![Các nhánh xử lý của sp_save_transaction](sp-save-transaction.png)

Mọi lần tạo hoặc sửa giao dịch đều qua `sp_save_transaction`; xóa thì qua `sp_delete_transaction` với cùng cách khóa, nhưng chỉ ghi một bút toán REVERSAL.

Ví dụ: chi 100.000 đ tiền mặt trong tháng 2026-11, rồi sửa và xóa. `transactions` chỉ có **một dòng** bị cập nhật; sổ cái thì **chỉ thêm dòng**, nên luôn truy lại được lịch sử.

| Bước | `transactions` sau bước | Bút toán thêm vào `ledger_entries` | Dòng thêm vào `ledger_lines` (Tiền mặt) |
| --- | --- | --- | --- |
| 1. Tạo khoản chi 100.000 | version 1, ACTIVE, 100.000 | ORIGINAL | −100.000 |
| 2. Sửa thành 120.000 (tháng còn mở) | version 2, ACTIVE, 120.000 | REVERSAL (đảo bước 1) + REPLACEMENT | +100.000 và −120.000 |
| 3. Xóa | version 3, VOIDED | REVERSAL (đảo bước 2) | +120.000 |
| 2'. Nếu tháng 11 đã chốt, sửa từ tháng 12 thay cho bước 2 | bản gốc VOIDED; thêm giao dịch mới source ADJUSTMENT, `adjusts_transaction_id` = bản gốc | 2 bút toán ADJUSTMENT ghi vào tháng 2026-12 | +100.000 và −120.000 (tháng 12); số đã chốt của tháng 11 giữ nguyên |

Sau mỗi bước, `accounts.balance` của Tiền mặt = tổng cột cuối cộng dồn; sau bước 3 tổng bằng 0, đúng như chưa từng chi.

### Chốt và mở lại tháng

1. Backend gọi `fn_close_blocker` để biết có chốt được không: tháng trước có dữ liệu thì phải chốt trước.
2. `sp_close_month` lấy khóa gia đình **độc quyền**, nên các lệnh ghi giao dịch (khóa chia sẻ) phải đợi.
3. `fn_month_summary` tính thu, chi, phân bổ, rút, điều chỉnh và số mang sang; `fn_month_account_balances` tính số dư từng tài khoản.
4. Ghi `monthly_closing` (ACTIVE) và `monthly_closing_balances`; `accounting_periods` chuyển CLOSED. Từ đây mọi lệnh ghi vào tháng này hoặc tháng cũ hơn bị `PERIOD_CLOSED`; muốn sửa phải dùng điều chỉnh (bước 2' ở trên).
5. Mở lại bằng `sp_reopen_month`: chỉ tháng chốt muộn nhất, phải có lý do; bản chốt cũ thành SUPERSEDED, kỳ về OPEN. Chốt lại sẽ tạo bản ACTIVE mới.

### Hoàn tạm ứng

1. Khoản ứng là tiền đi ra từ tài khoản ADVANCE (`fn_advance_items`); tài khoản này được phép âm.
2. Khi được trả lại, ghi giao dịch chuyển tiền vào tài khoản ADVANCE bằng `sp_save_transaction`.
3. Ngay sau đó `sp_record_advance_allocations` ghi lần trả này trả cho những khoản ứng nào; tổng phải bằng số tiền trả và không khoản nào bị trả vượt.

### Đơn hàng từ Gmail thành khoản nợ

1. Theo lịch trong `gmail_sync_settings`, backend mở một `gmail_sync_runs`; mỗi email mới vào `gmail_messages` với trạng thái PENDING.
2. Email đọc được thành đơn → thêm `orders` + `order_items`. `email_id` duy nhất nên email đã xử lý sẽ thành DUPLICATE. Kết quả từng email ghi vào `gmail_sync_run_items`.
3. Nếu `auto_configs` chỉ định một khoản nợ, backend gắn đơn vào đó bằng biến động ORDER\_ATTACH trong `liability_movements`, làm tăng dư nợ (mua trả sau). Gỡ đơn là ORDER\_DETACH với số âm.

### Đăng nhập

1. Trước khi kiểm tra mật khẩu, backend xem `auth_throttle` theo key `login:user:<id>`; đang bị khóa thì từ chối ngay.
2. Sai mật khẩu → tăng `attempts`, vượt ngưỡng thì đặt `locked_until`. Đúng → xóa bộ đếm và tạo một dòng `user_sessions`.
3. Đăng xuất, đổi hoặc đặt lại mật khẩu → phiên bị thu hồi bằng `revoked_at` + `revoke_reason`.

## Ghi chú và điểm cần lưu ý

Những điểm dưới đây đọc thấy trong `finance1.sql`; nên kiểm tra lại trên DB thật trước khi sửa.

- **Trigger bất biến của `ledger_lines` đang bị tắt** (`ALTER TABLE ledger_lines DISABLE TRIGGER tg_ledger_lines_immutable`). Khi tắt, dòng sổ cái có thể bị UPDATE / DELETE, phá nguyên tắc chỉ ghi thêm. Nếu chỉ tắt tạm lúc chạy seed / migration thì nên bật lại bằng `ENABLE TRIGGER`.
- **Sequence trỏ sang schema `test`**: cột `id` của `gmail_account`, `orders`, `order_items` có default `nextval('test.*_id_seq')`, không phải `finance1`. Khôi phục dump vào DB không có schema `test` sẽ lỗi khi thêm dòng mới.
- **Ràng buộc `ck_families_name_len` bị dump sai cú pháp** (`CHECK (CHECK (...) NOT VALID)`), nên chạy lại nguyên file có thể lỗi ở câu này.
- **Một số cột liên kết không có khóa ngoại**: `orders` (family, transaction, liability), `order_items.order_id`, các bảng Gmail với `families`, `recurring_items.fund_id` / `liability_id`, `auto_configs`, `loan_terms.family_id`. Backend phải tự giữ đúng.
- **Kiểu thời gian chưa thống nhất**: phần lớn dùng `timestamptz`, riêng `users`, `orders`, `gmail_account`, `auto_configs` dùng `timestamp` không múi giờ.
- **File nào là schema hiện tại**: `backend/sql/000_full_schema.sql` (chỉ cấu trúc, đủ tới script 013). Các bản dump `finance1.sql`, `backend/finance.sql`, `backend/public.sql` chứa dữ liệu thật nên không nằm trong repo. Schema được xây dần bằng các script `backend/sql/002_*` đến `013_*` (Hibernate `ddl-auto: none`, không tự tạo bảng).
- **Muốn biết số dư có lệch không**: `SELECT * FROM v_account_reconciliation WHERE diff <> 0;` và tương tự với `v_liability_reconciliation`.
