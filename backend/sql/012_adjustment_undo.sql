/* =====================================================================
   012 - Hoàn tác điều chỉnh kỳ trước

   Chạy trên schema đích (mặc định finance1), sau 011, KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/012_adjustment_undo.sql
   Chạy lại được.

   Điều chỉnh (002 US4, fn_adjust_transaction) ghi bút toán ADJUSTMENT đảo giao dịch gốc vào tháng
   đang mở, chuyển gốc sang VOIDED và (tùy chọn) tạo giao dịch thay thế. Hoàn tác vẫn chỉ ghi thêm:
     - giao dịch thay thế còn ACTIVE -> REVERSAL + VOIDED (giống sp_delete_transaction);
     - ghi lại giao dịch gốc bằng bút toán ADJUSTMENT KHÔNG đảo (reverses_entry_id NULL,
       adjusts_transaction_id = transaction_id = gốc) vào CÙNG tháng của bút toán điều chỉnh,
       nên "điều chỉnh kỳ trước" của tháng đó trở về như trước; gốc -> ACTIVE.
   Bút toán ghi lại không đảo bút toán đảo (tránh đảo của đảo): mọi chỗ tính dấu theo
   reverses_entry_id (fn_month_summary, nợ, quỹ) cho kết quả đúng mà không phải sửa. Nó trở thành
   entry hiệu lực của gốc (fn_effective_entry), nên gốc lại điều chỉnh / sửa / hủy được như cũ.
   ===================================================================== */

/* ---------------------------------------------------------------------
   Bút toán ADJUSTMENT đảo đang hiệu lực của giao dịch: chính là entry mới nhất của giao dịch.
   NULL khi giao dịch chưa từng điều chỉnh, đã hoàn tác, hoặc bị hủy theo cách khác.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_live_adjustment_entry(p_tx uuid) RETURNS uuid
LANGUAGE sql STABLE AS $$
    SELECT e.id
    FROM (SELECT id, kind, reverses_entry_id FROM ledger_entries
          WHERE transaction_id = p_tx
          ORDER BY transaction_version DESC, created_at DESC
          LIMIT 1) e
    WHERE e.kind = 'ADJUSTMENT' AND e.reverses_entry_id IS NOT NULL;
$$;

/* ---------------------------------------------------------------------
   sp_undo_adjustment - hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc p_id.
     - Lý do bắt buộc. Tháng của bút toán điều chỉnh (và tháng của giao dịch thay thế) phải đang mở.
     - Lần hoàn trả tạm ứng có phân bổ chọn (011) không hoàn tác được: phân bổ sẽ tính lại hai lần.
     - Kiểm tra số dư âm như khi sửa (FR-012): ghi lại một khoản chi có thể làm tài khoản âm.
   --------------------------------------------------------------------- */
DROP PROCEDURE IF EXISTS sp_undo_adjustment(uuid, uuid, uuid, text, text, int4);

CREATE PROCEDURE sp_undo_adjustment(
    p_id uuid, p_family_id uuid, p_actor uuid, p_reason text,
    p_idempotency_key text DEFAULT NULL, p_expected_version int4 DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_orig     transactions%ROWTYPE;
    v_rep      transactions%ROWTYPE;
    v_adj      ledger_entries%ROWTYPE;
    v_has_rep  boolean;
    v_rep_last uuid;
    v_first    text;
    v_last     text;
    v_entries  uuid[] := '{}';
BEGIN
    IF p_reason IS NULL OR btrim(p_reason) = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Hoàn tác điều chỉnh phải có lý do');
    END IF;

    -- Thứ tự khóa giống sp_save_transaction: family (chia sẻ) -> hàng giao dịch -> kỳ -> tài khoản.
    PERFORM fn_lock_family(p_family_id, false);

    SELECT * INTO v_orig FROM transactions WHERE id = p_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_id));
    END IF;
    IF v_orig.family_id <> p_family_id THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;

    -- Gửi lại cùng yêu cầu (sau khi đã chờ khóa hàng): không ghi thêm.
    IF p_idempotency_key IS NOT NULL AND EXISTS (
        SELECT 1 FROM ledger_entries WHERE family_id = p_family_id AND idempotency_key = p_idempotency_key
    ) THEN
        RETURN;
    END IF;

    IF p_expected_version IS NOT NULL AND p_expected_version <> v_orig.version THEN
        PERFORM fn_raise('TX_VERSION_CONFLICT', 'Giao dịch đã bị thay đổi. Hãy tải lại.');
    END IF;
    SELECT * INTO v_adj FROM ledger_entries WHERE id = fn_live_adjustment_entry(p_id);
    IF v_orig.status <> 'VOIDED' OR v_adj.id IS NULL THEN
        PERFORM fn_raise('ADJUSTMENT_NOT_FOUND', 'Giao dịch không có điều chỉnh nào đang hiệu lực để hoàn tác');
    END IF;
    IF EXISTS (SELECT 1 FROM advance_allocations WHERE repay_transaction_id = p_id) THEN
        PERFORM fn_raise('ADVANCE_REPAY_IMMUTABLE',
            'Lần hoàn trả này đã gắn với các khoản tạm ứng; không hoàn tác được, hãy ghi lần hoàn trả mới');
    END IF;
    IF v_orig.recurring_item_id IS NOT NULL AND EXISTS (
        SELECT 1 FROM transactions
        WHERE recurring_item_id = v_orig.recurring_item_id AND closing_month = v_orig.closing_month
          AND status = 'ACTIVE' AND id <> p_id
    ) THEN
        PERFORM fn_raise('DUPLICATE_RECURRING',
            format('Tháng %s đã có giao dịch khác cho khoản cố định này', v_orig.closing_month));
    END IF;

    -- Giao dịch thay thế còn hiệu lực (tối đa một: gốc chỉ có một điều chỉnh sống tại một thời điểm).
    SELECT * INTO v_rep FROM transactions
    WHERE adjusts_transaction_id = p_id AND status = 'ACTIVE' AND family_id = p_family_id
    ORDER BY created_at DESC LIMIT 1
    FOR UPDATE;
    v_has_rep := FOUND;

    v_first := CASE WHEN v_has_rep THEN least(v_adj.closing_month, v_rep.closing_month) ELSE v_adj.closing_month END;
    v_last  := CASE WHEN v_has_rep THEN greatest(v_adj.closing_month, v_rep.closing_month) ELSE v_adj.closing_month END;
    IF fn_period_locked(p_family_id, v_first) THEN
        PERFORM fn_raise('PERIOD_CLOSED',
            format('Tháng %s đã chốt nên không hoàn tác được điều chỉnh này; hãy mở lại tháng đó trước', v_first));
    END IF;
    -- Khóa kỳ theo thứ tự tháng để tránh deadlock (như sp_save_transaction).
    PERFORM fn_assert_period_open(p_family_id, v_first);
    IF v_last <> v_first THEN
        PERFORM fn_assert_period_open(p_family_id, v_last);
    END IF;

    IF v_has_rep THEN
        v_rep_last := fn_effective_entry(v_rep.id);
        IF v_rep_last IS NULL THEN
            PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch thay thế chưa có trong sổ cái');
        END IF;
        v_entries := v_entries || fn_post_entry(
            p_family_id, v_rep.id, v_rep.version + 1, 'REVERSAL', v_rep_last, v_rep.adjusts_transaction_id,
            v_rep.type, v_rep.date, v_rep.closing_month, v_rep.amount,
            v_rep.account_from, v_rep.account_to, v_rep.fund_id, v_rep.liability_id, v_rep.recurring_item_id,
            v_rep.owner_type, v_rep.source, v_rep.note, p_reason, NULL, p_actor);
        UPDATE transactions SET
            status = 'VOIDED', version = v_rep.version + 1,
            voided_at = now(), voided_by = p_actor, updated_by = p_actor, updated_at = now()
        WHERE id = v_rep.id;
    END IF;

    v_entries := v_entries || fn_post_entry(
        p_family_id, p_id, v_orig.version + 1, 'ADJUSTMENT', NULL, p_id,
        v_orig.type, v_adj.date, v_adj.closing_month, v_orig.amount,
        v_orig.account_from, v_orig.account_to, v_orig.fund_id, v_orig.liability_id, v_orig.recurring_item_id,
        v_orig.owner_type, 'ADJUSTMENT', v_orig.note, p_reason, p_idempotency_key, p_actor);
    UPDATE transactions SET
        status = 'ACTIVE', version = v_orig.version + 1,
        voided_at = NULL, voided_by = NULL, updated_by = p_actor, updated_at = now()
    WHERE id = p_id;

    PERFORM fn_check_negative(v_entries);
END;
$$;

/* ---------------------------------------------------------------------
   011 fn_advance_current_item: sau khi hoàn tác, gốc ACTIVE còn thay thế VOIDED ở sâu hơn trong chuỗi.
   Ưu tiên giao dịch ACTIVE (chuỗi có tối đa một), rồi mới tới độ sâu; NULL nếu cả chuỗi đã hủy.
   --------------------------------------------------------------------- */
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
    ORDER BY (status = 'ACTIVE') DESC, depth DESC
    LIMIT 1;
$$;
