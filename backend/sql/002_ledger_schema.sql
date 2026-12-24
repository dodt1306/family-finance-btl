/* =====================================================================
   002 - Insert-only ledger (sổ cái chỉ ghi thêm)
   Spec: specs/002-insert-only-ledger

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/002_ledger_schema.sql

   Thứ tự: schema gốc (finance1.sql) -> file này -> 002_ledger_migration.sql
   Script có thể chạy lại (idempotent) trên cùng một DB.
   ===================================================================== */

/* ---------------------------------------------------------------------
   0. Ràng buộc cũ cần nới
   --------------------------------------------------------------------- */
ALTER TABLE accounts DROP CONSTRAINT IF EXISTS accounts_type_check;
ALTER TABLE accounts ADD CONSTRAINT accounts_type_check
    CHECK (type IN ('CASH', 'BANK', 'SAVINGS', 'FUND', 'ADVANCE', 'SALARY'));

ALTER TABLE transactions DROP CONSTRAINT IF EXISTS transactions_source_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_source_check
    CHECK (source IN ('MANUAL', 'RECURRING', 'MIGRATION', 'ADJUSTMENT'));

/* ---------------------------------------------------------------------
   T008. transactions = bản chiếu trạng thái hiện tại của giao dịch logic
   --------------------------------------------------------------------- */
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS status     text        NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS version    int4        NOT NULL DEFAULT 1;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS voided_at  timestamptz;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS voided_by  uuid;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS created_by uuid;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS updated_by uuid;
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS created_at timestamptz DEFAULT now();
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS updated_at timestamptz;

ALTER TABLE transactions DROP CONSTRAINT IF EXISTS transactions_status_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_status_check CHECK (status IN ('ACTIVE', 'VOIDED'));

-- US4 / research R11: giao dịch thay thế sinh từ điều chỉnh kỳ đã khóa trỏ về giao dịch gốc.
ALTER TABLE transactions ADD COLUMN IF NOT EXISTS adjusts_transaction_id uuid REFERENCES transactions (id);

-- Unique cũ (chỉ khai báo ở JPA) được thay bằng partial unique index trên giao dịch ACTIVE.
ALTER TABLE transactions DROP CONSTRAINT IF EXISTS uk_tx_recurring_month;
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM transactions
        WHERE status = 'ACTIVE' AND recurring_item_id IS NOT NULL
        GROUP BY recurring_item_id, closing_month HAVING count(*) > 1
    ) THEN
        RAISE WARNING 'Có giao dịch định kỳ trùng (recurring_item_id, closing_month); CHƯA tạo uq_tx_recurring_active. Hủy bản trùng rồi chạy lại script.';
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_tx_recurring_active
            ON transactions (recurring_item_id, closing_month)
            WHERE status = 'ACTIVE' AND recurring_item_id IS NOT NULL;
    END IF;
END $$;

/* ---------------------------------------------------------------------
   T004. ledger_entries - bút toán bất biến
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS ledger_entries (
    id                     uuid        PRIMARY KEY,
    family_id              uuid        NOT NULL REFERENCES families (id),
    transaction_id         uuid        REFERENCES transactions (id),
    transaction_version    int4,
    kind                   text        NOT NULL,
    reverses_entry_id      uuid        REFERENCES ledger_entries (id),
    adjusts_transaction_id uuid        REFERENCES transactions (id),
    type                   text        NOT NULL,
    date                   date        NOT NULL,
    closing_month          text        NOT NULL,
    amount                 int8        NOT NULL,
    account_from           uuid        REFERENCES accounts (id),
    account_to             uuid        REFERENCES accounts (id),
    fund_id                uuid,
    liability_id           uuid,
    recurring_item_id      uuid,
    owner_type             text,
    source                 text        NOT NULL,
    note                   text,
    reason                 text,
    idempotency_key        text,
    created_by             uuid,
    created_at             timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_le_kind   CHECK (kind IN ('ORIGINAL', 'REVERSAL', 'REPLACEMENT', 'ADJUSTMENT', 'OPENING')),
    CONSTRAINT ck_le_type   CHECK (type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'OPENING')),
    CONSTRAINT ck_le_amount CHECK (amount > 0),
    CONSTRAINT ck_le_month  CHECK (closing_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    -- transaction_id NOT NULL trừ khi kind=OPENING
    CONSTRAINT ck_le_tx     CHECK (kind = 'OPENING' OR transaction_id IS NOT NULL),
    -- một entry chỉ bị đảo một lần (dù bằng REVERSAL hay ADJUSTMENT đảo)
    CONSTRAINT uq_le_reverses UNIQUE (reverses_entry_id)
);

-- Chiều bút toán (research R11), khai báo bằng ALTER để DB đã chạy bản script trước cũng được cập nhật:
--   reverses_entry_id bắt buộc khi REVERSAL; có giá trị ở ADJUSTMENT đảo, null ở ADJUSTMENT thay thế;
--   null với mọi kind khác. adjusts_transaction_id bắt buộc khi ADJUSTMENT.
ALTER TABLE ledger_entries DROP CONSTRAINT IF EXISTS ck_le_rev;
ALTER TABLE ledger_entries ADD CONSTRAINT ck_le_rev CHECK (
    CASE kind
        WHEN 'REVERSAL'   THEN reverses_entry_id IS NOT NULL
        WHEN 'ADJUSTMENT' THEN true
        ELSE reverses_entry_id IS NULL
    END);
ALTER TABLE ledger_entries DROP CONSTRAINT IF EXISTS ck_le_adj;
ALTER TABLE ledger_entries ADD CONSTRAINT ck_le_adj CHECK (kind <> 'ADJUSTMENT' OR adjusts_transaction_id IS NOT NULL);

CREATE UNIQUE INDEX IF NOT EXISTS uq_le_idempotency
    ON ledger_entries (family_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_le_transaction  ON ledger_entries (transaction_id, created_at);
CREATE INDEX IF NOT EXISTS idx_le_family_month ON ledger_entries (family_id, closing_month);

/* ---------------------------------------------------------------------
   T005. ledger_lines - dòng ghi sổ theo tài khoản (bất biến)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS ledger_lines (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    entry_id      uuid NOT NULL REFERENCES ledger_entries (id),
    family_id     uuid NOT NULL,
    account_id    uuid NOT NULL REFERENCES accounts (id),
    closing_month text NOT NULL,
    amount        int8 NOT NULL,
    CONSTRAINT ck_ll_amount CHECK (amount <> 0)
);
CREATE INDEX IF NOT EXISTS idx_ll_account_month ON ledger_lines (account_id, closing_month);
CREATE INDEX IF NOT EXISTS idx_ll_family_month  ON ledger_lines (family_id, closing_month);
CREATE INDEX IF NOT EXISTS idx_ll_entry         ON ledger_lines (entry_id);

/* ---------------------------------------------------------------------
   T006. accounting_periods - kỳ tháng
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS accounting_periods (
    family_id  uuid        NOT NULL REFERENCES families (id),
    month      text        NOT NULL,
    status     text        NOT NULL DEFAULT 'OPEN',
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (family_id, month),
    CONSTRAINT ck_ap_status CHECK (status IN ('OPEN', 'CLOSED'))
);

/* ---------------------------------------------------------------------
   T009. monthly_closing - bản chốt (mở rộng)
   --------------------------------------------------------------------- */
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS status            text NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS carry_in          int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS total_income      int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS total_expense     int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS total_allocation  int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS total_withdrawal  int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS adjustment_net    int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS result            int8 NOT NULL DEFAULT 0;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS closed_by         uuid;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS closed_at         timestamptz;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS superseded_by     uuid;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS superseded_at     timestamptz;
ALTER TABLE monthly_closing ADD COLUMN IF NOT EXISTS superseded_reason text;

ALTER TABLE monthly_closing DROP CONSTRAINT IF EXISTS monthly_closing_status_check;
ALTER TABLE monthly_closing ADD CONSTRAINT monthly_closing_status_check CHECK (status IN ('ACTIVE', 'SUPERSEDED'));

-- Unique cũ (family_id, month) chặn việc mở lại rồi chốt lại -> thay bằng partial unique trên bản ACTIVE.
ALTER TABLE monthly_closing DROP CONSTRAINT IF EXISTS uk_closing;
CREATE UNIQUE INDEX IF NOT EXISTS uq_closing_active
    ON monthly_closing (family_id, month) WHERE status = 'ACTIVE';

/* ---------------------------------------------------------------------
   T007. monthly_closing_balances - số dư tài khoản theo bản chốt (bất biến)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS monthly_closing_balances (
    closing_id      uuid NOT NULL REFERENCES monthly_closing (id),
    account_id      uuid NOT NULL REFERENCES accounts (id),
    opening_balance int8 NOT NULL,
    total_increase  int8 NOT NULL,
    total_decrease  int8 NOT NULL,
    closing_balance int8 NOT NULL,
    PRIMARY KEY (closing_id, account_id)
);

/* ---------------------------------------------------------------------
   T010. Trigger bất biến
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION trg_ledger_immutable() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'P0001',
        MESSAGE = 'LEDGER_IMMUTABLE: Bảng ' || TG_TABLE_NAME || ' chỉ cho phép thêm mới (' || TG_OP || ' bị chặn)';
END;
$$;

DROP TRIGGER IF EXISTS tg_ledger_entries_immutable ON ledger_entries;
CREATE TRIGGER tg_ledger_entries_immutable BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

DROP TRIGGER IF EXISTS tg_ledger_lines_immutable ON ledger_lines;
CREATE TRIGGER tg_ledger_lines_immutable BEFORE UPDATE OR DELETE ON ledger_lines
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

DROP TRIGGER IF EXISTS tg_closing_balances_immutable ON monthly_closing_balances;
CREATE TRIGGER tg_closing_balances_immutable BEFORE UPDATE OR DELETE ON monthly_closing_balances
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

-- monthly_closing: chỉ cho chuyển ACTIVE -> SUPERSEDED (đổi status, closed, superseded_*); chặn DELETE.
CREATE OR REPLACE FUNCTION trg_monthly_closing_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'LEDGER_IMMUTABLE: Không được xóa bản chốt tháng';
    END IF;
    IF OLD.status = 'ACTIVE' AND NEW.status = 'SUPERSEDED'
       AND NEW.id = OLD.id AND NEW.family_id = OLD.family_id AND NEW.month = OLD.month
       AND NEW.carry_over_to_next = OLD.carry_over_to_next AND NEW.carry_in = OLD.carry_in
       AND NEW.total_income = OLD.total_income AND NEW.total_expense = OLD.total_expense
       AND NEW.total_allocation = OLD.total_allocation AND NEW.total_withdrawal = OLD.total_withdrawal
       AND NEW.adjustment_net = OLD.adjustment_net AND NEW.result = OLD.result
       AND NEW.closed_by IS NOT DISTINCT FROM OLD.closed_by
       AND NEW.closed_at IS NOT DISTINCT FROM OLD.closed_at THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION USING ERRCODE = 'P0001',
        MESSAGE = 'LEDGER_IMMUTABLE: Bản chốt tháng chỉ được chuyển sang SUPERSEDED khi mở lại';
END;
$$;

DROP TRIGGER IF EXISTS tg_monthly_closing_guard ON monthly_closing;
CREATE TRIGGER tg_monthly_closing_guard BEFORE UPDATE OR DELETE ON monthly_closing
    FOR EACH ROW EXECUTE FUNCTION trg_monthly_closing_guard();

/* ---------------------------------------------------------------------
   T092. accounts.balance chỉ là cache của sổ cái (FR-008): chặn mọi UPDATE làm đổi số dư,
   trừ khi đi từ fn_post_entry (cờ finance.ledger_posting, chỉ bật trong câu UPDATE đó).
   Sửa sai số dư phải đi qua giao dịch / điều chỉnh, không sửa tay cột này.
   Không chặn INSERT để vẫn khôi phục được bản sao lưu (pg_dump/pg_restore).
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION trg_accounts_balance_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.balance IS DISTINCT FROM OLD.balance
       AND coalesce(current_setting('finance.ledger_posting', true), 'off') <> 'on' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001',
            MESSAGE = 'BALANCE_READONLY: Số dư tài khoản được tính từ sổ cái, không sửa trực tiếp. '
                   || 'Hãy ghi giao dịch hoặc điều chỉnh để thay đổi số dư.';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_accounts_balance_guard ON accounts;
CREATE TRIGGER tg_accounts_balance_guard BEFORE UPDATE OF balance ON accounts
    FOR EACH ROW EXECUTE FUNCTION trg_accounts_balance_guard();

/* ---------------------------------------------------------------------
   T011. Nhóm tài khoản
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_account_group(p_type text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE
        WHEN p_type IN ('SALARY', 'CASH', 'BANK') THEN 'SPENDABLE'
        WHEN p_type IN ('SAVINGS', 'FUND')        THEN 'RESERVE'
        WHEN p_type = 'ADVANCE'                    THEN 'ADVANCE'
        ELSE 'SPENDABLE'
    END;
$$;

/* ---------------------------------------------------------------------
   T012. Tiện ích: ném lỗi có mã, đảm bảo + khóa kỳ
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_raise(p_code text, p_msg text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = p_code || ': ' || p_msg;
END;
$$;

CREATE OR REPLACE FUNCTION fn_assert_month(p_month text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF p_month IS NULL OR p_month !~ '^[0-9]{4}-(0[1-9]|1[0-2])$' THEN
        PERFORM fn_raise('MONTH_INVALID', format('Tháng hạch toán không hợp lệ: %s', p_month));
    END IF;
END;
$$;

CREATE OR REPLACE FUNCTION fn_prev_month(p_month text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$
    SELECT to_char(to_date(p_month || '-01', 'YYYY-MM-DD') - interval '1 month', 'YYYY-MM');
$$;

/* ---------------------------------------------------------------------
   Khóa kỳ (spec FR-016, research R5): một tháng bị khóa nếu nó <= tháng CLOSED
   muộn nhất của gia đình, kể cả tháng chưa từng có hàng accounting_periods.
   Chỉ đọc: dùng chung cho SP ghi, xem trước chốt tháng và periodStatus của API.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_latest_closed_month(p_family uuid) RETURNS text
LANGUAGE sql STABLE AS $$
    SELECT max(month) FROM accounting_periods WHERE family_id = p_family AND status = 'CLOSED';
$$;

CREATE OR REPLACE FUNCTION fn_period_locked(p_family uuid, p_month text) RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT coalesce(p_month <= fn_latest_closed_month(p_family), false);
$$;

-- Khóa tư vấn cấp gia đình: ghi giao dịch lấy dạng chia sẻ, chốt / mở lại tháng lấy dạng độc quyền,
-- để kiểm tra "tháng chốt muộn nhất" không chạy chồng với việc chốt một tháng khác.
CREATE OR REPLACE FUNCTION fn_lock_family(p_family uuid, p_exclusive boolean) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF p_exclusive THEN
        PERFORM pg_advisory_xact_lock(hashtextextended('family:' || p_family::text, 0));
    ELSE
        PERFORM pg_advisory_xact_lock_shared(hashtextextended('family:' || p_family::text, 0));
    END IF;
END;
$$;

-- Tạo kỳ OPEN nếu chưa có, khóa FOR SHARE (ghi giao dịch) hoặc FOR UPDATE (chốt/mở lại), trả status.
CREATE OR REPLACE FUNCTION fn_ensure_period(p_family uuid, p_month text, p_lock text) RETURNS text
LANGUAGE plpgsql AS $$
DECLARE
    v_status text;
BEGIN
    PERFORM fn_assert_month(p_month);

    INSERT INTO accounting_periods (family_id, month, status, updated_at)
    VALUES (p_family, p_month, 'OPEN', now())
    ON CONFLICT (family_id, month) DO NOTHING;

    IF p_lock = 'UPDATE' THEN
        SELECT status INTO v_status FROM accounting_periods
        WHERE family_id = p_family AND month = p_month FOR UPDATE;
    ELSE
        SELECT status INTO v_status FROM accounting_periods
        WHERE family_id = p_family AND month = p_month FOR SHARE;
    END IF;
    RETURN v_status;
END;
$$;

-- Ghi giao dịch vào một tháng: tháng phải đang mở. Kiểm tra khóa TRƯỚC khi tạo hàng kỳ,
-- nên không bao giờ tạo hàng OPEN cho tháng đã khóa (ví dụ tháng trước dữ liệu đầu tiên).
CREATE OR REPLACE FUNCTION fn_assert_period_open(p_family uuid, p_month text) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_locked boolean;
BEGIN
    PERFORM fn_assert_month(p_month);
    -- Hai bước tách rời (không dùng OR): SQL không bảo đảm thứ tự đánh giá, mà fn_ensure_period có ghi.
    v_locked := fn_period_locked(p_family, p_month);
    IF NOT v_locked THEN
        v_locked := fn_ensure_period(p_family, p_month, 'SHARE') = 'CLOSED';
    END IF;
    IF v_locked THEN
        PERFORM fn_raise('PERIOD_CLOSED',
            format('Tháng %s đã khóa (tháng chốt muộn nhất: %s); hãy dùng chức năng điều chỉnh',
                   p_month, fn_latest_closed_month(p_family)));
    END IF;
END;
$$;

/* ---------------------------------------------------------------------
   T013. Ghi một bút toán + các dòng, cập nhật số dư cache
   Quy tắc dòng:
     INCOME   : +a account_to
     EXPENSE  : -a account_from
     TRANSFER : -a account_from, +a account_to (tổng = 0)
     Đảo (REVERSAL, hoặc ADJUSTMENT có p_reverses - research R11): các dòng của entry bị đảo, đổi dấu
     OPENING  : +a account_to hoặc -a account_from
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_post_entry(
    p_family uuid, p_tx uuid, p_tx_version int, p_kind text, p_reverses uuid, p_adjusts uuid,
    p_type text, p_date date, p_month text, p_amount bigint,
    p_from uuid, p_to uuid, p_fund uuid, p_liability uuid, p_recurring uuid,
    p_owner text, p_source text, p_note text, p_reason text, p_idem text, p_actor uuid,
    p_update_balance boolean DEFAULT true
) RETURNS uuid
LANGUAGE plpgsql AS $$
DECLARE
    v_id uuid := gen_random_uuid();
BEGIN
    INSERT INTO ledger_entries (
        id, family_id, transaction_id, transaction_version, kind, reverses_entry_id, adjusts_transaction_id,
        type, date, closing_month, amount, account_from, account_to, fund_id, liability_id, recurring_item_id,
        owner_type, source, note, reason, idempotency_key, created_by
    ) VALUES (
        v_id, p_family, p_tx, p_tx_version, p_kind, p_reverses, p_adjusts,
        p_type, p_date, p_month, p_amount, p_from, p_to, p_fund, p_liability, p_recurring,
        p_owner, p_source, p_note, p_reason, p_idem, p_actor
    );

    IF p_reverses IS NOT NULL THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        SELECT v_id, p_family, l.account_id, p_month, -l.amount
        FROM ledger_lines l WHERE l.entry_id = p_reverses;
    ELSIF p_type = 'INCOME' OR (p_kind = 'OPENING' AND p_to IS NOT NULL) THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_to, p_month, p_amount);
    ELSIF p_type = 'EXPENSE' OR (p_kind = 'OPENING' AND p_from IS NOT NULL) THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_from, p_month, -p_amount);
    ELSIF p_type = 'TRANSFER' THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_from, p_month, -p_amount),
               (v_id, p_family, p_to,   p_month,  p_amount);
    ELSE
        PERFORM fn_raise('TYPE_INVALID', format('Không sinh được dòng ghi sổ cho %s/%s', p_kind, p_type));
    END IF;

    IF p_update_balance THEN
        -- Khóa theo thứ tự id để tránh deadlock rồi cập nhật cache số dư.
        PERFORM 1 FROM accounts a
        WHERE a.id IN (SELECT account_id FROM ledger_lines WHERE entry_id = v_id)
        ORDER BY a.id FOR UPDATE;

        -- Mở chốt tg_accounts_balance_guard chỉ cho đúng câu UPDATE này (FR-008).
        PERFORM set_config('finance.ledger_posting', 'on', true);
        UPDATE accounts a SET balance = a.balance + s.delta
        FROM (SELECT account_id, sum(amount) AS delta FROM ledger_lines
              WHERE entry_id = v_id GROUP BY account_id) s
        WHERE a.id = s.account_id;
        PERFORM set_config('finance.ledger_posting', 'off', true);
    END IF;

    RETURN v_id;
END;
$$;

-- Số dư một tài khoản theo sổ cái (nguồn sự thật, FR-008): tổng mọi dòng ghi sổ.
CREATE OR REPLACE FUNCTION fn_ledger_balance(p_account uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT coalesce(sum(amount), 0)::bigint FROM ledger_lines WHERE account_id = p_account;
$$;

-- Từ chối khi một thao tác làm GIẢM số dư của tài khoản không phải ADVANCE xuống < 0.
-- Số dư sau thao tác tính từ sổ cái (T093), không đọc cache accounts.balance; dòng accounts
-- đã bị khóa FOR UPDATE trong fn_post_entry nên các lần ghi đồng thời vẫn chạy lần lượt.
CREATE OR REPLACE FUNCTION fn_check_negative(p_entries uuid[]) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT a.name, fn_ledger_balance(a.id) AS ledger_balance
        FROM (SELECT account_id, sum(amount) AS net FROM ledger_lines
              WHERE entry_id = ANY (p_entries) GROUP BY account_id) n
        JOIN accounts a ON a.id = n.account_id
        WHERE n.net < 0 AND fn_account_group(a.type) <> 'ADVANCE'
          AND fn_ledger_balance(a.id) < 0
    LOOP
        PERFORM fn_raise('NEGATIVE_BALANCE',
            format('Tài khoản "%s" sẽ bị âm (%s). Chỉ tài khoản ứng trước được phép âm.', r.name, r.ledger_balance));
    END LOOP;
END;
$$;

-- Entry đang hiệu lực (chưa bị đảo) của một giao dịch logic. Gồm cả ADJUSTMENT thay thế
-- (giao dịch thay thế sinh từ điều chỉnh vẫn sửa / hủy được khi tháng của nó còn mở).
CREATE OR REPLACE FUNCTION fn_effective_entry(p_tx uuid) RETURNS uuid
LANGUAGE sql STABLE AS $$
    SELECT e.id FROM ledger_entries e
    WHERE e.transaction_id = p_tx
      AND e.kind IN ('ORIGINAL', 'REPLACEMENT', 'ADJUSTMENT')
      AND e.reverses_entry_id IS NULL
      AND NOT EXISTS (SELECT 1 FROM ledger_entries r WHERE r.reverses_entry_id = e.id)
    ORDER BY e.transaction_version DESC, e.created_at DESC
    LIMIT 1;
$$;

/* ---------------------------------------------------------------------
   Chuẩn hóa + kiểm tra tài khoản theo loại giao dịch (dùng chung cho ghi thường và điều chỉnh).
   Khoản chi luôn bỏ account_to (spec FR-012); chỉ chuyển khoản nguồn = đích mới bị từ chối.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_resolve_accounts(
    p_family uuid, p_type text, p_amount bigint, p_from uuid, p_to uuid, p_fund uuid,
    OUT o_from uuid, OUT o_to uuid
)
LANGUAGE plpgsql AS $$
DECLARE
    v_fund_acc uuid;
    v_bad      int;
BEGIN
    o_from := p_from;
    o_to := p_to;

    IF p_fund IS NOT NULL THEN
        SELECT account_id INTO v_fund_acc FROM funds WHERE id = p_fund AND family_id = p_family;
        IF v_fund_acc IS NULL THEN
            PERFORM fn_raise('ACCOUNT_REQUIRED', format('Quỹ %s không tồn tại hoặc không có tài khoản', p_fund));
        END IF;
        IF p_type = 'EXPENSE' THEN
            o_from := coalesce(p_from, v_fund_acc);   -- chi từ quỹ
        ELSE
            o_to := v_fund_acc;                       -- nạp vào quỹ
        END IF;
    END IF;

    IF p_type = 'INCOME' THEN
        o_from := NULL;
    ELSIF p_type = 'EXPENSE' THEN
        o_to := NULL;
    END IF;

    IF p_amount IS NULL OR p_amount <= 0 THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Số tiền phải > 0');
    END IF;

    IF p_type = 'INCOME' THEN
        IF o_to IS NULL THEN PERFORM fn_raise('ACCOUNT_REQUIRED', 'Khoản thu phải có tài khoản nhận'); END IF;
    ELSIF p_type = 'EXPENSE' THEN
        IF o_from IS NULL THEN PERFORM fn_raise('ACCOUNT_REQUIRED', 'Khoản chi phải có tài khoản nguồn'); END IF;
    ELSIF p_type = 'TRANSFER' THEN
        IF o_from IS NULL OR o_to IS NULL THEN
            PERFORM fn_raise('ACCOUNT_REQUIRED', 'Chuyển khoản phải có tài khoản nguồn và đích');
        END IF;
        IF o_from = o_to THEN
            PERFORM fn_raise('SAME_ACCOUNT', 'Tài khoản nguồn và đích trùng nhau');
        END IF;
    ELSE
        PERFORM fn_raise('TYPE_INVALID', format('Loại giao dịch không hợp lệ: %s', p_type));
    END IF;

    SELECT count(*) INTO v_bad FROM accounts
    WHERE id IN (o_from, o_to) AND family_id <> p_family;
    IF v_bad > 0 OR (o_from IS NOT NULL AND NOT EXISTS (SELECT 1 FROM accounts WHERE id = o_from))
                 OR (o_to   IS NOT NULL AND NOT EXISTS (SELECT 1 FROM accounts WHERE id = o_to)) THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Tài khoản không thuộc gia đình hiện tại');
    END IF;
END;
$$;

/* ---------------------------------------------------------------------
   T056. Điều chỉnh giao dịch thuộc kỳ đã khóa (US4, research R11)
     - ADJUSTMENT đảo: reverses_entry_id = entry hiệu lực của giao dịch gốc, ghi vào tháng đang mở;
       giao dịch gốc -> VOIDED.
     - ADJUSTMENT thay thế (khi có p_amount): giao dịch logic mới p_new_id, source ADJUSTMENT,
       adjusts_transaction_id = gốc.
     - Kiểm tra số dư âm: chỉ đảo = như hủy (không kiểm); có thay thế = như sửa (spec FR-012).
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_adjust_transaction(
    p_new_id uuid, p_target uuid, p_family uuid, p_type text, p_amount bigint, p_from uuid, p_to uuid,
    p_note text, p_date date, p_month text, p_owner text, p_fund uuid, p_liability uuid,
    p_actor uuid, p_idem text, p_expected_version int, p_reason text
) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_orig            transactions%ROWTYPE;
    v_last            uuid;
    v_rev             uuid;
    v_new             uuid;
    v_from            uuid;
    v_to              uuid;
    v_date            date := coalesce(p_date, current_date);
    v_has_replacement boolean := p_amount IS NOT NULL;
BEGIN
    IF p_reason IS NULL OR btrim(p_reason) = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Điều chỉnh phải có lý do');
    END IF;
    PERFORM fn_assert_month(p_month);

    SELECT * INTO v_orig FROM transactions WHERE id = p_target FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_target));
    END IF;
    IF v_orig.family_id <> p_family THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;
    IF v_orig.status = 'VOIDED' THEN
        PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
    END IF;
    IF p_expected_version IS NOT NULL AND p_expected_version <> v_orig.version THEN
        PERFORM fn_raise('TX_VERSION_CONFLICT', 'Giao dịch đã bị thay đổi. Hãy tải lại.');
    END IF;
    IF NOT fn_period_locked(p_family, v_orig.closing_month) THEN
        PERFORM fn_raise('ADJUST_TARGET_OPEN',
            format('Tháng %s chưa chốt; hãy sửa hoặc xóa giao dịch trực tiếp', v_orig.closing_month));
    END IF;
    PERFORM fn_assert_period_open(p_family, p_month);

    IF v_has_replacement THEN
        IF EXISTS (SELECT 1 FROM transactions WHERE id = p_new_id) THEN
            PERFORM fn_raise('TX_ID_CONFLICT', 'Mã giao dịch thay thế đã tồn tại');
        END IF;
        SELECT r.o_from, r.o_to INTO v_from, v_to
        FROM fn_resolve_accounts(p_family, p_type, p_amount, p_from, p_to, p_fund) r;
    END IF;

    v_last := fn_effective_entry(p_target);
    IF v_last IS NULL THEN
        PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
    END IF;

    v_rev := fn_post_entry(p_family, p_target, v_orig.version + 1, 'ADJUSTMENT', v_last, p_target,
                           v_orig.type, v_date, p_month, v_orig.amount,
                           v_orig.account_from, v_orig.account_to, v_orig.fund_id, v_orig.liability_id,
                           v_orig.recurring_item_id, v_orig.owner_type, 'ADJUSTMENT', v_orig.note, p_reason,
                           CASE WHEN v_has_replacement THEN NULL ELSE p_idem END, p_actor);

    UPDATE transactions SET
        status = 'VOIDED', version = v_orig.version + 1,
        voided_at = now(), voided_by = p_actor, updated_by = p_actor, updated_at = now()
    WHERE id = p_target;

    IF v_has_replacement THEN
        INSERT INTO transactions (
            id, family_id, date, closing_month, type, amount, account_from, account_to, owner_type,
            fund_id, liability_id, source, recurring_item_id, note,
            status, version, created_by, created_at, updated_by, updated_at, adjusts_transaction_id
        ) VALUES (
            p_new_id, p_family, v_date, p_month, p_type, p_amount, v_from, v_to, coalesce(p_owner, v_orig.owner_type),
            p_fund, p_liability, 'ADJUSTMENT', NULL, p_note,
            'ACTIVE', 1, p_actor, now(), p_actor, now(), p_target
        );

        v_new := fn_post_entry(p_family, p_new_id, 1, 'ADJUSTMENT', NULL, p_target,
                               p_type, v_date, p_month, p_amount,
                               v_from, v_to, p_fund, p_liability, NULL,
                               coalesce(p_owner, v_orig.owner_type), 'ADJUSTMENT', p_note, p_reason, p_idem, p_actor);

        PERFORM fn_check_negative(ARRAY[v_rev, v_new]);
    END IF;
END;
$$;

/* ---------------------------------------------------------------------
   T022. sp_save_transaction - tạo (ORIGINAL), sửa (REVERSAL + REPLACEMENT)
   hoặc điều chỉnh kỳ đã khóa (p_adjusts_transaction_id, xem fn_adjust_transaction).
   14 tham số cũ giữ nguyên thứ tự; tham số mới có default.
   --------------------------------------------------------------------- */
DROP PROCEDURE IF EXISTS sp_save_transaction(uuid, varchar, int8, uuid, uuid, text, date, varchar, varchar, uuid, text, uuid, uuid, uuid);
DROP PROCEDURE IF EXISTS sp_save_transaction(uuid, varchar, int8, uuid, uuid, text, date, varchar, varchar, uuid, text, uuid, uuid, uuid, uuid, text, int4, uuid, text);

CREATE PROCEDURE sp_save_transaction(
    p_id uuid, p_type varchar, p_amount int8, p_account_from uuid, p_account_to uuid, p_note text,
    p_date date, p_closing_month varchar, p_source varchar, p_family_id uuid, p_owner_type text,
    p_fund_id uuid DEFAULT NULL, p_liability_id uuid DEFAULT NULL, p_recurring_item_id uuid DEFAULT NULL,
    p_actor uuid DEFAULT NULL, p_idempotency_key text DEFAULT NULL, p_expected_version int4 DEFAULT NULL,
    p_adjusts_transaction_id uuid DEFAULT NULL, p_reason text DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_from     uuid;
    v_to       uuid;
    v_tx       transactions%ROWTYPE;
    v_exists   boolean;
    v_last     uuid;
    v_rev      uuid;
    v_new      uuid;
    v_entries  uuid[];
    v_source   text;
BEGIN
    IF p_family_id IS NULL THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Thiếu gia đình của giao dịch');
    END IF;

    /* 0. Khóa family dạng chia sẻ: không chạy chồng với chốt / mở lại tháng (research R5) */
    PERFORM fn_lock_family(p_family_id, false);

    /* 1. Chống ghi trùng */
    IF p_idempotency_key IS NOT NULL AND EXISTS (
        SELECT 1 FROM ledger_entries WHERE family_id = p_family_id AND idempotency_key = p_idempotency_key
    ) THEN
        RETURN;
    END IF;

    /* Điều chỉnh giao dịch thuộc kỳ đã khóa (US4) */
    IF p_adjusts_transaction_id IS NOT NULL THEN
        PERFORM fn_adjust_transaction(
            p_id, p_adjusts_transaction_id, p_family_id, p_type, p_amount, p_account_from, p_account_to,
            p_note, p_date, p_closing_month, p_owner_type, p_fund_id, p_liability_id,
            p_actor, p_idempotency_key, p_expected_version, p_reason);
        RETURN;
    END IF;

    /* 2-3. Chuẩn hóa + kiểm tra */
    PERFORM fn_assert_month(p_closing_month);
    SELECT r.o_from, r.o_to INTO v_from, v_to
    FROM fn_resolve_accounts(p_family_id, p_type, p_amount, p_account_from, p_account_to, p_fund_id) r;

    /* 4. Tạo mới hoặc sửa */
    SELECT * INTO v_tx FROM transactions WHERE id = p_id FOR UPDATE;
    v_exists := FOUND;

    IF NOT v_exists THEN
        PERFORM fn_assert_period_open(p_family_id, p_closing_month);

        INSERT INTO transactions (
            id, family_id, date, closing_month, type, amount, account_from, account_to, owner_type,
            fund_id, liability_id, source, recurring_item_id, note,
            status, version, created_by, created_at, updated_by, updated_at
        ) VALUES (
            p_id, p_family_id, p_date, p_closing_month, p_type, p_amount, v_from, v_to, p_owner_type,
            p_fund_id, p_liability_id, p_source, p_recurring_item_id, p_note,
            'ACTIVE', 1, p_actor, now(), p_actor, now()
        );

        v_new := fn_post_entry(p_family_id, p_id, 1, 'ORIGINAL', NULL, NULL,
                               p_type, p_date, p_closing_month, p_amount,
                               v_from, v_to, p_fund_id, p_liability_id, p_recurring_item_id,
                               p_owner_type, p_source, p_note, p_reason, p_idempotency_key, p_actor);
        v_entries := ARRAY[v_new];
    ELSE
        IF v_tx.family_id <> p_family_id THEN
            PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
        END IF;
        IF v_tx.status = 'VOIDED' THEN
            PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
        END IF;
        IF p_expected_version IS NOT NULL AND p_expected_version <> v_tx.version THEN
            PERFORM fn_raise('TX_VERSION_CONFLICT',
                format('Giao dịch đã bị thay đổi (phiên bản %s, bạn đang sửa %s). Hãy tải lại.', v_tx.version, p_expected_version));
        END IF;

        -- Tháng cũ và tháng mới đều phải đang mở; khóa kỳ theo thứ tự tháng để tránh deadlock.
        PERFORM fn_assert_period_open(p_family_id, least(v_tx.closing_month, p_closing_month));
        PERFORM fn_assert_period_open(p_family_id, greatest(v_tx.closing_month, p_closing_month));

        v_last := fn_effective_entry(p_id);
        IF v_last IS NULL THEN
            PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
        END IF;

        -- Giao dịch thay thế sinh từ điều chỉnh giữ nguồn ADJUSTMENT và liên kết gốc khi bị sửa,
        -- để các bút toán của nó vẫn được tính vào "điều chỉnh kỳ trước" (research R11).
        v_source := CASE WHEN v_tx.adjusts_transaction_id IS NOT NULL THEN v_tx.source ELSE p_source END;

        v_rev := fn_post_entry(p_family_id, p_id, v_tx.version + 1, 'REVERSAL', v_last, v_tx.adjusts_transaction_id,
                               v_tx.type, v_tx.date, v_tx.closing_month, v_tx.amount,
                               v_tx.account_from, v_tx.account_to, v_tx.fund_id, v_tx.liability_id, v_tx.recurring_item_id,
                               v_tx.owner_type, v_tx.source, v_tx.note, p_reason, NULL, p_actor);

        v_new := fn_post_entry(p_family_id, p_id, v_tx.version + 1, 'REPLACEMENT', NULL, v_tx.adjusts_transaction_id,
                               p_type, p_date, p_closing_month, p_amount,
                               v_from, v_to, p_fund_id, p_liability_id, p_recurring_item_id,
                               p_owner_type, v_source, p_note, p_reason, p_idempotency_key, p_actor);

        UPDATE transactions SET
            type = p_type, amount = p_amount, account_from = v_from, account_to = v_to,
            note = p_note, date = p_date, closing_month = p_closing_month, source = v_source,
            owner_type = p_owner_type, fund_id = p_fund_id, liability_id = p_liability_id,
            recurring_item_id = p_recurring_item_id,
            version = v_tx.version + 1, updated_by = p_actor, updated_at = now()
        WHERE id = p_id;

        v_entries := ARRAY[v_rev, v_new];
    END IF;

    PERFORM fn_check_negative(v_entries);
END;
$$;

/* ---------------------------------------------------------------------
   T023. sp_delete_transaction - hủy = REVERSAL + status VOIDED (không DELETE)
   --------------------------------------------------------------------- */
DROP PROCEDURE IF EXISTS sp_delete_transaction(uuid);
DROP PROCEDURE IF EXISTS sp_delete_transaction(uuid, uuid, int4, text, uuid);

CREATE PROCEDURE sp_delete_transaction(
    p_id uuid, p_actor uuid DEFAULT NULL, p_expected_version int4 DEFAULT NULL,
    p_reason text DEFAULT NULL, p_family_id uuid DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_tx     transactions%ROWTYPE;
    v_last   uuid;
    v_family uuid;
BEGIN
    -- Thứ tự khóa giống sp_save_transaction: family (chia sẻ) -> hàng giao dịch -> kỳ -> tài khoản.
    v_family := coalesce(p_family_id, (SELECT family_id FROM transactions WHERE id = p_id));
    IF v_family IS NULL THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_id));
    END IF;
    PERFORM fn_lock_family(v_family, false);

    SELECT * INTO v_tx FROM transactions WHERE id = p_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_id));
    END IF;
    IF v_tx.family_id <> v_family THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;
    IF v_tx.status = 'VOIDED' THEN
        PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
    END IF;
    IF p_expected_version IS NOT NULL AND p_expected_version <> v_tx.version THEN
        PERFORM fn_raise('TX_VERSION_CONFLICT', 'Giao dịch đã bị thay đổi. Hãy tải lại.');
    END IF;
    PERFORM fn_assert_period_open(v_tx.family_id, v_tx.closing_month);

    v_last := fn_effective_entry(p_id);
    IF v_last IS NULL THEN
        PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
    END IF;

    PERFORM fn_post_entry(v_tx.family_id, p_id, v_tx.version + 1, 'REVERSAL', v_last, v_tx.adjusts_transaction_id,
                          v_tx.type, v_tx.date, v_tx.closing_month, v_tx.amount,
                          v_tx.account_from, v_tx.account_to, v_tx.fund_id, v_tx.liability_id, v_tx.recurring_item_id,
                          v_tx.owner_type, v_tx.source, v_tx.note, p_reason, NULL, p_actor);

    UPDATE transactions SET
        status = 'VOIDED', version = v_tx.version + 1,
        voided_at = now(), voided_by = p_actor, updated_by = p_actor, updated_at = now()
    WHERE id = p_id;
END;
$$;

/* ---------------------------------------------------------------------
   T034. fn_month_summary - một công thức duy nhất cho tiền vào / tiền ra
     INCOME   : income += a; nếu vào RESERVE thì allocation += a
     EXPENSE  : expense += a; nếu chi từ RESERVE thì withdrawal += a
     TRANSFER : không-RESERVE -> RESERVE = allocation; RESERVE -> không-RESERVE = withdrawal;
                còn lại (cùng nhóm, SPENDABLE <-> ADVANCE) = nội bộ, bỏ qua
     Dấu (research R11): entry có reverses_entry_id (REVERSAL, ADJUSTMENT đảo) mang dấu âm.
     Nhóm: entry gắn adjusts_transaction_id (ADJUSTMENT, và các lần sửa / hủy giao dịch thay thế
     sinh từ điều chỉnh) chỉ cộng vào adjustment_net; OPENING bỏ qua.
     spendable = carry_in + income - expense - allocation + withdrawal + adjustment_net
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_month_summary(p_family_id uuid, p_month text)
RETURNS TABLE (
    carry_in bigint, income bigint, expense bigint, allocation bigint,
    withdrawal bigint, adjustment_net bigint, spendable bigint
)
LANGUAGE sql STABLE AS $$
    WITH e AS (
        SELECT
            (le.adjusts_transaction_id IS NOT NULL) AS is_adj,
            CASE WHEN le.reverses_entry_id IS NOT NULL THEN -le.amount ELSE le.amount END AS a,
            le.type,
            fn_account_group(acc_from.type) AS gf,
            fn_account_group(acc_to.type) AS gt
        FROM ledger_entries le
        LEFT JOIN accounts acc_from ON acc_from.id = le.account_from
        LEFT JOIN accounts acc_to   ON acc_to.id   = le.account_to
        WHERE le.family_id = p_family_id
          AND le.closing_month = p_month
          AND le.kind <> 'OPENING'
    ),
    c AS (
        SELECT
            is_adj,
            CASE WHEN type = 'INCOME' THEN a ELSE 0 END AS inc,
            CASE WHEN type = 'EXPENSE' THEN a ELSE 0 END AS exp,
            CASE
                WHEN type = 'INCOME' AND gt = 'RESERVE' THEN a
                WHEN type = 'TRANSFER' AND gf <> 'RESERVE' AND gt = 'RESERVE' THEN a
                ELSE 0 END AS alloc,
            CASE
                WHEN type = 'EXPENSE' AND gf = 'RESERVE' THEN a
                WHEN type = 'TRANSFER' AND gf = 'RESERVE' AND gt <> 'RESERVE' THEN a
                ELSE 0 END AS wdr
        FROM e
    ),
    s AS (
        SELECT
            coalesce(sum(inc)   FILTER (WHERE NOT is_adj), 0)::bigint AS income,
            coalesce(sum(exp)   FILTER (WHERE NOT is_adj), 0)::bigint AS expense,
            coalesce(sum(alloc) FILTER (WHERE NOT is_adj), 0)::bigint AS allocation,
            coalesce(sum(wdr)   FILTER (WHERE NOT is_adj), 0)::bigint AS withdrawal,
            coalesce(sum(inc - exp - alloc + wdr) FILTER (WHERE is_adj), 0)::bigint AS adjustment_net
        FROM c
    ),
    ci AS (
        SELECT coalesce((
            SELECT mc.carry_over_to_next FROM monthly_closing mc
            WHERE mc.family_id = p_family_id
              AND mc.month = fn_prev_month(p_month)
              AND mc.status = 'ACTIVE'
              AND mc.closed_at IS NOT NULL      -- chỉ bản chốt theo mô hình mới (kết quả có dấu)
            LIMIT 1), 0)::bigint AS carry_in
    )
    SELECT ci.carry_in, s.income, s.expense, s.allocation, s.withdrawal, s.adjustment_net,
           (ci.carry_in + s.income - s.expense - s.allocation + s.withdrawal + s.adjustment_net)::bigint
    FROM s, ci;
$$;

/* ---------------------------------------------------------------------
   T042. Số dư đầu kỳ / phát sinh / cuối kỳ từng tài khoản của tháng (chỉ đọc).
     opening = closing_balance trong bản chốt ACTIVE tháng trước; nếu không có
               thì tổng lines có closing_month < tháng.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_month_account_balances(p_family_id uuid, p_month text)
RETURNS TABLE (
    account_id uuid, account_name text, account_type text,
    opening_balance bigint, total_increase bigint, total_decrease bigint, closing_balance bigint
)
LANGUAGE sql STABLE AS $$
    WITH prev AS (
        SELECT mc.id FROM monthly_closing mc
        WHERE mc.family_id = p_family_id
          AND mc.month = fn_prev_month(p_month)
          AND mc.status = 'ACTIVE'
          AND mc.closed_at IS NOT NULL
        LIMIT 1
    ),
    op AS (
        SELECT a.id,
               coalesce(
                   (SELECT b.closing_balance FROM monthly_closing_balances b JOIN prev ON b.closing_id = prev.id
                    WHERE b.account_id = a.id),
                   (SELECT sum(l.amount) FROM ledger_lines l
                    WHERE l.account_id = a.id AND l.closing_month < p_month),
                   0)::bigint AS opening
        FROM accounts a
        WHERE a.family_id = p_family_id
    ),
    mv AS (
        SELECT l.account_id,
               coalesce(sum(l.amount) FILTER (WHERE l.amount > 0), 0)::bigint AS inc,
               coalesce(-sum(l.amount) FILTER (WHERE l.amount < 0), 0)::bigint AS dec
        FROM ledger_lines l
        WHERE l.family_id = p_family_id AND l.closing_month = p_month
        GROUP BY l.account_id
    )
    SELECT a.id, a.name, a.type,
           op.opening,
           coalesce(mv.inc, 0)::bigint,
           coalesce(mv.dec, 0)::bigint,
           (op.opening + coalesce(mv.inc, 0) - coalesce(mv.dec, 0))::bigint
    FROM accounts a
    JOIN op ON op.id = a.id
    LEFT JOIN mv ON mv.account_id = a.id
    WHERE a.family_id = p_family_id
    ORDER BY a.name;
$$;

/* ---------------------------------------------------------------------
   Lý do không chốt được tháng (chỉ đọc; dùng cho xem trước và sp_close_month):
     MONTH_ALREADY_CLOSED  - tháng đã khóa (<= tháng chốt muộn nhất)
     PREV_MONTH_NOT_CLOSED - gia đình có dữ liệu trước tháng này mà tháng liền trước chưa chốt,
                             kể cả khi tháng liền trước trống (spec FR-017)
     NULL                  - chốt được
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_close_blocker(p_family_id uuid, p_month text) RETURNS text
LANGUAGE sql STABLE AS $$
    SELECT CASE
        WHEN fn_period_locked(p_family_id, p_month) THEN 'MONTH_ALREADY_CLOSED'
        WHEN EXISTS (SELECT 1 FROM ledger_entries e
                     WHERE e.family_id = p_family_id AND e.closing_month < p_month)
         AND NOT EXISTS (SELECT 1 FROM accounting_periods ap
                         WHERE ap.family_id = p_family_id
                           AND ap.month = fn_prev_month(p_month)
                           AND ap.status = 'CLOSED')
            THEN 'PREV_MONTH_NOT_CLOSED'
        ELSE NULL
    END;
$$;

/* ---------------------------------------------------------------------
   T043. sp_close_month - chốt tháng: ảnh chụp bất biến + khóa kỳ (research R7)
     result = carry_over_to_next = spendable (có dấu, spec FR-015)
   --------------------------------------------------------------------- */
CREATE OR REPLACE PROCEDURE sp_close_month(p_family_id uuid, p_month text, p_actor uuid)
LANGUAGE plpgsql AS $$
DECLARE
    v_id    uuid := gen_random_uuid();
    v_block text;
    s       record;
BEGIN
    PERFORM fn_assert_month(p_month);
    -- T071: khóa family độc quyền trước mọi kiểm tra
    PERFORM fn_lock_family(p_family_id, true);
    PERFORM fn_ensure_period(p_family_id, p_month, 'UPDATE');

    v_block := fn_close_blocker(p_family_id, p_month);
    IF v_block = 'MONTH_ALREADY_CLOSED' THEN
        PERFORM fn_raise('MONTH_ALREADY_CLOSED', format('Tháng %s đã được chốt', p_month));
    ELSIF v_block = 'PREV_MONTH_NOT_CLOSED' THEN
        PERFORM fn_raise('PREV_MONTH_NOT_CLOSED',
            format('Phải chốt tháng %s trước khi chốt tháng %s', fn_prev_month(p_month), p_month));
    END IF;

    SELECT * INTO s FROM fn_month_summary(p_family_id, p_month);

    INSERT INTO monthly_closing (
        id, family_id, month, closed, carry_over_to_next, status,
        carry_in, total_income, total_expense, total_allocation, total_withdrawal, adjustment_net, result,
        closed_by, closed_at
    ) VALUES (
        v_id, p_family_id, p_month, true, s.spendable, 'ACTIVE',
        s.carry_in, s.income, s.expense, s.allocation, s.withdrawal, s.adjustment_net, s.spendable,
        p_actor, now()
    );

    INSERT INTO monthly_closing_balances (
        closing_id, account_id, opening_balance, total_increase, total_decrease, closing_balance
    )
    SELECT v_id, b.account_id, b.opening_balance, b.total_increase, b.total_decrease, b.closing_balance
    FROM fn_month_account_balances(p_family_id, p_month) b;

    UPDATE accounting_periods SET status = 'CLOSED', updated_at = now()
    WHERE family_id = p_family_id AND month = p_month;
END;
$$;

/* ---------------------------------------------------------------------
   T044. sp_reopen_month - chỉ mở lại tháng chốt muộn nhất, lý do bắt buộc (spec FR-018)
   --------------------------------------------------------------------- */
CREATE OR REPLACE PROCEDURE sp_reopen_month(p_family_id uuid, p_month text, p_actor uuid, p_reason text)
LANGUAGE plpgsql AS $$
DECLARE
    v_status text;
BEGIN
    IF p_reason IS NULL OR btrim(p_reason) = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Mở lại tháng phải có lý do');
    END IF;
    PERFORM fn_assert_month(p_month);
    -- T071: khóa family độc quyền trước mọi kiểm tra
    PERFORM fn_lock_family(p_family_id, true);

    SELECT status INTO v_status FROM accounting_periods
    WHERE family_id = p_family_id AND month = p_month FOR UPDATE;
    IF v_status IS DISTINCT FROM 'CLOSED' THEN
        PERFORM fn_raise('MONTH_NOT_CLOSED', format('Tháng %s chưa được chốt', p_month));
    END IF;
    IF EXISTS (SELECT 1 FROM accounting_periods
               WHERE family_id = p_family_id AND month > p_month AND status = 'CLOSED') THEN
        PERFORM fn_raise('REOPEN_NOT_LATEST',
            format('Chỉ mở lại được tháng chốt muộn nhất (%s)', fn_latest_closed_month(p_family_id)));
    END IF;

    UPDATE monthly_closing SET
        status = 'SUPERSEDED', closed = false,
        superseded_by = p_actor, superseded_at = now(), superseded_reason = btrim(p_reason)
    WHERE family_id = p_family_id AND month = p_month AND status = 'ACTIVE';

    UPDATE accounting_periods SET status = 'OPEN', updated_at = now()
    WHERE family_id = p_family_id AND month = p_month;
END;
$$;

/* ---------------------------------------------------------------------
   Đối soát: số dư cache so với tổng sổ cái
   --------------------------------------------------------------------- */
CREATE OR REPLACE VIEW v_account_reconciliation AS
SELECT a.id AS account_id, a.family_id, a.name AS account_name,
       a.balance AS cached_balance,
       coalesce(l.total, 0)::bigint AS ledger_balance,
       (a.balance - coalesce(l.total, 0))::bigint AS diff
FROM accounts a
LEFT JOIN (SELECT account_id, sum(amount) AS total FROM ledger_lines GROUP BY account_id) l
       ON l.account_id = a.id;
