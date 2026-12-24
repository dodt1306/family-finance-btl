# Script cơ sở dữ liệu

Các script viết **không gắn tên schema**; chạy với `search_path` trỏ tới schema đích
(`finance1` theo `application.yml`). Dump `finance1.sql` chứa dữ liệu thật nên không nằm trong repo;
dựng DB mới bằng `000_full_schema.sql`.

## Dựng database mới (nhanh)

Database trống thì chỉ cần `000_full_schema.sql` (đủ cấu trúc tới 013, không có dữ liệu), rồi tùy chọn nạp dữ liệu mẫu.
`seed_test_3months.sql` **xóa toàn bộ dữ liệu** của schema trước khi nạp, không chạy trên database thật.

```bash
createdb finance
psql -d finance -v ON_ERROR_STOP=1 -f backend/sql/000_full_schema.sql
psql -d finance -v ON_ERROR_STOP=1 -f backend/sql/seed_test_3months.sql
```

Database đã có dữ liệu thì theo thứ tự dưới đây.

## Thứ tự chạy

1. **Sao lưu** DB trước khi chạy lần đầu trên dữ liệu thật:
   ```bash
   pg_dump -n finance1 -f backup_before_ledger.sql finance
   ```
2. Schema gốc: DB đang chạy đã có sẵn. Dựng DB mới thì dùng `000_full_schema.sql` (mục trên), bỏ qua các bước còn lại.
3. `002_ledger_schema.sql` — bảng sổ cái, kỳ tháng, bản chốt, trigger bất biến, hàm và
   stored procedure (`sp_save_transaction`, `sp_delete_transaction`, `sp_close_month`,
   `sp_reopen_month`, ...). Chạy lại được.
4. `002_ledger_migration.sql` — đưa giao dịch cũ vào sổ cái, bù chênh lệch bằng bút toán
   OPENING, rồi in báo cáo (đối soát, OPENING, tài khoản âm, định kỳ nghi trùng). Chạy lại
   được: chỉ chuyển giao dịch chưa có bút toán.

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/002_ledger_schema.sql
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/002_ledger_migration.sql
```

Không triển khai bản build có sổ cái lên DB có dữ liệu cũ trước khi chạy bước 4: sửa / hủy
giao dịch cũ sẽ báo `LEDGER_MISSING`.

## Feature 003: khoản nợ đi qua sổ cái

5. `003_liability_ledger.sql`: bảng biến động nợ `liability_movements`, các hàm tính
   số gốc / số còn lại, trigger kiểm tra trả nợ trên `ledger_entries`, chốt chặn cache
   `liabilities`, `sp_record_liability_movement`, `sp_create_liability`, đối soát, tiến độ.
   Không sửa stored procedure của 002. Chạy lại được.
6. `003_liability_migration.sql`: dựng lịch sử cho khoản nợ hiện có, giữ nguyên số còn lại
   (chênh lệch → biến động `MIGRATION_ADJUST`), rồi in báo cáo. Chạy lại được.

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/003_liability_ledger.sql
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/003_liability_migration.sql
```

**Phải chạy bước 6 trước khi bật bản build 003.** Khoản nợ chưa có biến động có số còn
lại tính ra âm, nên mọi lần trả nợ sẽ bị `LIABILITY_OVERPAID`. Kiểm tra nhanh:

```sql
SELECT * FROM v_liability_reconciliation WHERE diff <> 0;   -- kỳ vọng: không có dòng
```

Khoản nợ chưa chuyển đổi (`ledger_ready = false`) bị chặn mọi lần trả / gắn / gỡ đơn với
lỗi `LEDGER_MISSING`, nên cache số gốc / số còn lại cũ không bị ghi đè trước khi chuyển đổi.

### Sửa khoản nợ đã bị ghi trước khi chuyển đổi (lỗi "Số nợ còn lại ... sẽ âm")

Nếu bản 003 đầu tiên đã chạy (gắn đơn, trả nợ) **trước** `003_liability_migration.sql`, cache
`principal_amount` / `remaining_amount` của khoản nợ đó đã bị ghi đè bằng số âm, và bản
chuyển đổi cũ bỏ qua khoản nợ ấy. Cách sửa:

1. Sao lưu DB.
2. Chạy lại `003_liability_ledger.sql` (bản mới: thêm `ledger_ready`, `liability_baseline`).
3. Chạy `003_liability_migration.sql`. Nếu báo `LIABILITY_BASELINE_MISSING: ... <tên khoản nợ> (<id>)`,
   nhập số gốc / số còn lại **trước 003** của khoản nợ đó, lấy từ bản sao lưu trước 003:
   ```sql
   INSERT INTO liability_baseline (liability_id, principal_amount, remaining_amount, source)
   VALUES ('<id>', <principal_amount trước 003>, <remaining_amount trước 003>, 'MANUAL');
   ```
4. Chạy lại `003_liability_migration.sql`. Số còn lại = số trước 003 + các đơn đã gắn qua
   ứng dụng sau khi triển khai. Kiểm tra `v_liability_reconciliation` không còn dòng lệch.

Chạy thử trên bản sao trước; truy vấn báo cáo ở cuối `002_ledger_migration.sql` có thể chạy
lại bất kỳ lúc nào (xem `specs/002-insert-only-ledger/quickstart.md`, bước #1).

## Feature 004: khoản vay ngân hàng có lãi suất

7. `004_loan_schedule.sql`: điều khoản khoản vay (`loan_terms`), lãi suất / gốc mỗi kỳ theo thời gian
   (`loan_term_changes`, chỉ ghi thêm), liên kết khoản trả với kỳ (`loan_payments`, chỉ ghi thêm),
   biến động nợ `MANUAL_ADJUST` (bắt buộc lý do), thủ tục `sp_create_loan_terms`,
   `sp_record_loan_term_change`, `sp_record_loan_payment`, hàm `fn_loan_interest_month`,
   `fn_loan_interest_total`. Không sửa stored procedure nào của 002/003. Chạy lại được.
   **Chạy sau bước 6** (khoản nợ phải `ledger_ready`).

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/004_loan_schedule.sql
```

Lịch trả (gốc, lãi từng kỳ) **không lưu trong DB**: ứng dụng tính bằng `LoanScheduleCalculator`
từ các bảng trên. Kiểm tra nhanh dữ kiện của một khoản vay:

```sql
SELECT * FROM loan_terms WHERE contract_no = 'LD2617555608';
SELECT kind, value, effective_date, source, reason, created_at
FROM loan_term_changes WHERE liability_id = '<id>' ORDER BY effective_date, created_at;
SELECT p.installment_no, p.component, t.amount, t.status, t.date, t.closing_month
FROM loan_payments p JOIN transactions t ON t.id = p.transaction_id
WHERE p.liability_id = '<id>' ORDER BY p.installment_no NULLS LAST, p.created_at;
SELECT fn_liability_remaining('<id>') AS du_no, fn_loan_interest_total('<id>') AS lai_da_tra;
```

Xem lịch đầy đủ qua `GET /api/liabilities/<id>/schedule`.

## Feature 005: thu / chi cố định và gợi ý

8. `005_recurring_suggestions.sql`: thêm vào `recurring_items` ngày gợi ý (`suggestion_day`, mặc định 1),
   tháng bắt đầu gợi ý (`first_suggestion_month`), ghi chú, lưu trữ (`archived_at`), `version`; tạo bảng
   `recurring_decisions` (quyết định ACCEPTED / SKIPPED của người dùng với gợi ý một tháng). Không sửa
   stored procedure nào. Chạy lại được. **Chạy sau bước 7.**

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/005_recurring_suggestions.sql
```

- Mục cố định có sẵn nhận `first_suggestion_month` = tháng chạy script: không sinh gợi ý cho các tháng cũ.
  Tháng đã có giao dịch định kỳ (`recurring_item_id` + `closing_month`) tự coi là đã ghi nhận.
- Script in `WARNING` cho mục có số tiền / chu kỳ không hợp lệ và khi đó **chưa** tạo ràng buộc
  `ck_ri_amount`. Sửa các mục đó trên màn hình "Thu chi cố định" rồi chạy lại script.
- Ứng dụng không còn tự ghi giao dịch cố định: người dùng đồng ý từng gợi ý.

Kiểm tra nhanh:

```sql
SELECT i.name, d.month, d.status, d.transaction_id
FROM recurring_decisions d JOIN recurring_items i ON i.id = d.recurring_item_id
ORDER BY d.month, i.name;
```

## Feature 007: trang Tài khoản, Quỹ, Khoản vay

9. **Sao lưu** DB trước khi chạy trên dữ liệu thật:
   ```bash
   pg_dump -n finance1 -f backup_before_007.sql finance
   ```
10. `007_accounts_funds.sql`: thêm `note` / `closed_at` / `version` cho `accounts` và `funds`, `target_amount` cho
    `funds`, `version` cho `liabilities`; bảng `fund_movements` (phân bổ giữa các quỹ, chỉ ghi thêm) và
    `savings_details` (thông tin sổ tiết kiệm); hàm `fn_fund_balance`, `fn_fund_unallocated`; thủ tục
    `sp_create_account` (bút toán OPENING cho số dư ban đầu), `sp_record_fund_movements`,
    `sp_reverse_fund_batch`; trigger chặn bút toán vào quỹ khóa / quỹ đóng / tài khoản đóng
    (`tg_ledger_entries_007_guard`) và chặn đổi loại tài khoản đã có giao dịch. Không sửa stored procedure
    nào của 002–005. Chạy lại được. **Chạy sau bước 8.**

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/007_accounts_funds.sql
```

- Nếu có tài khoản / quỹ đang mở trùng tên, script in `WARNING` và **chưa** tạo chỉ mục tên duy nhất. Đổi tên
  rồi chạy lại script.
- Ngay sau khi chạy, gần như toàn bộ số dư tài khoản quỹ nằm ở "chưa phân bổ". Dùng "Phân bổ ban đầu" trên
  trang Quỹ để chia vào các quỹ.

Kiểm tra nhanh (kỳ vọng 0 dòng):

```sql
-- Σ quỹ + chưa phân bổ = số dư tài khoản
SELECT a.id FROM accounts a
WHERE EXISTS (SELECT 1 FROM funds f WHERE f.account_id = a.id)
  AND fn_ledger_balance(a.id) <> fn_fund_unallocated(a.id)
      + (SELECT coalesce(sum(fn_fund_balance(f.id)), 0) FROM funds f WHERE f.account_id = a.id);
-- Tài khoản đã đóng có số dư 0
SELECT id FROM accounts WHERE closed_at IS NOT NULL AND fn_ledger_balance(id) <> 0;
```

## Feature 008: dashboard biểu đồ

11. `008_dashboard.sql`: hàm **chỉ đọc** cho dashboard (`fn_month_flow_items`, `fn_month_flow`,
    `fn_account_balance_series`, `fn_fund_balance_series`, `fn_liability_balance_series`) và hai bảng cấu hình
    dashboard chung của gia đình (`dashboard_configs`, `dashboard_config_revisions` chỉ ghi thêm). Không sửa bảng
    tiền và stored procedure nào của 002–007. Chạy lại được. **Chạy sau bước 10 (007).**

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/008_dashboard.sql
```

- Từ 008, tiêu đề trang Chi tiết tháng (Thu nhập / Chi tiêu / Chuyển quỹ, tiết kiệm / Còn lại) đọc từ
  `fn_month_flow`. Đo trước ảnh hưởng bằng truy vấn ở `specs/008-finance-analytics-dashboard/quickstart.md`
  (Chuẩn bị #2).

Kiểm tra nhanh (kỳ vọng 0 dòng): `remaining = income − expense − allocation` ở mọi tháng.

```sql
SELECT * FROM fn_month_flow('<family-id>', '2026-01', '2026-12')
WHERE remaining <> income - expense - allocation;
```

## Feature 009: trang Cài đặt và Kết nối Gmail

12. **Xoay client secret Google trước khi triển khai.** Secret cũ từng nằm trong mã nguồn
    (`GoogleOAuthService`) nên đã có trong lịch sử git: tạo secret mới trên Google Cloud Console → Credentials,
    rồi **xóa secret cũ**.
13. `009_gmail_integration.sql`: mở rộng `gmail_account` (nhãn, trạng thái, tạm dừng, lịch đồng bộ, lease), bảng
    `gmail_oauth_states`, `gmail_sync_settings`, `gmail_messages`, `gmail_sync_runs`, `gmail_sync_run_items`, và chỉ
    mục duy nhất một phần `uq_orders_family_email` trên `orders`. Không đụng bảng tiền / stored procedure nào.
    Chạy lại được. **Chạy sau bước 11 (008).**

Kiểm tra trùng trước khi chạy (kỳ vọng 0 dòng; có dòng thì script vẫn chạy nhưng in `NOTICE` và **chưa** tạo chỉ
mục tương ứng):

```sql
SELECT family_id, email_id, count(*) FROM orders
WHERE email_id IS NOT NULL GROUP BY 1, 2 HAVING count(*) > 1;
SELECT lower(email), count(*) FROM gmail_account
WHERE email IS NOT NULL GROUP BY 1 HAVING count(*) > 1;
```

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/009_gmail_integration.sql
```

Biến môi trường của backend (không ghi giá trị thật vào `application.yml`):

| Biến | Ý nghĩa |
|---|---|
| `GOOGLE_OAUTH_CLIENT_ID` | Client ID OAuth của Google. Thiếu thì mục Gmail báo "Máy chủ chưa cấu hình". |
| `GOOGLE_OAUTH_CLIENT_SECRET` | Client secret (bản **mới** sau khi xoay). |
| `GOOGLE_OAUTH_REDIRECT_URI` | Mặc định `https://home.choi.one/auth/callback` (đúng URI đã đăng ký với Google). |
| `GOOGLE_OAUTH_ALLOWED_RETURN_ORIGINS` | Các địa chỉ ứng dụng được phép quay về sau khi đồng ý trên Google, phân tách bằng dấu phẩy. Mặc định: các địa chỉ giao diện trong `CorsConfig` (không gồm cổng backend 8088). |
| `GOOGLE_OAUTH_DEFAULT_RETURN_ORIGIN` | Địa chỉ quay về khi không đọc được phiên liên kết. Mặc định `https://home.choi.one`. |

Các bí mật khác (T095) cũng **chỉ** đặt bằng biến môi trường; thiếu `DB_PASSWORD`, `JWT_SECRET` hoặc `GEMINI_API_KEY`
thì backend không khởi động:

| Biến | Ý nghĩa |
|---|---|
| `DB_URL` | JDBC URL. Mặc định `jdbc:postgresql://192.168.1.100:5432/finance?currentSchema=finance1`. |
| `DB_USERNAME` | Mặc định `appuser`. |
| `DB_PASSWORD` | Mật khẩu DB. **Bắt buộc.** |
| `JWT_SECRET` | Base64 của khóa HMAC ≥ 32 byte (`openssl rand -base64 48`). **Bắt buộc.** Đổi khóa làm mọi phiên đăng nhập cũ hết hiệu lực. |
| `GEMINI_API_KEY` | API key Gemini. **Bắt buộc.** |

Trên máy phát triển: chép `backend/application-local.example.yml` thành `backend/application-local.yml` (đã nằm trong
`.gitignore`) và điền giá trị; backend tự đọc file này nếu có.

**Phải đổi** mật khẩu DB, JWT secret và API key Gemini: các giá trị cũ từng nằm trong `application.yml` nên đã có trong
lịch sử git.

- Liên kết cũ không có `refresh_token` chuyển sang "Cần kết nối lại"; liên kết còn lại được đồng bộ ở lượt kế tiếp và
  tự bổ sung địa chỉ email.
- Giao diện không được backend phục vụ: bundle cũ trong `backend/src/main/resources/static` (từ commit đầu, vẫn gọi các
  endpoint Gmail đã gỡ) đã được gỡ (T101).
- Ứng dụng OAuth ở trạng thái **Testing** trên Google chỉ cấp quyền 7 ngày: liên kết sẽ đòi kết nối lại hằng tuần.
  Chuyển sang **In production** để dùng lâu dài.

Kiểm tra nhanh:

```sql
SELECT id, email, status, paused, next_sync_at, consecutive_failures, last_error_code FROM gmail_account;
SELECT status, count(*) FROM gmail_messages GROUP BY status;
SELECT link_id, trigger, status, found_count, created_count, skipped_count, failed_count, error_code
FROM gmail_sync_runs ORDER BY started_at DESC LIMIT 20;
```

## Feature 010: đăng nhập, đăng ký, gia đình và thành viên

Chạy **sau** `009_gmail_integration.sql`. Script chạy lại được.

1. Sao lưu: `pg_dump -n finance1 -f backup_before_010.sql finance`.
2. Kiểm tra trùng tên đăng nhập / email (không phân biệt hoa thường). Kỳ vọng: không có dòng nào. Có trùng thì script
   **dừng** kèm danh sách, không tự sửa dữ liệu; xử lý tay rồi chạy lại.

   ```sql
   SELECT lower(username), count(*) FROM users GROUP BY 1 HAVING count(*) > 1;
   SELECT lower(email), count(*) FROM users WHERE email IS NOT NULL GROUP BY 1 HAVING count(*) > 1;
   ```

3. Chạy script:

   ```bash
   PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/010_auth_family.sql
   ```

Script này:

- cho phép tài khoản chưa có gia đình (`users.family_id`, `users.role` nullable);
- thêm `display_name` (điền bằng `username`);
- tạo chỉ mục duy nhất `lower(username)` / `lower(email)`;
- đổi `fk_users_family` sang `ON DELETE RESTRICT`;
- tạo 5 bảng `user_sessions`, `family_invitations`, `family_activities`, `password_reset_tokens`, `auth_throttle`;
- tạo 2 hàm `fn_family_has_financial_data`, `fn_dissolve_empty_family`.

**Mọi người dùng phải đăng nhập lại một lần** sau khi triển khai: token cũ không gắn phiên nên không thu hồi được
(research R1).

Biến môi trường mới (không ghi vào `application.yml`):

| Biến | Ý nghĩa |
|---|---|
| `APP_MAIL_MODE` | `log` (mặc định: thư ghi ra log backend, không gửi) hoặc `smtp`. |
| `MAIL_HOST`, `MAIL_PORT` | Máy chủ SMTP, ví dụ `smtp.gmail.com` / `587`. |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Tài khoản SMTP (App Password / API key). **Không commit.** |
| `MAIL_FROM` | Người gửi, ví dụ `Family Finance <no-reply@…>`. |
| `APP_AUTH_SESSION_REMEMBER_DAYS` | Hạn phiên có "Ghi nhớ đăng nhập". Mặc định 30. |
| `APP_AUTH_SESSION_DEFAULT_HOURS` | Hạn phiên không ghi nhớ. Mặc định 24. |
| `SERVER_FORWARD_HEADERS_STRATEGY` | Đặt `framework` khi chạy sau reverse proxy, để giới hạn theo IP dùng IP thật. |

Liên kết đặt lại mật khẩu dùng danh sách địa chỉ `GOOGLE_OAUTH_ALLOWED_RETURN_ORIGINS` /
`GOOGLE_OAUTH_DEFAULT_RETURN_ORIGIN` (Feature 009).

Kiểm tra nhanh:

```sql
SELECT username, display_name, role, family_joined_at FROM users;
SELECT type, details, occurred_at FROM family_activities ORDER BY id;
SELECT confdeltype FROM pg_constraint WHERE conname = 'fk_users_family';   -- 'r' = RESTRICT
```

## Feature 011: hoàn trả tạm ứng theo từng giao dịch

Chạy **sau** `010_auth_family.sql`. Script chạy lại được. Không chuyển đổi dữ liệu: các lần hoàn trả cũ được tự phân bổ
(cũ nhất trước) khi đọc.

**Phải chạy trước khi bật bản build 011.** Thiếu bảng `advance_allocations` thì không chỉ màn hình hoàn trả lỗi mà mọi lần
sửa giao dịch cũng lỗi (backend kiểm tra giao dịch đang sửa có phải lần hoàn trả đã gắn khoản tạm ứng không).

1. Sao lưu: `pg_dump -n finance1 -f backup_before_011.sql finance`.
2. Chạy script:

   ```bash
   PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/011_advance_allocations.sql
   ```

Script này tạo bảng `advance_allocations` (chỉ ghi thêm), các hàm đọc `fn_advance_items`, `fn_advance_inflows`,
`fn_advance_current_item` và thủ tục `sp_record_advance_allocations`. Không sửa bảng tiền / stored procedure nào của 002–010.

Đối soát đẳng thức nền trước khi bật bản build (kỳ vọng: không có dòng nào):

```sql
SELECT a.id, a.name
FROM accounts a
WHERE a.type = 'ADVANCE'
  AND fn_ledger_balance(a.id) <>
      (SELECT coalesce(sum(amount), 0) FROM fn_advance_inflows(a.id))
    - (SELECT coalesce(sum(amount), 0) FROM fn_advance_items(a.id));
```

Có dòng nghĩa là tài khoản đó có bút toán không đi qua `transactions` / `OPENING`: dừng lại và điều tra.

## Feature 012: hoàn tác điều chỉnh kỳ trước

Chạy **sau** `011_advance_allocations.sql`. Script chạy lại được, không chuyển đổi dữ liệu.

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/012_adjustment_undo.sql
```

Script tạo hàm `fn_live_adjustment_entry` và thủ tục `sp_undo_adjustment`, và định nghĩa lại
`fn_advance_current_item` (011) để ưu tiên giao dịch còn ACTIVE trong chuỗi điều chỉnh. **Nếu chạy lại
`011_advance_allocations.sql` thì phải chạy lại cả file này.**

Hoàn tác chỉ ghi thêm bút toán: giao dịch thay thế (nếu còn) được hủy bằng REVERSAL, giao dịch gốc được
ghi lại bằng bút toán `ADJUSTMENT` không đảo (`reverses_entry_id` NULL, `adjusts_transaction_id` =
`transaction_id`) vào cùng tháng của bút toán điều chỉnh, rồi trở lại ACTIVE. "Điều chỉnh kỳ trước" của tháng
đó về lại như trước khi điều chỉnh; bản chốt tháng cũ không đổi. Tháng ghi điều chỉnh (và tháng của giao dịch
thay thế) phải đang mở.

## Feature 013: khoản nợ bắt đầu từ 0 đồng

Chạy **sau** `012_adjustment_undo.sql`. Chạy lại được.

```bash
PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/013_liability_zero_start.sql
```

Cho phép tạo khoản nợ 0 đồng (ví dụ "Shopee trả sau") rồi gắn đơn hàng sau. Định nghĩa lại
`fn_refresh_liability` và `sp_create_liability` (003): `PAID_OFF` chỉ khi **đã từng có nợ** (số gốc > 0) và
còn lại 0; số gốc 0 là `ACTIVE`, nên khoản mới tạo chọn được làm đích tự gắn đơn từ Gmail. Script cũng đưa các
khoản nợ có số gốc 0 đang bị ghi `PAID_OFF` về `ACTIVE`. **Nếu chạy lại `003_liability_ledger.sql` thì phải chạy lại
cả file này.**
