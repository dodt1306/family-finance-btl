/* =====================================================================
   011 - Hoàn trả tạm ứng theo từng giao dịch
   Spec: specs/011-advance-repay-per-transaction

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/011_advance_allocations.sql

   Thứ tự: ... -> 010_auth_family.sql -> file này.
   Script có thể chạy lại (idempotent) trên cùng một DB.

   Không sửa bảng tiền hay stored procedure nào của 002–010 và KHÔNG chuyển đổi dữ liệu:
   chỉ lưu phân bổ do người dùng chọn; trạng thái từng khoản, phần tự phân bổ (cũ nhất trước)
   và tiền hoàn chưa gắn được ứng dụng tính lúc đọc (research R1, data-model §4).
   ===================================================================== */

/* ---------------------------------------------------------------------
   §1. advance_allocations - phân bổ do người dùng chọn (chỉ ghi thêm, data-model §2)
   Một dòng: lần hoàn trả repay_transaction_id trả amount cho một khoản của tài khoản tạm ứng.
   Có hiệu lực khi giao dịch hoàn trả còn ACTIVE và vẫn đi vào advance_account_id.
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS advance_allocations (
    id                   uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id            uuid        NOT NULL REFERENCES families (id),
    advance_account_id   uuid        NOT NULL REFERENCES accounts (id),
    repay_transaction_id uuid        NOT NULL REFERENCES transactions (id),
    item_transaction_id  uuid        REFERENCES transactions (id),
    item_entry_id        uuid        REFERENCES ledger_entries (id),
    amount               int8        NOT NULL,
    line_no              int4        NOT NULL,
    created_by           uuid,
    created_at           timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_aa_amount CHECK (amount > 0),
    CONSTRAINT ck_aa_item   CHECK ((item_transaction_id IS NULL) <> (item_entry_id IS NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_aa_repay_item_tx
    ON advance_allocations (repay_transaction_id, item_transaction_id) WHERE item_transaction_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_aa_repay_item_entry
    ON advance_allocations (repay_transaction_id, item_entry_id) WHERE item_entry_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_aa_account ON advance_allocations (advance_account_id);
CREATE INDEX IF NOT EXISTS idx_aa_repay   ON advance_allocations (repay_transaction_id);
CREATE INDEX IF NOT EXISTS idx_aa_item_tx ON advance_allocations (item_transaction_id) WHERE item_transaction_id IS NOT NULL;

DROP TRIGGER IF EXISTS tg_advance_allocations_immutable ON advance_allocations;
CREATE TRIGGER tg_advance_allocations_immutable BEFORE UPDATE OR DELETE ON advance_allocations
    FOR EACH ROW EXECUTE FUNCTION trg_ledger_immutable();

/* ---------------------------------------------------------------------
   §2. Hàm đọc (data-model §1, §3)
   --------------------------------------------------------------------- */

-- Các khoản tạm ứng (tiền ra khỏi tài khoản tạm ứng) đang hiệu lực, cũ nhất trước.
CREATE OR REPLACE FUNCTION fn_advance_items(p_account uuid)
RETURNS TABLE (
    item_type text, item_id uuid, date date, created_at timestamptz, amount bigint, note text,
    tx_type text, closing_month text, version int4, created_by uuid
)
LANGUAGE sql STABLE AS $$
    SELECT * FROM (
        SELECT 'TRANSACTION'::text, t.id, t.date, coalesce(t.created_at, '-infinity'::timestamptz),
               t.amount::bigint, t.note, t.type::text, t.closing_month::text, t.version, t.created_by
        FROM transactions t
        WHERE t.status = 'ACTIVE' AND t.account_from = p_account
        UNION ALL
        SELECT 'OPENING'::text, e.id, e.date, e.created_at,
               e.amount::bigint, 'Số dư ban đầu'::text, 'OPENING'::text, e.closing_month::text, NULL::int4, e.created_by
        FROM ledger_entries e
        WHERE e.kind = 'OPENING' AND e.account_from = p_account
    ) i (item_type, item_id, date, created_at, amount, note, tx_type, closing_month, version, created_by)
    ORDER BY i.date, i.created_at, i.item_id;
$$;

-- Tiền vào tài khoản tạm ứng đang hiệu lực (hoàn trả, chuyển khoản, thu nhập, số dư ban đầu dương).
CREATE OR REPLACE FUNCTION fn_advance_inflows(p_account uuid)
RETURNS TABLE (
    source_type text, source_id uuid, date date, created_at timestamptz, amount bigint,
    account_from uuid, note text, closing_month text, created_by uuid
)
LANGUAGE sql STABLE AS $$
    SELECT * FROM (
        SELECT 'TRANSACTION'::text, t.id, t.date, coalesce(t.created_at, '-infinity'::timestamptz),
               t.amount::bigint, t.account_from, t.note, t.closing_month::text, t.created_by
        FROM transactions t
        WHERE t.status = 'ACTIVE' AND t.account_to = p_account
        UNION ALL
        SELECT 'OPENING'::text, e.id, e.date, e.created_at,
               e.amount::bigint, NULL::uuid, 'Số dư ban đầu'::text, e.closing_month::text, e.created_by
        FROM ledger_entries e
        WHERE e.kind = 'OPENING' AND e.account_to = p_account
    ) i (source_type, source_id, date, created_at, amount, account_from, note, closing_month, created_by)
    ORDER BY i.date, i.created_at, i.source_id;
$$;

-- Giao dịch hiệu lực cuối chuỗi điều chỉnh thay thế bắt đầu từ p_tx (research R4); NULL nếu cuối chuỗi đã hủy.
CREATE OR REPLACE FUNCTION fn_advance_current_item(p_tx uuid) RETURNS uuid
LANGUAGE sql STABLE AS $$
    WITH RECURSIVE chain (id, status, depth) AS (
        SELECT t.id, t.status, 0 FROM transactions t WHERE t.id = p_tx
        UNION ALL
        SELECT n.id, n.status, c.depth + 1
        FROM chain c
        JOIN transactions n ON n.adjusts_transaction_id = c.id
        WHERE c.depth < 20
    )
    SELECT CASE WHEN status = 'ACTIVE' THEN id END
    FROM chain
    ORDER BY depth DESC, (status = 'ACTIVE') DESC
    LIMIT 1;
$$;

/* ---------------------------------------------------------------------
   §3. sp_record_advance_allocations - ghi phân bổ chọn của một lần hoàn trả (data-model §3)
   CHỈ TransactionService.recordAdvanceRepay được gọi (SingleWritePathTest), cùng transaction với
   lần ghi giao dịch hoàn trả qua sp_save_transaction.
   p_lines: [{"itemType": "TRANSACTION"|"OPENING", "itemId": "…", "amount": 123}, …]
   --------------------------------------------------------------------- */
DROP PROCEDURE IF EXISTS sp_record_advance_allocations(uuid, uuid, uuid, text, uuid);
CREATE PROCEDURE sp_record_advance_allocations(
    p_family_id uuid, p_advance_account_id uuid, p_repay_transaction_id uuid, p_lines text, p_actor uuid
)
LANGUAGE plpgsql AS $$
DECLARE
    v_acc   accounts%ROWTYPE;
    v_tx    transactions%ROWTYPE;
    v_line  jsonb;
    v_i     int := 0;
    v_type  text;
    v_item  uuid;
    v_amt   bigint;
    v_sum   bigint := 0;
    v_bad   record;
BEGIN
    /* 1-2. Tài khoản tạm ứng của gia đình; khóa dòng (thường đã giữ từ lúc ghi giao dịch hoàn trả) */
    SELECT * INTO v_acc FROM accounts WHERE id = p_advance_account_id FOR UPDATE;
    IF NOT FOUND OR v_acc.family_id <> p_family_id OR v_acc.type <> 'ADVANCE' THEN
        PERFORM fn_raise('ADVANCE_ACCOUNT_NOT_FOUND', 'Không tìm thấy tài khoản tạm ứng');
    END IF;

    /* 3. Giao dịch hoàn trả hợp lệ và chưa có phân bổ */
    SELECT * INTO v_tx FROM transactions WHERE id = p_repay_transaction_id;
    IF NOT FOUND OR v_tx.family_id <> p_family_id OR v_tx.status <> 'ACTIVE'
       OR v_tx.account_to IS DISTINCT FROM p_advance_account_id THEN
        PERFORM fn_raise('ADVANCE_REPAY_INVALID', 'Giao dịch hoàn trả không hợp lệ');
    END IF;
    IF EXISTS (SELECT 1 FROM advance_allocations WHERE repay_transaction_id = p_repay_transaction_id) THEN
        PERFORM fn_raise('ADVANCE_ALLOCATION_EXISTS', 'Lần hoàn trả này đã có phân bổ');
    END IF;

    IF p_lines IS NULL OR jsonb_typeof(p_lines::jsonb) <> 'array' OR jsonb_array_length(p_lines::jsonb) = 0 THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Chưa chọn khoản nào');
    END IF;

    /* 4 + 6. Kiểm tra từng dòng rồi ghi */
    FOR v_line IN SELECT * FROM jsonb_array_elements(p_lines::jsonb)
    LOOP
        v_i := v_i + 1;
        v_type := v_line ->> 'itemType';
        v_item := nullif(v_line ->> 'itemId', '')::uuid;
        v_amt  := (v_line ->> 'amount')::bigint;

        IF v_amt IS NULL OR v_amt <= 0 THEN
            PERFORM fn_raise('AMOUNT_INVALID', 'Số tiền phải > 0');
        END IF;
        IF v_type IS NULL OR v_type NOT IN ('TRANSACTION', 'OPENING') OR v_item IS NULL
           OR NOT EXISTS (SELECT 1 FROM fn_advance_items(p_advance_account_id) i
                          WHERE i.item_type = v_type AND i.item_id = v_item) THEN
            PERFORM fn_raise('ADVANCE_ITEM_INVALID', format('Khoản %s không thuộc tài khoản tạm ứng này', v_item));
        END IF;

        INSERT INTO advance_allocations (family_id, advance_account_id, repay_transaction_id,
                                         item_transaction_id, item_entry_id, amount, line_no, created_by)
        VALUES (p_family_id, p_advance_account_id, p_repay_transaction_id,
                CASE WHEN v_type = 'TRANSACTION' THEN v_item END,
                CASE WHEN v_type = 'OPENING' THEN v_item END,
                v_amt, v_i, p_actor);
        v_sum := v_sum + v_amt;
    END LOOP;

    /* 5. Tổng các dòng = số tiền giao dịch hoàn trả */
    IF v_sum <> v_tx.amount THEN
        PERFORM fn_raise('ADVANCE_REPAY_AMOUNT_MISMATCH',
            format('Tổng các dòng (%s) khác số tiền hoàn trả (%s)', v_sum, v_tx.amount));
    END IF;

    /* 7. Chốt chặn FR-004 (sau khi insert, tính cả dòng mới): phân bổ chọn có hiệu lực <= số gốc */
    SELECT i.item_id, i.amount AS original, s.paid INTO v_bad
    FROM fn_advance_items(p_advance_account_id) i
    JOIN LATERAL (
        SELECT coalesce(sum(a.amount), 0) AS paid
        FROM advance_allocations a
        JOIN transactions r ON r.id = a.repay_transaction_id
                           AND r.status = 'ACTIVE' AND r.account_to = a.advance_account_id
        WHERE a.advance_account_id = p_advance_account_id
          AND ((i.item_type = 'TRANSACTION' AND a.item_transaction_id = i.item_id)
            OR (i.item_type = 'OPENING' AND a.item_entry_id = i.item_id))
    ) s ON true
    WHERE EXISTS (SELECT 1 FROM advance_allocations n
                  WHERE n.repay_transaction_id = p_repay_transaction_id
                    AND (n.item_transaction_id = i.item_id OR n.item_entry_id = i.item_id))
      AND s.paid > i.amount
    LIMIT 1;
    IF FOUND THEN
        PERFORM fn_raise('ADVANCE_ITEM_OVERPAID',
            format('Khoản %s sẽ bị hoàn %s, vượt số tiền %s', v_bad.item_id, v_bad.paid, v_bad.original));
    END IF;
END;
$$;
