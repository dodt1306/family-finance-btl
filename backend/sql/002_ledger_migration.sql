/* =====================================================================
   002 - Chuyển dữ liệu cũ vào sổ cái (User Story 5; T053, T074, T083)
   Spec: specs/002-insert-only-ledger (FR-020, SC-006; research R8)

   Chạy SAU 002_ledger_schema.sql, trên schema đích (mặc định finance1):
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/002_ledger_migration.sql

   Luôn chạy trên bản sao trước, sao lưu DB thật trước khi chạy lần đầu.
   Không triển khai bản build mới lên DB có dữ liệu cũ khi chưa chạy script này:
   sửa/hủy giao dịch cũ sẽ trả lỗi LEDGER_MISSING.

   Chạy lại an toàn (T074): chỉ chuyển giao dịch CHƯA có bút toán nào, và chênh lệch được tính
   trên toàn bộ dòng sổ cái hiện có, nên lần chạy sau không sinh thêm bút toán.
   Không tự sửa dữ liệu bất thường: số dư âm và định kỳ nghi trùng chỉ được liệt kê.
   ===================================================================== */

DO $$
DECLARE
    r         record;
    v_from    uuid;
    v_to      uuid;
    v_month   text;
    v_diff    bigint;
    v_bad     text;
    n_tx      int := 0;
    n_opening int := 0;
BEGIN
    /* 0. Dữ liệu không chuyển được: thiếu tài khoản theo loại (sau khi suy ra từ quỹ). Dừng, không ghi gì. */
    SELECT string_agg(t.id::text || ' ' || t.type || ' ' || t.closing_month, ', ') INTO v_bad
    FROM transactions t
    LEFT JOIN funds f ON f.id = t.fund_id
    WHERE t.status = 'ACTIVE'
      AND NOT EXISTS (SELECT 1 FROM ledger_entries e WHERE e.transaction_id = t.id)
      AND (   (t.type = 'INCOME'   AND coalesce(t.account_to, f.account_id) IS NULL)
           OR (t.type = 'EXPENSE'  AND coalesce(t.account_from, f.account_id) IS NULL)
           OR (t.type = 'TRANSFER' AND (t.account_from IS NULL OR coalesce(t.account_to, f.account_id) IS NULL)));
    IF v_bad IS NOT NULL THEN
        RAISE EXCEPTION 'MIGRATION_INVALID_DATA: Giao dịch thiếu tài khoản, sửa rồi chạy lại: %', v_bad;
    END IF;

    /* 1. Mỗi giao dịch chưa có bút toán -> một bút toán ORIGINAL, giữ nguyên ngày, tháng hạch toán,
          số tiền, tài khoản, nguồn, ghi chú. Không cập nhật số dư cache, không kiểm tra âm.
          Khoản chi chỉ sinh dòng ở tài khoản nguồn (account_to bị bỏ qua, spec FR-012). */
    FOR r IN
        SELECT t.*, f.account_id AS fund_account
        FROM transactions t
        LEFT JOIN funds f ON f.id = t.fund_id
        WHERE t.status = 'ACTIVE'
          AND NOT EXISTS (SELECT 1 FROM ledger_entries e WHERE e.transaction_id = t.id)
        ORDER BY t.closing_month, t.date, t.id
    LOOP
        v_from := CASE WHEN r.type = 'INCOME'  THEN NULL ELSE coalesce(r.account_from, r.fund_account) END;
        v_to   := CASE WHEN r.type = 'EXPENSE' THEN NULL ELSE coalesce(r.account_to, r.fund_account) END;

        PERFORM fn_post_entry(r.family_id, r.id, r.version, 'ORIGINAL', NULL, NULL,
                              r.type, r.date, r.closing_month, r.amount,
                              v_from, v_to, r.fund_id, r.liability_id, r.recurring_item_id,
                              r.owner_type, r.source, r.note, NULL, NULL, r.created_by, false);
        n_tx := n_tx + 1;
    END LOOP;

    /* 2. Mỗi tài khoản: chênh = số dư đang lưu - tổng dòng sổ cái. Khác 0 -> bút toán OPENING
          (nguồn MIGRATION) tại tháng sớm nhất có dữ liệu của gia đình, như một khoản số dư đầu kỳ
          (không tính vào thu/chi). Gia đình chưa có dữ liệu -> tháng hiện tại. Tháng đã khóa ->
          tháng mở đầu tiên sau tháng chốt muộn nhất. */
    FOR r IN
        SELECT a.id, a.family_id, a.name, coalesce(a.balance, 0) AS balance,
               coalesce((SELECT sum(l.amount) FROM ledger_lines l WHERE l.account_id = a.id), 0) AS ledger
        FROM accounts a
        ORDER BY a.family_id, a.name
    LOOP
        v_diff := r.balance - r.ledger;
        CONTINUE WHEN v_diff = 0;

        v_month := coalesce((SELECT min(closing_month) FROM ledger_entries WHERE family_id = r.family_id),
                            to_char(current_date, 'YYYY-MM'));
        IF fn_period_locked(r.family_id, v_month) THEN
            v_month := to_char(to_date(fn_latest_closed_month(r.family_id) || '-01', 'YYYY-MM-DD')
                               + interval '1 month', 'YYYY-MM');
        END IF;

        PERFORM fn_post_entry(r.family_id, NULL, NULL, 'OPENING', NULL, NULL,
                              'OPENING', to_date(v_month || '-01', 'YYYY-MM-DD'), v_month, abs(v_diff),
                              CASE WHEN v_diff < 0 THEN r.id END, CASE WHEN v_diff > 0 THEN r.id END,
                              NULL, NULL, NULL, NULL, 'MIGRATION', 'Điều chỉnh chuyển đổi', 'Điều chỉnh chuyển đổi',
                              NULL, NULL, false);
        n_opening := n_opening + 1;
        RAISE NOTICE 'OPENING  %: số dư lưu %, tổng lịch sử %, chênh % -> tháng %',
            r.name, r.balance, r.ledger, v_diff, v_month;
    END LOOP;

    /* 3. Kỳ OPEN cho mọi tháng có dữ liệu (các tháng cũ chốt lần lượt theo FR-017) */
    INSERT INTO accounting_periods (family_id, month, status, updated_at)
    SELECT DISTINCT family_id, closing_month, 'OPEN', now() FROM ledger_entries
    ON CONFLICT (family_id, month) DO NOTHING;

    /* 4. Bản chốt cũ (trước sổ cái, closed_at null) không còn hiệu lực; giữ lại, không xóa */
    UPDATE monthly_closing SET
        status = 'SUPERSEDED', closed = false, superseded_at = now(), superseded_reason = 'pre-ledger'
    WHERE status = 'ACTIVE' AND closed_at IS NULL;

    RAISE NOTICE 'Đã chuyển % giao dịch vào sổ cái, ghi % bút toán OPENING', n_tx, n_opening;
END $$;

/* =====================================================================
   Báo cáo chuyển đổi (T083) - chỉ đọc, chạy lại được bất kỳ lúc nào.
   ===================================================================== */

-- (a) Đối soát: kỳ vọng KHÔNG có dòng nào (số dư cache = tổng sổ cái)
SELECT account_id, account_name, cached_balance, ledger_balance, diff
FROM v_account_reconciliation
WHERE diff <> 0
ORDER BY family_id, account_name;

-- (b) Các bút toán OPENING đã ghi để bù chênh lệch (SC-006)
SELECT e.family_id, e.closing_month, a.name AS account_name, l.amount AS diff, e.created_at
FROM ledger_entries e
JOIN ledger_lines l ON l.entry_id = e.id
JOIN accounts a ON a.id = l.account_id
WHERE e.kind = 'OPENING' AND e.source = 'MIGRATION'
ORDER BY e.family_id, a.name;

-- (c) Tài khoản không phải ứng trước đang âm: người dùng tự bù bằng giao dịch nạp (spec US5 AS4)
SELECT family_id, name, type, balance
FROM accounts
WHERE balance < 0 AND fn_account_group(type) <> 'ADVANCE'
ORDER BY family_id, name;

-- (d) Giao dịch định kỳ nghi trùng (không gắn mục định kỳ): người dùng tự hủy qua giao diện
SELECT family_id, closing_month, note, amount, count(*) AS so_ban
FROM transactions
WHERE source = 'RECURRING' AND recurring_item_id IS NULL AND status = 'ACTIVE'
GROUP BY family_id, closing_month, note, amount
HAVING count(*) > 1
ORDER BY family_id, closing_month;
