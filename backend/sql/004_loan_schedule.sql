/* =====================================================================
   004 - Khoản vay ngân hàng có lãi suất (lịch trả dư nợ giảm dần)
   Spec: specs/004-bank-loan-management

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/004_loan_schedule.sql

   Thứ tự: 002_ledger_schema -> 002_ledger_migration -> 003_liability_ledger
           -> 003_liability_migration -> FILE NÀY
   Script chạy lại được (idempotent). KHÔNG sửa stored procedure nào của 002/003:
   - Điều khoản khoản vay: loan_terms (số tiền / ngày bất biến) + loan_term_changes (chỉ ghi thêm).
   - Một lần trả nợ vay = 2 giao dịch qua sp_save_transaction: gốc (có liability_id, trigger 003 trừ
     dư nợ) + lãi (không liability_id, chỉ tính vào chi). loan_payments liên kết giao dịch với kỳ.
   - Lịch trả tính ở Java (LoanScheduleCalculator); DB chỉ lưu dữ kiện.
   - Mở rộng 003 chỉ bằng ALTER CONSTRAINT + trigger mới: biến động MANUAL_ADJUST có lý do.
   ===================================================================== */

/* ---------------------------------------------------------------------
   T006. loan_terms - điều khoản khoản vay (1-1 với liabilities)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS loan_terms (
    liability_id            uuid        PRIMARY KEY REFERENCES liabilities (id),
    family_id               uuid        NOT NULL,
    contract_no             text        NOT NULL,
    lender                  text,
    loan_amount             int8        NOT NULL CHECK (loan_amount > 0),
    loan_date               date        NOT NULL,
    maturity_date           date        NOT NULL,
    payment_day             int2        NOT NULL CHECK (payment_day BETWEEN 1 AND 31),
    currency                text        NOT NULL DEFAULT 'VND' CHECK (currency = 'VND'),
    tracking_start_balance  int8        NOT NULL CHECK (tracking_start_balance > 0),
    tracking_start_due_date date,
    created_by              uuid,
    created_at              timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_lt_dates CHECK (maturity_date > loan_date),
    CONSTRAINT uq_lt_contract UNIQUE (family_id, contract_no)
);

-- Chỉ số hợp đồng và đơn vị cho vay được sửa; không xóa.
CREATE OR REPLACE FUNCTION trg_loan_terms_guard() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE'
       OR NEW.liability_id            IS DISTINCT FROM OLD.liability_id
       OR NEW.family_id               IS DISTINCT FROM OLD.family_id
       OR NEW.loan_amount             IS DISTINCT FROM OLD.loan_amount
       OR NEW.loan_date               IS DISTINCT FROM OLD.loan_date
       OR NEW.maturity_date           IS DISTINCT FROM OLD.maturity_date
       OR NEW.payment_day             IS DISTINCT FROM OLD.payment_day
       OR NEW.currency                IS DISTINCT FROM OLD.currency
       OR NEW.tracking_start_balance  IS DISTINCT FROM OLD.tracking_start_balance
       OR NEW.tracking_start_due_date IS DISTINCT FROM OLD.tracking_start_due_date THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001',
            MESSAGE = 'LEDGER_IMMUTABLE: Số tiền và ngày của khoản vay không sửa được; '
                   || 'hãy ghi thay đổi lãi suất / gốc mỗi kỳ (' || TG_OP || ' bị chặn)';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_loan_terms_guard ON loan_terms;
CREATE TRIGGER tg_loan_terms_guard BEFORE UPDATE OR DELETE ON loan_terms
    FOR EACH ROW EXECUTE FUNCTION trg_loan_terms_guard();

/* ---------------------------------------------------------------------
   T007. loan_term_changes - lãi suất / gốc mỗi kỳ theo thời gian (chỉ ghi thêm)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS loan_term_changes (
    id             uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    liability_id   uuid          NOT NULL REFERENCES loan_terms (liability_id),
    kind           text          NOT NULL CHECK (kind IN ('RATE', 'INSTALLMENT_PRINCIPAL')),
    value          numeric(18,4) NOT NULL,
    effective_date date          NOT NULL,
    source         text          NOT NULL CHECK (source IN ('INITIAL', 'USER', 'PREPAYMENT')),
    reason         text,
    created_by     uuid,
    created_at     timestamptz   NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_ltc_value CHECK (
        CASE kind
            WHEN 'RATE' THEN value >= 0 AND value < 100
            ELSE value > 0 AND value = trunc(value)
        END),
    CONSTRAINT ck_ltc_reason CHECK (source <> 'USER' OR coalesce(btrim(reason), '') <> '')
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ltc_initial ON loan_term_changes (liability_id, kind) WHERE source = 'INITIAL';
CREATE INDEX IF NOT EXISTS idx_ltc_liability ON loan_term_changes (liability_id, effective_date);

DROP TRIGGER IF EXISTS tg_loan_term_changes_immutable ON loan_term_changes;
CREATE TRIGGER tg_loan_term_changes_immutable BEFORE UPDATE OR DELETE ON loan_term_changes
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

/* ---------------------------------------------------------------------
   T008. loan_payments - liên kết giao dịch <-> kỳ trả nợ (chỉ ghi thêm)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS loan_payments (
    transaction_id uuid        PRIMARY KEY REFERENCES transactions (id),
    liability_id   uuid        NOT NULL REFERENCES loan_terms (liability_id),
    family_id      uuid        NOT NULL,
    payment_group  uuid        NOT NULL,
    component      text        NOT NULL CHECK (component IN ('PRINCIPAL', 'INTEREST', 'PREPAYMENT')),
    installment_no int4,
    prepay_mode    text        CHECK (prepay_mode IN ('SHORTEN_TERM', 'REDUCE_INSTALLMENT')),
    created_at     timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_lp_shape CHECK (
        CASE WHEN component IN ('PRINCIPAL', 'INTEREST')
             THEN installment_no IS NOT NULL AND prepay_mode IS NULL
             ELSE installment_no IS NULL AND prepay_mode IS NOT NULL
        END)
);
CREATE INDEX IF NOT EXISTS idx_lp_installment ON loan_payments (liability_id, installment_no);
CREATE INDEX IF NOT EXISTS idx_lp_group       ON loan_payments (payment_group);
CREATE INDEX IF NOT EXISTS idx_lp_family      ON loan_payments (family_id, component);

DROP TRIGGER IF EXISTS tg_loan_payments_immutable ON loan_payments;
CREATE TRIGGER tg_loan_payments_immutable BEFORE UPDATE OR DELETE ON loan_payments
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

/* ---------------------------------------------------------------------
   T009. Mở rộng 003 (không chép thân thủ tục): biến động MANUAL_ADJUST bắt buộc có lý do
   --------------------------------------------------------------------- */
ALTER TABLE liability_movements DROP CONSTRAINT IF EXISTS ck_lm_kind;
ALTER TABLE liability_movements ADD CONSTRAINT ck_lm_kind
    CHECK (kind IN ('INITIAL_PRINCIPAL', 'ORDER_ATTACH', 'ORDER_DETACH', 'MIGRATION_ADJUST', 'MANUAL_ADJUST'));

CREATE OR REPLACE FUNCTION trg_liability_movements_reason() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.kind = 'MANUAL_ADJUST' AND coalesce(btrim(NEW.note), '') = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Điều chỉnh dư nợ phải có lý do');
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS tg_liability_movements_reason ON liability_movements;
CREATE TRIGGER tg_liability_movements_reason BEFORE INSERT ON liability_movements
    FOR EACH ROW EXECUTE FUNCTION trg_liability_movements_reason();

/* ---------------------------------------------------------------------
   T010. Thủ tục ghi (research R4, R7). Chỉ LoanService / TransactionService gọi.
   --------------------------------------------------------------------- */

-- Khoản nợ phải tồn tại, thuộc gia đình, đã sẵn sàng (003 T048). Khóa dòng khoản nợ.
CREATE OR REPLACE FUNCTION fn_lock_loan_liability(p_family_id uuid, p_liability_id uuid) RETURNS text
LANGUAGE plpgsql AS $$
DECLARE
    v_family uuid;
    v_name   text;
BEGIN
    SELECT family_id, name INTO v_family, v_name FROM liabilities WHERE id = p_liability_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('LIABILITY_NOT_FOUND', format('Khoản nợ không tồn tại: %s', p_liability_id));
    END IF;
    IF p_family_id IS NULL OR v_family <> p_family_id THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Khoản nợ không thuộc gia đình hiện tại');
    END IF;
    RETURN v_name;
END;
$$;

CREATE OR REPLACE PROCEDURE sp_create_loan_terms(
    p_family_id uuid, p_liability_id uuid, p_contract_no text, p_lender text, p_loan_amount bigint,
    p_loan_date date, p_maturity_date date, p_payment_day integer, p_annual_rate numeric,
    p_installment_principal bigint, p_tracking_balance bigint, p_tracking_due_date date, p_actor uuid
)
LANGUAGE plpgsql AS $$
DECLARE
    v_name text;
BEGIN
    v_name := fn_lock_loan_liability(p_family_id, p_liability_id);
    PERFORM fn_assert_liability_ready(p_liability_id, v_name);

    IF EXISTS (SELECT 1 FROM loan_terms WHERE liability_id = p_liability_id) THEN
        PERFORM fn_raise('LOAN_TERMS_EXISTS', format('Khoản nợ "%s" đã có thông tin khoản vay', v_name));
    END IF;
    IF EXISTS (SELECT 1 FROM loan_terms WHERE family_id = p_family_id AND contract_no = btrim(p_contract_no)) THEN
        PERFORM fn_raise('LOAN_TERMS_EXISTS', format('Số hợp đồng %s đã được khai báo', p_contract_no));
    END IF;

    IF coalesce(btrim(p_contract_no), '') = ''
       OR p_loan_amount IS NULL OR p_loan_amount <= 0
       OR p_loan_date IS NULL OR p_maturity_date IS NULL
       OR (date_trunc('month', p_maturity_date) <= date_trunc('month', p_loan_date))
       OR p_payment_day IS NULL OR p_payment_day NOT BETWEEN 1 AND 31
       OR p_annual_rate IS NULL OR p_annual_rate < 0 OR p_annual_rate >= 100
       OR p_installment_principal IS NULL OR p_installment_principal <= 0
       OR p_tracking_balance IS NULL OR p_tracking_balance <= 0
       OR (p_tracking_due_date IS NOT NULL
           AND (p_tracking_due_date <= p_loan_date OR p_tracking_due_date >= p_maturity_date)) THEN
        PERFORM fn_raise('LOAN_TERMS_INVALID',
            'Thông tin khoản vay không hợp lệ (ngày đến hạn phải sau ngày vay, ngày trả 1-31, '
            || 'số tiền > 0, lãi suất 0 đến dưới 100)');
    END IF;

    INSERT INTO loan_terms (liability_id, family_id, contract_no, lender, loan_amount, loan_date,
                            maturity_date, payment_day, tracking_start_balance, tracking_start_due_date,
                            created_by)
    VALUES (p_liability_id, p_family_id, btrim(p_contract_no), p_lender, p_loan_amount, p_loan_date,
            p_maturity_date, p_payment_day, p_tracking_balance, p_tracking_due_date, p_actor);

    INSERT INTO loan_term_changes (liability_id, kind, value, effective_date, source, created_by)
    VALUES (p_liability_id, 'RATE', p_annual_rate, p_loan_date, 'INITIAL', p_actor),
           (p_liability_id, 'INSTALLMENT_PRINCIPAL', p_installment_principal, p_loan_date, 'INITIAL', p_actor);
END;
$$;

CREATE OR REPLACE PROCEDURE sp_record_loan_term_change(
    p_family_id uuid, p_liability_id uuid, p_kind text, p_value numeric, p_effective_date date,
    p_source text, p_reason text, p_actor uuid
)
LANGUAGE plpgsql AS $$
DECLARE
    v_terms loan_terms%ROWTYPE;
BEGIN
    PERFORM fn_lock_loan_liability(p_family_id, p_liability_id);
    SELECT * INTO v_terms FROM loan_terms WHERE liability_id = p_liability_id;
    IF NOT FOUND THEN
        PERFORM fn_raise('LOAN_NOT_FOUND', 'Khoản nợ chưa có thông tin khoản vay');
    END IF;
    IF p_source = 'USER' AND coalesce(btrim(p_reason), '') = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Thay đổi điều khoản khoản vay phải có lý do');
    END IF;
    IF p_effective_date IS NULL OR p_effective_date < v_terms.loan_date OR p_effective_date > v_terms.maturity_date
       OR p_value IS NULL
       OR (p_kind = 'RATE' AND (p_value < 0 OR p_value >= 100))
       OR (p_kind = 'INSTALLMENT_PRINCIPAL' AND (p_value <= 0 OR p_value <> trunc(p_value)))
       OR p_kind NOT IN ('RATE', 'INSTALLMENT_PRINCIPAL') THEN
        PERFORM fn_raise('LOAN_TERMS_INVALID', 'Giá trị hoặc ngày áp dụng không hợp lệ');
    END IF;

    INSERT INTO loan_term_changes (liability_id, kind, value, effective_date, source, reason, created_by)
    VALUES (p_liability_id, p_kind, p_value, p_effective_date, p_source, nullif(btrim(p_reason), ''), p_actor);
END;
$$;

CREATE OR REPLACE PROCEDURE sp_record_loan_payment(
    p_transaction_id uuid, p_liability_id uuid, p_family_id uuid, p_payment_group uuid,
    p_component text, p_installment_no integer, p_prepay_mode text
)
LANGUAGE plpgsql AS $$
DECLARE
    v_tx transactions%ROWTYPE;
BEGIN
    SELECT * INTO v_tx FROM transactions WHERE id = p_transaction_id;
    IF NOT FOUND OR v_tx.family_id <> p_family_id THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM loan_terms WHERE liability_id = p_liability_id AND family_id = p_family_id) THEN
        PERFORM fn_raise('LOAN_NOT_FOUND', 'Khoản nợ chưa có thông tin khoản vay');
    END IF;
    IF (p_component IN ('PRINCIPAL', 'PREPAYMENT') AND v_tx.liability_id IS DISTINCT FROM p_liability_id)
       OR (p_component = 'INTEREST' AND v_tx.liability_id IS NOT NULL) THEN
        PERFORM fn_raise('LOAN_PAYMENT_INVALID',
            format('Giao dịch %s không khớp thành phần %s của khoản vay', p_transaction_id, p_component));
    END IF;

    INSERT INTO loan_payments (transaction_id, liability_id, family_id, payment_group, component,
                               installment_no, prepay_mode)
    VALUES (p_transaction_id, p_liability_id, p_family_id, p_payment_group, p_component,
            CASE WHEN p_component = 'PREPAYMENT' THEN NULL ELSE p_installment_no END,
            CASE WHEN p_component = 'PREPAYMENT' THEN p_prepay_mode END);
END;
$$;

/* ---------------------------------------------------------------------
   T011. Hàm đọc: lãi vay đã trả (research R8). Entry đảo mang dấu âm.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_loan_interest_month(p_family_id uuid, p_month text) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)::bigint
    FROM ledger_entries e
    JOIN loan_payments p ON p.transaction_id = e.transaction_id AND p.component = 'INTEREST'
    WHERE p.family_id = p_family_id
      AND e.family_id = p_family_id
      AND e.closing_month = p_month
      AND e.kind <> 'OPENING';
$$;

CREATE OR REPLACE FUNCTION fn_loan_interest_total(p_liability_id uuid) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)::bigint
    FROM ledger_entries e
    JOIN loan_payments p ON p.transaction_id = e.transaction_id AND p.component = 'INTEREST'
    WHERE p.liability_id = p_liability_id
      AND e.kind <> 'OPENING';
$$;
