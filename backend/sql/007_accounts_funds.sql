/* =====================================================================
   007 - Trang quản lý Tài khoản, Khoản vay, Quỹ
   Spec: specs/007-account-loan-fund-pages

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/007_accounts_funds.sql

   Thứ tự: ... -> 005_recurring_suggestions.sql -> file này.
   Script có thể chạy lại (idempotent) trên cùng một DB.

   Không sửa chữ ký hay thân sp_save_transaction. Hai đường ghi không phải giao dịch
   (xem plan.md, Complexity Tracking):
     - sp_create_account: bút toán OPENING (số dư ban đầu, không tính thu / chi);
     - sp_record_fund_movements / sp_reverse_fund_batch: phân bổ giữa các quỹ cùng tài khoản.
   ===================================================================== */

/* ---------------------------------------------------------------------
   §1. accounts: ghi chú, đóng / mở lại, phiên bản (data-model §1)
   --------------------------------------------------------------------- */
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS note      text;
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS closed_at timestamptz;
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS version   int4 NOT NULL DEFAULT 1;

DO $$
DECLARE
    v_dups text;
BEGIN
    SELECT string_agg(format('%s (%s)', lower(name), family_id), ', ') INTO v_dups
    FROM (SELECT family_id, lower(name) AS name FROM accounts WHERE closed_at IS NULL
          GROUP BY family_id, lower(name) HAVING count(*) > 1) d;
    IF v_dups IS NOT NULL THEN
        RAISE WARNING 'Có tài khoản đang mở trùng tên: %; CHƯA tạo uq_accounts_open_name. Đổi tên rồi chạy lại script.', v_dups;
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_accounts_open_name
            ON accounts (family_id, lower(name)) WHERE closed_at IS NULL;
    END IF;
END $$;

-- Loại tài khoản quyết định cách tính tổng (fn_account_group): không đổi được khi đã có sổ cái.
CREATE OR REPLACE FUNCTION trg_accounts_type_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.type IS DISTINCT FROM OLD.type
       AND EXISTS (SELECT 1 FROM ledger_lines WHERE account_id = OLD.id) THEN
        PERFORM fn_raise('ACCOUNT_TYPE_LOCKED',
            format('Tài khoản "%s" đã có giao dịch, không đổi được loại', OLD.name));
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_accounts_type_guard ON accounts;
CREATE TRIGGER tg_accounts_type_guard BEFORE UPDATE OF type ON accounts
    FOR EACH ROW EXECUTE FUNCTION trg_accounts_type_guard();

/* ---------------------------------------------------------------------
   §2. funds: mục tiêu, ghi chú, đóng / mở lại, phiên bản (data-model §3)
   --------------------------------------------------------------------- */
ALTER TABLE funds ADD COLUMN IF NOT EXISTS target_amount int8;
ALTER TABLE funds ADD COLUMN IF NOT EXISTS note          text;
ALTER TABLE funds ADD COLUMN IF NOT EXISTS closed_at     timestamptz;
ALTER TABLE funds ADD COLUMN IF NOT EXISTS version       int4 NOT NULL DEFAULT 1;

ALTER TABLE funds DROP CONSTRAINT IF EXISTS ck_funds_target;
ALTER TABLE funds ADD CONSTRAINT ck_funds_target CHECK (target_amount IS NULL OR target_amount > 0);

DO $$
DECLARE
    v_dups text;
BEGIN
    SELECT string_agg(format('%s (tài khoản %s)', name, account_id), ', ') INTO v_dups
    FROM (SELECT account_id, lower(name) AS name FROM funds WHERE closed_at IS NULL
          GROUP BY account_id, lower(name) HAVING count(*) > 1) d;
    IF v_dups IS NOT NULL THEN
        RAISE WARNING 'Có quỹ đang mở trùng tên trong cùng tài khoản: %; CHƯA tạo uq_funds_open_name.', v_dups;
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_funds_open_name
            ON funds (account_id, lower(name)) WHERE closed_at IS NULL;
    END IF;
END $$;

-- Đọc số dư quỹ từ sổ cái nhanh hơn.
CREATE INDEX IF NOT EXISTS idx_le_fund ON ledger_entries (fund_id) WHERE fund_id IS NOT NULL;

/* ---------------------------------------------------------------------
   §2b. fund_movements: phân bổ / chuyển giữa các quỹ cùng tài khoản (data-model §4, research R3)
     from_fund_id NULL = lấy từ phần chưa phân bổ; to_fund_id NULL = trả về phần chưa phân bổ.
     Chỉ ghi thêm; hủy một lô = ghi dòng đảo (hoán đổi from / to).
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS fund_movements (
    id                   uuid        PRIMARY KEY,
    family_id            uuid        NOT NULL,
    account_id           uuid        NOT NULL REFERENCES accounts (id),
    batch_id             uuid        NOT NULL,
    from_fund_id         uuid        REFERENCES funds (id),
    to_fund_id           uuid        REFERENCES funds (id),
    amount               int8        NOT NULL,
    date                 date        NOT NULL,
    closing_month        text        NOT NULL,
    reverses_movement_id uuid        UNIQUE REFERENCES fund_movements (id),
    note                 text,
    idempotency_key      text,
    created_by           uuid,
    created_at           timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_fm_amount CHECK (amount > 0),
    CONSTRAINT ck_fm_month  CHECK (closing_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT ck_fm_ends   CHECK (from_fund_id IS NOT NULL OR to_fund_id IS NOT NULL),
    CONSTRAINT ck_fm_same   CHECK (from_fund_id IS DISTINCT FROM to_fund_id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_fm_idempotency
    ON fund_movements (family_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_fm_from  ON fund_movements (from_fund_id);
CREATE INDEX IF NOT EXISTS idx_fm_to    ON fund_movements (to_fund_id);
CREATE INDEX IF NOT EXISTS idx_fm_batch ON fund_movements (batch_id);

DROP TRIGGER IF EXISTS tg_fund_movements_immutable ON fund_movements;
CREATE TRIGGER tg_fund_movements_immutable BEFORE UPDATE OR DELETE ON fund_movements
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

-- Số dư quỹ = bút toán gắn quỹ trên tài khoản chứa + phân bổ vào - phân bổ ra (data-model §3).
CREATE OR REPLACE FUNCTION fn_fund_balance(p_fund uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT (
        coalesce((SELECT sum(ll.amount)
                  FROM ledger_entries le
                  JOIN funds f        ON f.id = le.fund_id
                  JOIN ledger_lines ll ON ll.entry_id = le.id AND ll.account_id = f.account_id
                  WHERE le.fund_id = p_fund), 0)
      + coalesce((SELECT sum(amount) FROM fund_movements WHERE to_fund_id = p_fund), 0)
      - coalesce((SELECT sum(amount) FROM fund_movements WHERE from_fund_id = p_fund), 0)
    )::bigint;
$$;

-- Phần chưa phân bổ của tài khoản chứa = số dư sổ cái - tổng số dư mọi quỹ (kể cả quỹ đã đóng).
CREATE OR REPLACE FUNCTION fn_fund_unallocated(p_account uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT (fn_ledger_balance(p_account)
            - coalesce((SELECT sum(fn_fund_balance(f.id)) FROM funds f WHERE f.account_id = p_account), 0))::bigint;
$$;

/* ---------------------------------------------------------------------
   §3. liabilities: phiên bản cho sửa thông tin chung (data-model §5)
     Chỉ truy vấn liabilityRepo.updateInfo tăng version; fn_refresh_liability không động tới.
     tg_liabilities_cache_guard (003) chỉ chặn principal_amount / remaining_amount / status,
     nên name / note / end_date / version sửa được.
   --------------------------------------------------------------------- */
ALTER TABLE liabilities ADD COLUMN IF NOT EXISTS version int4 NOT NULL DEFAULT 1;

/* ---------------------------------------------------------------------
   §4. Chặn bút toán vào quỹ khóa / quỹ đóng / tài khoản đóng (data-model §6, research R4)
     Phủ mọi đường ghi (sp_save_transaction, điều chỉnh, trả nợ, khoản cố định) mà không sửa SP nào.
     - Sửa khoản chi cũ sinh bút toán REPLACEMENT (reverses_entry_id NULL) nên cũng bị chặn ở quỹ khóa;
       hủy là REVERSAL nên vẫn được (spec FR-035).
     - Tài khoản đóng có số dư 0: mọi bút toán, kể cả đảo, đều bị chặn; mở lại tài khoản trước.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION trg_ledger_entries_007_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_fund   funds%ROWTYPE;
    v_name   text;
BEGIN
    IF NEW.fund_id IS NOT NULL AND NEW.reverses_entry_id IS NULL THEN
        SELECT * INTO v_fund FROM funds WHERE id = NEW.fund_id;
        IF FOUND THEN
            IF v_fund.closed_at IS NOT NULL THEN
                PERFORM fn_raise('FUND_CLOSED', format('Quỹ "%s" đã đóng', v_fund.name));
            END IF;
            IF NEW.type = 'EXPENSE' AND v_fund.locked THEN
                PERFORM fn_raise('FUND_LOCKED',
                    format('Quỹ "%s" đang khóa: không ghi hoặc sửa khoản chi gắn quỹ này', v_fund.name));
            END IF;
        END IF;
    END IF;

    SELECT name INTO v_name FROM accounts
    WHERE id IN (NEW.account_from, NEW.account_to) AND closed_at IS NOT NULL
    LIMIT 1;
    IF v_name IS NOT NULL THEN
        PERFORM fn_raise('ACCOUNT_CLOSED', format('Tài khoản "%s" đã đóng; hãy mở lại trước', v_name));
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_ledger_entries_007_guard ON ledger_entries;
CREATE TRIGGER tg_ledger_entries_007_guard BEFORE INSERT ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_entries_007_guard();

/* ---------------------------------------------------------------------
   §5. sp_create_account: tạo tài khoản + bút toán OPENING (data-model §7, research R1)
     Gọi lại với cùng p_id: không làm gì (AccountService suy p_id từ requestId).
   --------------------------------------------------------------------- */
DROP PROCEDURE IF EXISTS sp_create_account(uuid, uuid, text, text, text, bigint, date, uuid, text);
CREATE PROCEDURE sp_create_account(
    p_id uuid, p_family_id uuid, p_name text, p_type text, p_note text,
    p_opening bigint, p_opening_date date, p_actor uuid, p_idem text
)
LANGUAGE plpgsql AS $$
DECLARE
    v_date  date := coalesce(p_opening_date, current_date);
    v_month text := to_char(coalesce(p_opening_date, current_date), 'YYYY-MM');
    v_amt   bigint := coalesce(p_opening, 0);
BEGIN
    IF p_family_id IS NULL THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Thiếu gia đình của tài khoản');
    END IF;
    PERFORM fn_lock_family(p_family_id, false);

    IF EXISTS (SELECT 1 FROM accounts WHERE id = p_id) THEN
        RETURN;   -- gửi lại cùng yêu cầu
    END IF;

    IF p_name IS NULL OR btrim(p_name) = '' THEN
        PERFORM fn_raise('VALIDATION_ERROR', 'Tên tài khoản là bắt buộc');
    END IF;
    IF EXISTS (SELECT 1 FROM accounts WHERE family_id = p_family_id AND closed_at IS NULL
               AND lower(name) = lower(btrim(p_name))) THEN
        PERFORM fn_raise('ACCOUNT_NAME_DUPLICATE', format('Đã có tài khoản tên "%s"', btrim(p_name)));
    END IF;
    IF v_amt < 0 AND p_type <> 'ADVANCE' THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Chỉ tài khoản tạm ứng được có số dư ban đầu âm');
    END IF;

    INSERT INTO accounts (id, family_id, name, type, balance, note, version)
    VALUES (p_id, p_family_id, btrim(p_name), p_type, 0, p_note, 1);

    IF v_amt <> 0 THEN
        PERFORM fn_assert_period_open(p_family_id, v_month);
        PERFORM fn_post_entry(
            p_family_id, NULL, NULL, 'OPENING', NULL, NULL,
            'OPENING', v_date, v_month, abs(v_amt),
            CASE WHEN v_amt < 0 THEN p_id END, CASE WHEN v_amt > 0 THEN p_id END,
            NULL, NULL, NULL,
            NULL, 'MANUAL', p_note, 'Số dư ban đầu', p_idem, p_actor);
    END IF;
END;
$$;

/* ---------------------------------------------------------------------
   §6. Thủ tục phân bổ quỹ (data-model §4)
     p_lines: JSON (text) dạng [{"from": uuid|null, "to": uuid|null, "amount": n}, ...]
     Idempotency: dòng thứ i có khóa p_idem || ':' || i; gửi lại cùng p_idem thì bỏ qua.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_assert_fund_sources(p_account uuid, p_batch uuid) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    r       record;
    v_bal   bigint;
    v_name  text;
BEGIN
    FOR r IN
        SELECT from_fund_id AS fund, sum(amount) AS out_amt FROM fund_movements
        WHERE batch_id = p_batch AND from_fund_id IS NOT NULL GROUP BY from_fund_id
    LOOP
        v_bal := fn_fund_balance(r.fund);
        IF v_bal < 0 THEN
            SELECT name INTO v_name FROM funds WHERE id = r.fund;
            PERFORM fn_raise('FUND_INSUFFICIENT',
                format('Quỹ "%s" không đủ tiền: chỉ chuyển được tối đa %s', v_name,
                       greatest(0, v_bal + r.out_amt
                           - coalesce((SELECT sum(amount) FROM fund_movements
                                       WHERE batch_id = p_batch AND to_fund_id = r.fund), 0))));
        END IF;
    END LOOP;

    IF EXISTS (SELECT 1 FROM fund_movements WHERE batch_id = p_batch AND from_fund_id IS NULL) THEN
        v_bal := fn_fund_unallocated(p_account);
        IF v_bal < 0 THEN
            PERFORM fn_raise('FUND_INSUFFICIENT',
                format('Phần chưa phân bổ không đủ: chỉ phân bổ được tối đa %s',
                       greatest(0, v_bal + (SELECT sum(amount) FROM fund_movements
                                            WHERE batch_id = p_batch AND from_fund_id IS NULL)
                                     - coalesce((SELECT sum(amount) FROM fund_movements
                                                 WHERE batch_id = p_batch AND to_fund_id IS NULL), 0))));
        END IF;
    END IF;
END;
$$;

DROP PROCEDURE IF EXISTS sp_record_fund_movements(uuid, uuid, uuid, text, date, text, uuid, text);
CREATE PROCEDURE sp_record_fund_movements(
    p_family_id uuid, p_account_id uuid, p_batch_id uuid, p_lines text,
    p_date date, p_note text, p_actor uuid, p_idem text
)
LANGUAGE plpgsql AS $$
DECLARE
    v_date  date := coalesce(p_date, current_date);
    v_month text := to_char(coalesce(p_date, current_date), 'YYYY-MM');
    v_line  jsonb;
    v_i     int := 0;
    v_from  uuid;
    v_to    uuid;
    v_amt   bigint;
    v_f     funds%ROWTYPE;
    v_fid   uuid;
BEGIN
    PERFORM fn_lock_family(p_family_id, false);

    IF p_idem IS NOT NULL AND EXISTS (
        SELECT 1 FROM fund_movements WHERE family_id = p_family_id AND idempotency_key = p_idem || ':1'
    ) THEN
        RETURN;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM accounts WHERE id = p_account_id AND family_id = p_family_id) THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Tài khoản không thuộc gia đình hiện tại');
    END IF;
    -- Các lô của cùng một tài khoản chạy lần lượt (kiểm tra số dư trên cùng ảnh chụp).
    PERFORM 1 FROM accounts WHERE id = p_account_id FOR UPDATE;

    PERFORM fn_assert_period_open(p_family_id, v_month);

    IF p_lines IS NULL OR jsonb_typeof(p_lines::jsonb) <> 'array' OR jsonb_array_length(p_lines::jsonb) = 0 THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Chưa có dòng phân bổ nào');
    END IF;

    FOR v_line IN SELECT * FROM jsonb_array_elements(p_lines::jsonb)
    LOOP
        v_i := v_i + 1;
        v_from := nullif(v_line ->> 'from', '')::uuid;
        v_to   := nullif(v_line ->> 'to', '')::uuid;
        v_amt  := (v_line ->> 'amount')::bigint;

        IF v_amt IS NULL OR v_amt <= 0 THEN
            PERFORM fn_raise('AMOUNT_INVALID', 'Số tiền phải > 0');
        END IF;
        IF v_from IS NULL AND v_to IS NULL OR v_from = v_to THEN
            PERFORM fn_raise('SAME_FUND', 'Nguồn và đích phải khác nhau');
        END IF;

        FOREACH v_fid IN ARRAY ARRAY[v_from, v_to]
        LOOP
            CONTINUE WHEN v_fid IS NULL;
            SELECT * INTO v_f FROM funds WHERE id = v_fid AND family_id = p_family_id;
            IF NOT FOUND OR v_f.account_id <> p_account_id THEN
                PERFORM fn_raise('FUND_ACCOUNT_MISMATCH', 'Quỹ không thuộc tài khoản đã chọn');
            END IF;
            IF v_f.closed_at IS NOT NULL THEN
                PERFORM fn_raise('FUND_CLOSED', format('Quỹ "%s" đã đóng', v_f.name));
            END IF;
        END LOOP;

        INSERT INTO fund_movements (id, family_id, account_id, batch_id, from_fund_id, to_fund_id, amount,
                                    date, closing_month, note, idempotency_key, created_by)
        VALUES (gen_random_uuid(), p_family_id, p_account_id, p_batch_id, v_from, v_to, v_amt,
                v_date, v_month, p_note, CASE WHEN p_idem IS NOT NULL THEN p_idem || ':' || v_i END, p_actor);
    END LOOP;

    PERFORM fn_assert_fund_sources(p_account_id, p_batch_id);
END;
$$;

DROP PROCEDURE IF EXISTS sp_reverse_fund_batch(uuid, uuid, uuid, uuid, text);
CREATE PROCEDURE sp_reverse_fund_batch(
    p_family_id uuid, p_batch_id uuid, p_new_batch_id uuid, p_actor uuid, p_idem text
)
LANGUAGE plpgsql AS $$
DECLARE
    v_account uuid;
    v_month   text;
    v_today   text := to_char(current_date, 'YYYY-MM');
    v_i       int := 0;
    r         record;
BEGIN
    PERFORM fn_lock_family(p_family_id, false);

    IF p_idem IS NOT NULL AND EXISTS (
        SELECT 1 FROM fund_movements WHERE family_id = p_family_id AND idempotency_key = p_idem || ':1'
    ) THEN
        RETURN;
    END IF;

    SELECT account_id, max(closing_month) INTO v_account, v_month
    FROM fund_movements WHERE batch_id = p_batch_id AND family_id = p_family_id
    GROUP BY account_id;
    IF v_account IS NULL THEN
        PERFORM fn_raise('FUND_BATCH_NOT_FOUND', 'Không tìm thấy lô phân bổ');
    END IF;
    IF EXISTS (SELECT 1 FROM fund_movements WHERE batch_id = p_batch_id AND reverses_movement_id IS NOT NULL)
       OR EXISTS (SELECT 1 FROM fund_movements rv JOIN fund_movements m ON m.id = rv.reverses_movement_id
                  WHERE m.batch_id = p_batch_id) THEN
        PERFORM fn_raise('FUND_BATCH_REVERSED', 'Lô này đã được hủy hoặc chính là lô hủy');
    END IF;

    PERFORM 1 FROM accounts WHERE id = v_account FOR UPDATE;
    IF fn_period_locked(p_family_id, v_month) THEN
        PERFORM fn_raise('PERIOD_CLOSED', format('Lô thuộc tháng %s đã khóa, không hủy được', v_month));
    END IF;
    PERFORM fn_assert_period_open(p_family_id, v_today);

    FOR r IN SELECT * FROM fund_movements WHERE batch_id = p_batch_id ORDER BY created_at, id
    LOOP
        v_i := v_i + 1;
        INSERT INTO fund_movements (id, family_id, account_id, batch_id, from_fund_id, to_fund_id, amount,
                                    date, closing_month, reverses_movement_id, note, idempotency_key, created_by)
        VALUES (gen_random_uuid(), p_family_id, r.account_id, p_new_batch_id, r.to_fund_id, r.from_fund_id,
                r.amount, current_date, v_today, r.id, 'Hủy: ' || coalesce(r.note, ''),
                CASE WHEN p_idem IS NOT NULL THEN p_idem || ':' || v_i END, p_actor);
    END LOOP;

    PERFORM fn_assert_fund_sources(v_account, p_new_batch_id);
END;
$$;

/* ---------------------------------------------------------------------
   §7. savings_details: thông tin sổ tiết kiệm (data-model §2)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS savings_details (
    account_id   uuid          PRIMARY KEY REFERENCES accounts (id),
    family_id    uuid          NOT NULL,
    deposit_no   text,
    bank         text,
    deposit_date date,
    term_months  int2,
    annual_rate  numeric(6, 3),
    version      int4          NOT NULL DEFAULT 1,
    updated_at   timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ck_sd_term CHECK (term_months IS NULL OR term_months BETWEEN 1 AND 120),
    CONSTRAINT ck_sd_rate CHECK (annual_rate IS NULL OR (annual_rate >= 0 AND annual_rate <= 100))
);

CREATE OR REPLACE FUNCTION trg_savings_details_type() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM accounts WHERE id = NEW.account_id AND type = 'SAVINGS') THEN
        PERFORM fn_raise('ACCOUNT_NOT_SAVINGS', 'Chỉ tài khoản tiết kiệm có thông tin sổ');
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_savings_details_type ON savings_details;
CREATE TRIGGER tg_savings_details_type BEFORE INSERT OR UPDATE ON savings_details
    FOR EACH ROW EXECUTE FUNCTION trg_savings_details_type();
