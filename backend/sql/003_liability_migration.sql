/* =====================================================================
   003 - Dựng lịch sử biến động cho khoản nợ hiện có (US4; T035, research R9)
   Spec: specs/003-single-ledger-path (FR-014, SC-004)

   Chạy SAU 003_liability_ledger.sql, trên schema đích (mặc định finance1):
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/003_liability_migration.sql

   Khoản nợ chưa chuyển đổi (ledger_ready = false) bị chặn mọi lần trả / gắn / gỡ đơn với lỗi
   LEDGER_MISSING, để cache cũ không bị ghi đè trước khi chuyển đổi (T048).

   Số liệu gốc lấy từ liability_baseline (do 003_liability_ledger.sql chụp từ cache khi khoản nợ
   chưa có biến động nào). Nếu một khoản nợ đã bị ghi biến động trước khi chuyển đổi mà không có
   số liệu gốc, script dừng (LIABILITY_BASELINE_MISSING) và yêu cầu nhập tay từ bản sao lưu.

   Giữ nguyên số còn lại đang lưu (SC-004): phần chênh giữa số lưu và (gốc - đã trả theo sổ cái)
   được ghi thành biến động MIGRATION_ADJUST và liệt kê trong báo cáo cuối file.
   Chạy lại an toàn: chỉ xử lý khoản nợ chưa sẵn sàng (ledger_ready = false).
   ===================================================================== */

DO $$
DECLARE
    l          record;
    o          record;
    v_p0       bigint;
    v_r0       bigint;
    v_attached bigint;
    v_initial  bigint;
    v_paid     bigint;
    v_diff     bigint;
    v_month    text;
    v_missing  text;
    n_liab     int := 0;
BEGIN
    /* 0. Khoản nợ đã chuyển đổi (bản trước) hoặc tạo qua sp_create_liability: chỉ đánh dấu sẵn sàng. */
    UPDATE liabilities li SET ledger_ready = true
    WHERE NOT li.ledger_ready
      AND EXISTS (SELECT 1 FROM liability_movements m
                  WHERE m.liability_id = li.id AND (m.source = 'MIGRATION' OR m.kind = 'INITIAL_PRINCIPAL'));

    /* 1. Khoản nợ đã bị ghi biến động trước khi chuyển đổi mà không có số liệu gốc: cache đã bị ghi đè,
          không suy ra được số gốc / số còn lại cũ. Dừng, không ghi gì; người vận hành nhập số liệu gốc
          từ bản sao lưu trước 003 vào liability_baseline (source = 'MANUAL') rồi chạy lại. */
    SELECT string_agg(format('%s (%s)', li.name, li.id), ', ') INTO v_missing
    FROM liabilities li
    WHERE NOT li.ledger_ready
      AND NOT EXISTS (SELECT 1 FROM liability_baseline b WHERE b.liability_id = li.id)
      AND EXISTS (SELECT 1 FROM liability_movements m WHERE m.liability_id = li.id);
    IF v_missing IS NOT NULL THEN
        RAISE EXCEPTION 'LIABILITY_BASELINE_MISSING: Thiếu số liệu gốc trước 003 cho: %. '
            'Nhập principal / remaining từ bản sao lưu: INSERT INTO liability_baseline '
            '(liability_id, principal_amount, remaining_amount, source) VALUES (..., ..., ..., ''MANUAL''); '
            'rồi chạy lại script này.', v_missing;
    END IF;

    FOR l IN
        SELECT li.*,
               coalesce(b.principal_amount, li.principal_amount, 0) AS p0,
               coalesce(b.remaining_amount, li.remaining_amount, 0) AS r0
        FROM liabilities li
        LEFT JOIN liability_baseline b ON b.liability_id = li.id
        WHERE NOT li.ledger_ready
        ORDER BY li.family_id, li.name
    LOOP
        v_p0 := l.p0;
        v_r0 := l.r0;

        -- Tháng gốc: ngày bắt đầu khoản nợ, hoặc tháng sớm nhất có trả nợ / đơn gắn, hoặc tháng hiện tại.
        v_month := coalesce(
            to_char(l.start_date, 'YYYY-MM'),
            (SELECT min(closing_month) FROM ledger_entries WHERE liability_id = l.id),
            (SELECT to_char(min(order_date), 'YYYY-MM') FROM orders WHERE liabilities_id = l.id),
            to_char(current_date, 'YYYY-MM'));

        -- (1) Đơn đang gắn mà CHƯA có biến động gắn (đơn gắn từ trước 003) -> ORDER_ATTACH.
        --     Đơn đã gắn qua ứng dụng sau khi triển khai 003 đã có biến động riêng: giữ nguyên, không tính lại.
        v_attached := 0;
        FOR o IN
            SELECT od.id, od.order_id, od.order_date, od.created_at, od.total_payment FROM orders od
            WHERE od.liabilities_id = l.id AND coalesce(od.total_payment, 0) > 0
              AND NOT EXISTS (
                  SELECT 1 FROM liability_movements a
                  WHERE a.liability_id = l.id AND a.kind = 'ORDER_ATTACH' AND a.order_id = od.id
                    AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id))
            ORDER BY od.order_date NULLS LAST, od.id
        LOOP
            INSERT INTO liability_movements (family_id, liability_id, kind, amount, effective_month,
                                             order_id, source, note)
            VALUES (l.family_id, l.id, 'ORDER_ATTACH', o.total_payment,
                    to_char(coalesce(o.order_date, o.created_at, now()), 'YYYY-MM'),
                    o.id, 'MIGRATION', 'Chuyển đổi: đơn ' || coalesce(o.order_id, o.id::text));
            v_attached := v_attached + o.total_payment;
        END LOOP;

        -- (2) Phần gốc không đến từ đơn gắn trước 003 -> INITIAL_PRINCIPAL (có thể <= 0 với dữ liệu cũ)
        v_initial := v_p0 - v_attached;
        IF v_initial <> 0 THEN
            INSERT INTO liability_movements (family_id, liability_id, kind, amount, effective_month, source, note)
            VALUES (l.family_id, l.id, 'INITIAL_PRINCIPAL', v_initial, v_month, 'MIGRATION',
                    'Chuyển đổi: số gốc ban đầu');
        END IF;

        -- (3) Giữ nguyên số còn lại trước 003 (cộng các đơn gắn sau triển khai, nếu có)
        v_paid := fn_liability_paid(l.id);
        v_diff := v_r0 - (v_p0 - v_paid);
        IF v_diff <> 0 THEN
            INSERT INTO liability_movements (family_id, liability_id, kind, amount, effective_month, source, note)
            VALUES (l.family_id, l.id, 'MIGRATION_ADJUST', v_diff, v_month, 'MIGRATION',
                    'Điều chỉnh chuyển đổi: số còn lại đang lưu khác (gốc - đã trả theo sổ cái)');
        END IF;

        -- (4) Sẵn sàng + cache + trạng thái
        UPDATE liabilities SET ledger_ready = true WHERE id = l.id;
        PERFORM fn_refresh_liability(l.id);
        n_liab := n_liab + 1;

        RAISE NOTICE 'Khoản nợ "%": gốc %, đơn gắn trước 003 %, đã trả (sổ cái) %, còn lại trước 003 %, chênh % -> còn lại %',
            l.name, v_p0, v_attached, v_paid, v_r0, v_diff, fn_liability_remaining(l.id);
    END LOOP;

    RAISE NOTICE 'Đã dựng lịch sử cho % khoản nợ', n_liab;
END $$;

/* =====================================================================
   Báo cáo chuyển đổi - chỉ đọc, chạy lại được bất kỳ lúc nào.
   ===================================================================== */

-- (a) Đối soát khoản nợ: kỳ vọng KHÔNG có dòng nào
SELECT liability_id, name, cached_remaining, ledger_remaining, diff
FROM v_liability_reconciliation
WHERE diff <> 0
ORDER BY family_id, name;

-- (b) Các biến động điều chỉnh chuyển đổi (phần chênh đã giữ lại, SC-004)
SELECT l.name, m.amount AS diff, m.effective_month, m.created_at
FROM liability_movements m
JOIN liabilities l ON l.id = m.liability_id
WHERE m.kind = 'MIGRATION_ADJUST'
ORDER BY l.family_id, l.name;

-- (c) Số gốc ban đầu <= 0 (gốc cũ nhỏ hơn tổng đơn đang gắn) - nên xem lại dữ liệu
SELECT l.name, m.amount
FROM liability_movements m
JOIN liabilities l ON l.id = m.liability_id
WHERE m.kind = 'INITIAL_PRINCIPAL' AND m.amount <= 0;

-- (d) Đơn gắn khoản nợ nhưng không có số tiền (bị bỏ qua khi chuyển đổi)
SELECT id, order_id, liabilities_id, total_payment
FROM orders
WHERE liabilities_id IS NOT NULL AND coalesce(total_payment, 0) <= 0;
