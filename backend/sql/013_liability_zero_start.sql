/* =====================================================================
   013 - Khoản nợ bắt đầu từ 0 đồng

   Chạy trên schema đích (mặc định finance1), sau 012, KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/013_liability_zero_start.sql
   Chạy lại được.

   Ví dụ: tạo khoản "Shopee trả sau" với số tiền 0, sau đó mới gắn đơn hàng (thủ công hoặc tự động từ Gmail).
   Trước đây khoản nợ còn lại = 0 luôn là PAID_OFF, nên khoản mới tạo 0 đồng bị coi là "đã tất toán" và
   không chọn được làm đích tự gắn đơn (AutoConfigService chỉ nhận ACTIVE).
   Quy tắc mới: PAID_OFF = đã từng có nợ (số gốc > 0) và còn lại 0. Số gốc = 0 (chưa phát sinh nợ) là ACTIVE.
   sp_create_liability (003) vốn đã bỏ qua biến động INITIAL_PRINCIPAL khi số tiền = 0.
   ===================================================================== */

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
        status = CASE WHEN v_remaining = 0 AND v_principal > 0 THEN 'PAID_OFF' ELSE 'ACTIVE' END
    WHERE id = p_liability;
    PERFORM set_config('finance.ledger_posting', 'off', true);
END;
$$;

CREATE OR REPLACE PROCEDURE sp_create_liability(
    p_id uuid, p_family_id uuid, p_name text, p_creditor_type text, p_principal bigint,
    p_start_date date, p_note text, p_actor uuid
)
LANGUAGE plpgsql AS $$
BEGIN
    IF p_principal IS NULL OR p_principal < 0 THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Số tiền khoản nợ không được âm');
    END IF;

    -- Bắt đầu 0 đồng: ACTIVE ngay; có số gốc: biến động INITIAL_PRINCIPAL làm mới trạng thái.
    INSERT INTO liabilities (id, family_id, name, creditor_type, principal_amount, remaining_amount,
                             start_date, note, status, ledger_ready)
    VALUES (p_id, p_family_id, p_name, p_creditor_type, 0, 0, p_start_date, p_note, 'ACTIVE', true);

    IF p_principal > 0 THEN
        CALL sp_record_liability_movement(
            p_family_id, p_id, 'INITIAL_PRINCIPAL', p_principal,
            to_char(coalesce(p_start_date, current_date), 'YYYY-MM'),
            NULL, NULL, 'MANUAL', p_note, p_actor);
    END IF;
END;
$$;

-- Khoản nợ đã có mà chưa từng phát sinh nợ (số gốc 0) đang bị ghi PAID_OFF: đưa về ACTIVE theo quy tắc mới.
DO $$
DECLARE r record;
BEGIN
    FOR r IN SELECT id FROM liabilities
             WHERE ledger_ready AND status = 'PAID_OFF' AND coalesce(principal_amount, 0) = 0
    LOOP
        PERFORM fn_refresh_liability(r.id);
    END LOOP;
END $$;
