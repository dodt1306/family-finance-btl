/* =====================================================================
   005 - Thu / chi cố định hằng tháng: cấu hình + gợi ý ghi nhận
   Spec: specs/005-recurring-suggestions

   Chạy trên schema đích (mặc định finance1), KHÔNG gắn tên schema:
     PGOPTIONS='-c search_path=finance1' psql -d finance -f backend/sql/005_recurring_suggestions.sql

   Thứ tự: 002_ledger_schema -> 002_ledger_migration -> 003_liability_ledger
           -> 003_liability_migration -> 004_loan_schedule -> FILE NÀY
   Script chạy lại được (idempotent). KHÔNG sửa stored procedure nào của 002/003/004:
   - recurring_items: thêm ngày gợi ý, tháng bắt đầu gợi ý, ghi chú, lưu trữ, version.
   - recurring_decisions: quyết định của người dùng với gợi ý một tháng (ACCEPTED / SKIPPED).
     Gợi ý đang chờ KHÔNG lưu: ứng dụng tính ra mỗi lần đọc (research R2).
   - Giao dịch khi đồng ý vẫn ghi qua sp_save_transaction (source RECURRING).
   ===================================================================== */

/* ---------------------------------------------------------------------
   T005. recurring_items - cột mới
   --------------------------------------------------------------------- */
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS suggestion_day int4 NOT NULL DEFAULT 1;
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS first_suggestion_month text;
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS note text;
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS archived_at timestamptz;
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS version int4 NOT NULL DEFAULT 1;
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE recurring_items ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();

-- Mục có sẵn: chỉ gợi ý từ tháng chạy migration (research R3), không đổ gợi ý các tháng cũ.
UPDATE recurring_items SET first_suggestion_month = to_char(now(), 'YYYY-MM')
WHERE first_suggestion_month IS NULL;
ALTER TABLE recurring_items ALTER COLUMN first_suggestion_month SET NOT NULL;

ALTER TABLE recurring_items DROP CONSTRAINT IF EXISTS ck_ri_day;
ALTER TABLE recurring_items ADD CONSTRAINT ck_ri_day CHECK (suggestion_day BETWEEN 1 AND 31);

CREATE INDEX IF NOT EXISTS idx_ri_family ON recurring_items (family_id) WHERE archived_at IS NULL;

-- Số tiền theo kiểu: chỉ tạo ràng buộc khi dữ liệu cũ hợp lệ (giống uq_tx_recurring_active của 002).
-- IS NOT NULL tường minh: so sánh với NULL cho NULL, CHECK / NOT sẽ bỏ lọt dòng thiếu số tiền.
ALTER TABLE recurring_items DROP CONSTRAINT IF EXISTS ck_ri_amount;
DO $$
DECLARE
    v_bad text;
BEGIN
    SELECT string_agg(name || ' (' || id || ')', ', ') INTO v_bad
    FROM recurring_items
    WHERE NOT ((pattern_type = 'FIXED' AND fixed_amount IS NOT NULL AND fixed_amount > 0 AND cycle_length IS NULL)
            OR (pattern_type = 'CYCLIC' AND fixed_amount IS NULL AND cycle_length IS NOT NULL AND cycle_length BETWEEN 2 AND 12));
    IF v_bad IS NOT NULL THEN
        RAISE WARNING 'Mục cố định có số tiền / chu kỳ không hợp lệ, CHƯA tạo ck_ri_amount: %. Sửa trên màn hình "Thu chi cố định" rồi chạy lại script.', v_bad;
    ELSE
        ALTER TABLE recurring_items ADD CONSTRAINT ck_ri_amount CHECK (
            (pattern_type = 'FIXED' AND fixed_amount IS NOT NULL AND fixed_amount > 0 AND cycle_length IS NULL)
            OR (pattern_type = 'CYCLIC' AND fixed_amount IS NULL AND cycle_length IS NOT NULL AND cycle_length BETWEEN 2 AND 12));
    END IF;
END $$;

-- Cảnh báo: chu kỳ khai báo lệch với số dòng số tiền.
DO $$
DECLARE
    v_bad text;
BEGIN
    SELECT string_agg(i.name || ' (' || i.id || ')', ', ') INTO v_bad
    FROM recurring_items i
    WHERE i.pattern_type = 'CYCLIC'
      AND i.cycle_length IS DISTINCT FROM (
          SELECT count(*) FROM recurring_amount_patterns p WHERE p.recurring_item_id = i.id);
    IF v_bad IS NOT NULL THEN
        RAISE WARNING 'Mục chu kỳ có cycle_length khác số dòng recurring_amount_patterns: %. Mục này không sinh gợi ý cho tới khi được sửa.', v_bad;
    END IF;
END $$;

/* ---------------------------------------------------------------------
   T006. recurring_decisions - quyết định của người dùng với gợi ý (mục, tháng)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS recurring_decisions (
    recurring_item_id uuid        NOT NULL REFERENCES recurring_items (id) ON DELETE CASCADE,
    month             text        NOT NULL CHECK (month ~ '^\d{4}-(0[1-9]|1[0-2])$'),
    family_id         uuid        NOT NULL,
    status            text        NOT NULL CHECK (status IN ('ACCEPTED', 'SKIPPED')),
    transaction_id    uuid        REFERENCES transactions (id),
    version           int4        NOT NULL DEFAULT 1,
    decided_by        uuid,
    decided_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_recurring_decisions PRIMARY KEY (recurring_item_id, month),
    CONSTRAINT ck_rd_link CHECK ((status = 'ACCEPTED') = (transaction_id IS NOT NULL))
);

CREATE INDEX IF NOT EXISTS idx_rd_family_month ON recurring_decisions (family_id, month);
CREATE INDEX IF NOT EXISTS idx_rd_tx ON recurring_decisions (transaction_id);
