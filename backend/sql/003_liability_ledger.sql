/* =====================================================================
   003 - Khoản nợ đi qua sổ cái (một cửa ghi duy nhất)
   Spec: specs/003-single-ledger-path

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/003_liability_ledger.sql

   Thứ tự: 002_ledger_schema -> 002_ledger_migration -> FILE NÀY -> 003_liability_migration
   Script chạy lại được (idempotent). KHÔNG sửa stored procedure nào của 002:
   kiểm tra khoản nợ chạy trong trigger AFTER INSERT trên ledger_entries (research R4).

   Số nợ còn lại = Σ biến động gốc (liability_movements) - Σ trả nợ hiệu lực (ledger_entries).
   Cột principal_amount / remaining_amount / status của liabilities chỉ là cache.
   ===================================================================== */

/* ---------------------------------------------------------------------
   T004. liability_movements - biến động số gốc (chỉ ghi thêm)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS liability_movements (
    id                   uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id            uuid        NOT NULL,
    liability_id         uuid        NOT NULL REFERENCES liabilities (id),
    kind                 text        NOT NULL,
    amount               int8        NOT NULL,
    effective_month      text        NOT NULL,
    order_id             int4,
    reverses_movement_id uuid        REFERENCES liability_movements (id),
    source               text        NOT NULL,
    note                 text,
    created_by           uuid,
    created_at           timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_lm_kind   CHECK (kind IN ('INITIAL_PRINCIPAL', 'ORDER_ATTACH', 'ORDER_DETACH', 'MIGRATION_ADJUST')),
    CONSTRAINT ck_lm_source CHECK (source IN ('MANUAL', 'AUTO_EMAIL', 'MIGRATION')),
    CONSTRAINT ck_lm_amount CHECK (amount <> 0),
    CONSTRAINT ck_lm_month  CHECK (effective_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT ck_lm_sign   CHECK (
        CASE kind
            WHEN 'ORDER_ATTACH'      THEN amount > 0
            WHEN 'ORDER_DETACH'      THEN amount < 0
            WHEN 'INITIAL_PRINCIPAL' THEN amount > 0 OR source = 'MIGRATION'
            ELSE true
        END),
    CONSTRAINT ck_lm_reverses CHECK (
        CASE WHEN kind = 'ORDER_DETACH' THEN reverses_movement_id IS NOT NULL
             ELSE reverses_movement_id IS NULL END),
    CONSTRAINT uq_lm_reverses UNIQUE (reverses_movement_id)
);
CREATE INDEX IF NOT EXISTS idx_lm_liability_month ON liability_movements (liability_id, effective_month);
CREATE INDEX IF NOT EXISTS idx_lm_family          ON liability_movements (family_id);
CREATE INDEX IF NOT EXISTS idx_lm_order           ON liability_movements (order_id) WHERE order_id IS NOT NULL;

/* ---------------------------------------------------------------------
   T048. Khoản nợ "đã sẵn sàng" + số liệu gốc trước 003.
   - ledger_ready: chỉ khoản nợ đã chuyển đổi (003_liability_migration.sql) hoặc tạo qua
     sp_create_liability mới được ghi trả nợ / gắn / gỡ đơn. Chưa sẵn sàng -> LEDGER_MISSING,
     để cache principal / remaining cũ KHÔNG bị ghi đè trước khi chuyển đổi.
   - liability_baseline: chụp principal / remaining đang lưu của khoản nợ CHƯA có biến động nào
     (cache chưa bị đụng), làm số liệu gốc cho chuyển đổi. Chạy lại không ghi đè.
   --------------------------------------------------------------------- */
ALTER TABLE liabilities ADD COLUMN IF NOT EXISTS ledger_ready boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS liability_baseline (
    liability_id     uuid        PRIMARY KEY REFERENCES liabilities (id),
    principal_amount int8        NOT NULL,
    remaining_amount int8        NOT NULL,
    source           text        NOT NULL,   -- CACHE (chụp tự động) | MANUAL (người vận hành nhập từ bản sao lưu)
    captured_at      timestamptz NOT NULL DEFAULT now()
);

INSERT INTO liability_baseline (liability_id, principal_amount, remaining_amount, source)
SELECT l.id, coalesce(l.principal_amount, 0), coalesce(l.remaining_amount, 0), 'CACHE'
FROM liabilities l
WHERE NOT l.ledger_ready
  AND NOT EXISTS (SELECT 1 FROM liability_movements m WHERE m.liability_id = l.id)
ON CONFLICT (liability_id) DO NOTHING;

CREATE OR REPLACE FUNCTION fn_assert_liability_ready(p_liability uuid, p_name text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM liabilities WHERE id = p_liability AND ledger_ready) THEN
        PERFORM fn_raise('LEDGER_MISSING',
            format('Khoản nợ "%s" chưa được chuyển đổi sang sổ cái; hãy chạy 003_liability_migration.sql', p_name));
    END IF;
END;
$$;

/* ---------------------------------------------------------------------
   T005. Bất biến + index trả nợ trong sổ cái
   --------------------------------------------------------------------- */
DROP TRIGGER IF EXISTS tg_liability_movements_immutable ON liability_movements;
CREATE TRIGGER tg_liability_movements_immutable BEFORE UPDATE OR DELETE ON liability_movements
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

CREATE INDEX IF NOT EXISTS idx_le_liability ON ledger_entries (liability_id) WHERE liability_id IS NOT NULL;

/* ---------------------------------------------------------------------
   T006. Giá trị tính ra (research R2)
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_liability_principal(p_liability uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT coalesce(sum(amount), 0)::bigint FROM liability_movements WHERE liability_id = p_liability;
$$;

-- Trả nợ hiệu lực: entry đảo (reverses_entry_id) mang dấu âm, theo quy tắc R11 của 002.
CREATE OR REPLACE FUNCTION fn_liability_paid(p_liability uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT coalesce(sum(CASE WHEN reverses_entry_id IS NOT NULL THEN -amount ELSE amount END), 0)::bigint
    FROM ledger_entries
    WHERE liability_id = p_liability
      AND type IN ('EXPENSE', 'TRANSFER')
      AND kind <> 'OPENING';
$$;

CREATE OR REPLACE FUNCTION fn_liability_remaining(p_liability uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT fn_liability_principal(p_liability) - fn_liability_paid(p_liability);
$$;

/* ---------------------------------------------------------------------
   T007. Cache trên liabilities: chỉ fn_refresh_liability được ghi (research R3)
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_refresh_liability(p_liability uuid) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_principal bigint := fn_liability_principal(p_liability);
    v_remaining bigint := fn_liability_remaining(p_liability);
BEGIN
    PERFORM set_config('finance.ledger_posting', 'on', true);
    UPDATE liabilities SET
        principal_amount = v_principal,
        remaining_amount = v_remaining,
        status = CASE WHEN v_remaining = 0 THEN 'PAID_OFF' ELSE 'ACTIVE' END
    WHERE id = p_liability;
    PERFORM set_config('finance.ledger_posting', 'off', true);
END;
$$;

CREATE OR REPLACE FUNCTION trg_liabilities_cache_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.principal_amount IS DISTINCT FROM OLD.principal_amount
        OR NEW.remaining_amount IS DISTINCT FROM OLD.remaining_amount
        OR NEW.status IS DISTINCT FROM OLD.status)
       AND coalesce(current_setting('finance.ledger_posting', true), 'off') <> 'on' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001',
            MESSAGE = 'LIABILITY_READONLY: Số gốc, số còn lại và trạng thái khoản nợ được tính từ sổ cái, '
                   || 'không sửa trực tiếp. Hãy ghi trả nợ hoặc gắn / gỡ đơn hàng.';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_liabilities_cache_guard ON liabilities;
CREATE TRIGGER tg_liabilities_cache_guard
    BEFORE UPDATE OF principal_amount, remaining_amount, status ON liabilities
    FOR EACH ROW EXECUTE FUNCTION trg_liabilities_cache_guard();

/* ---------------------------------------------------------------------
   T008. Mọi bút toán gắn khoản nợ: khóa khoản nợ, kiểm tra, cập nhật cache (research R4).
   Phủ mọi đường ghi của 002 (sửa, hủy, điều chỉnh, định kỳ) mà không sửa SP nào.
   Entry đảo (hủy / bước đầu của sửa / ADJUSTMENT đảo) chỉ làm số nợ tăng: không bao giờ bị chặn.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION trg_ledger_entries_liability() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_family uuid;
    v_name   text;
BEGIN
    SELECT family_id, name INTO v_family, v_name
    FROM liabilities WHERE id = NEW.liability_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('LIABILITY_NOT_FOUND', format('Khoản nợ không tồn tại: %s', NEW.liability_id));
    END IF;
    IF v_family <> NEW.family_id THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Khoản nợ không thuộc gia đình hiện tại');
    END IF;
    PERFORM fn_assert_liability_ready(NEW.liability_id, v_name);
    IF NEW.reverses_entry_id IS NULL
       AND NEW.type IN ('EXPENSE', 'TRANSFER')
       AND fn_liability_remaining(NEW.liability_id) < 0 THEN
        PERFORM fn_raise('LIABILITY_OVERPAID', format('Trả vượt số nợ còn lại của "%s"', v_name));
    END IF;
    PERFORM fn_refresh_liability(NEW.liability_id);
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS tg_ledger_entries_liability ON ledger_entries;
CREATE TRIGGER tg_ledger_entries_liability AFTER INSERT ON ledger_entries
    FOR EACH ROW WHEN (NEW.liability_id IS NOT NULL)
    EXECUTE FUNCTION trg_ledger_entries_liability();

/* ---------------------------------------------------------------------
   T009. Ghi biến động số gốc (gắn / gỡ đơn, khoản vay ban đầu)
   --------------------------------------------------------------------- */
CREATE OR REPLACE PROCEDURE sp_record_liability_movement(
    p_family_id uuid, p_liability_id uuid, p_kind text, p_amount bigint, p_effective_month text,
    p_order_id int4, p_reverses_movement_id uuid, p_source text, p_note text, p_actor uuid
)
LANGUAGE plpgsql AS $$
DECLARE
    v_family uuid;
    v_name   text;
    v_rev    liability_movements%ROWTYPE;
BEGIN
    IF p_family_id IS NULL THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Thiếu gia đình của biến động nợ');
    END IF;
    PERFORM fn_assert_month(p_effective_month);
    PERFORM fn_lock_family(p_family_id, false);

    SELECT family_id, name INTO v_family, v_name
    FROM liabilities WHERE id = p_liability_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('LIABILITY_NOT_FOUND', format('Khoản nợ không tồn tại: %s', p_liability_id));
    END IF;
    IF v_family <> p_family_id THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Khoản nợ không thuộc gia đình hiện tại');
    END IF;
    PERFORM fn_assert_liability_ready(p_liability_id, v_name);

    IF p_kind = 'ORDER_ATTACH' THEN
        IF p_order_id IS NULL THEN
            PERFORM fn_raise('VALIDATION_ERROR', 'Gắn đơn phải có mã đơn hàng');
        END IF;
        IF EXISTS (
            SELECT 1 FROM liability_movements a
            WHERE a.kind = 'ORDER_ATTACH' AND a.order_id = p_order_id
              AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id)
        ) THEN
            PERFORM fn_raise('ORDER_ALREADY_ATTACHED', format('Đơn %s đã gắn khoản nợ', p_order_id));
        END IF;
    ELSIF p_kind = 'ORDER_DETACH' THEN
        SELECT * INTO v_rev FROM liability_movements WHERE id = p_reverses_movement_id;
        IF NOT FOUND OR v_rev.kind <> 'ORDER_ATTACH' OR v_rev.liability_id <> p_liability_id
           OR v_rev.order_id IS DISTINCT FROM p_order_id OR p_amount <> -v_rev.amount THEN
            PERFORM fn_raise('LEDGER_MISSING', format('Không tìm thấy biến động gắn đơn %s để gỡ', p_order_id));
        END IF;
    END IF;

    INSERT INTO liability_movements (
        family_id, liability_id, kind, amount, effective_month, order_id,
        reverses_movement_id, source, note, created_by
    ) VALUES (
        p_family_id, p_liability_id, p_kind, p_amount, p_effective_month, p_order_id,
        p_reverses_movement_id, p_source, p_note, p_actor
    );

    IF p_amount < 0 AND fn_liability_remaining(p_liability_id) < 0 THEN
        PERFORM fn_raise('LIABILITY_OVERPAID',
            format('Số nợ còn lại của "%s" sẽ âm (%s)', v_name, fn_liability_remaining(p_liability_id)));
    END IF;

    PERFORM fn_refresh_liability(p_liability_id);
END;
$$;

/* ---------------------------------------------------------------------
   T010. Tạo khoản nợ (cho người vận hành / test; research R6) + đối soát
   --------------------------------------------------------------------- */
CREATE OR REPLACE PROCEDURE sp_create_liability(
    p_id uuid, p_family_id uuid, p_name text, p_creditor_type text, p_principal bigint,
    p_start_date date, p_note text, p_actor uuid
)
LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO liabilities (id, family_id, name, creditor_type, principal_amount, remaining_amount,
                             start_date, note, status, ledger_ready)
    VALUES (p_id, p_family_id, p_name, p_creditor_type, 0, 0, p_start_date, p_note, 'PAID_OFF', true);

    IF p_principal > 0 THEN
        CALL sp_record_liability_movement(
            p_family_id, p_id, 'INITIAL_PRINCIPAL', p_principal,
            to_char(coalesce(p_start_date, current_date), 'YYYY-MM'),
            NULL, NULL, 'MANUAL', p_note, p_actor);
    END IF;
END;
$$;

CREATE OR REPLACE VIEW v_liability_reconciliation AS
SELECT l.id AS liability_id, l.family_id, l.name,
       l.remaining_amount AS cached_remaining,
       fn_liability_remaining(l.id) AS ledger_remaining,
       (l.remaining_amount - fn_liability_remaining(l.id))::bigint AS diff
FROM liabilities l;

/* ---------------------------------------------------------------------
   T036. Tiến độ trả nợ theo tháng (research R8, spec FR-011)
     paid      : trả nợ hiệu lực có tháng hạch toán = tháng đó
     remaining : số còn lại cuối tháng = Σ biến động (effective_month <= M) - Σ trả nợ (closing_month <= M)
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_liability_progress(p_liability uuid, p_from text, p_to text)
RETURNS TABLE (month text, paid bigint, remaining bigint)
LANGUAGE sql STABLE AS $$
    WITH months AS (
        SELECT to_char(m, 'YYYY-MM') AS month
        FROM generate_series(to_date(p_from || '-01', 'YYYY-MM-DD'),
                             to_date(p_to   || '-01', 'YYYY-MM-DD'),
                             interval '1 month') m
    ),
    pay AS (
        SELECT closing_month,
               sum(CASE WHEN reverses_entry_id IS NOT NULL THEN -amount ELSE amount END) AS amt
        FROM ledger_entries
        WHERE liability_id = p_liability AND type IN ('EXPENSE', 'TRANSFER') AND kind <> 'OPENING'
        GROUP BY closing_month
    ),
    mov AS (
        SELECT effective_month, sum(amount) AS amt
        FROM liability_movements WHERE liability_id = p_liability
        GROUP BY effective_month
    )
    SELECT ms.month,
           coalesce((SELECT amt FROM pay WHERE pay.closing_month = ms.month), 0)::bigint,
           (coalesce((SELECT sum(amt) FROM mov WHERE mov.effective_month <= ms.month), 0)
            - coalesce((SELECT sum(amt) FROM pay WHERE pay.closing_month <= ms.month), 0))::bigint
    FROM months ms
    ORDER BY ms.month;
$$;
