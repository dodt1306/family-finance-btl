/* =====================================================================
   008 — Dashboard biểu đồ tài chính gia đình
   ---------------------------------------------------------------------
   Chạy SAU 007_accounts_funds.sql. Chạy lại được (CREATE ... IF NOT EXISTS /
   CREATE OR REPLACE). Không gắn tên schema: chạy với search_path = finance1.

   Nội dung:
     1. Hàm chỉ đọc cho dòng tiền (một công thức duy nhất — research R4):
        fn_month_flow_items, fn_month_flow
     2. Hàm chỉ đọc cho chuỗi số dư (research R5):
        fn_account_balance_series, fn_fund_balance_series, fn_liability_balance_series
     3. Bảng cấu hình dashboard của gia đình (research R7):
        dashboard_configs, dashboard_config_revisions (+ trigger chặn UPDATE)

   Không sửa bảng tiền hiện có, không sửa sp_save_transaction, không ghi sổ.
   ===================================================================== */


/* ---------------------------------------------------------------------
   1.1 fn_month_flow_items — phân loại từng giao dịch vào đúng một nhóm dòng tiền.

   Nguồn: transactions ACTIVE, source RECURRING / MANUAL (như tiêu đề trang Chi tiết
   tháng), theo closing_month. Nhóm tài khoản theo fn_account_group (002).

   bucket:
     INCOME         type = INCOME
     DEBT           gắn khoản nợ (mọi type trừ INCOME)
     EXP_FIXED      EXPENSE, không gắn nợ, source RECURRING
     EXP_MANUAL     EXPENSE, không gắn nợ, source MANUAL
     ADVANCE        MANUAL tới tài khoản ADVANCE, không gắn nợ
     ALLOC_FUND     TRANSFER gắn quỹ
     ALLOC_SAVINGS  TRANSFER không gắn quỹ, từ nhóm khác RESERVE vào RESERVE
     WITHDRAWAL     TRANSFER không gắn quỹ, từ RESERVE ra tài khoản chi tiêu
     (NULL)         chuyển nội bộ, không tính ở đâu — bị lọc bỏ

   Khác biệt có chủ đích so với cách tự cộng cũ ở useMonth.js: research R4 (4 trường hợp).
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_month_flow_items(p_family uuid, p_from text, p_to text)
RETURNS TABLE (
    month             text,
    tx_date           date,
    bucket            text,
    amount            bigint,
    owner_type        text,
    fund_id           uuid,
    recurring_item_id uuid,
    account_from      uuid,
    account_to        uuid
)
LANGUAGE sql STABLE AS $$
    SELECT x.closing_month, x.date, x.bucket, x.amount, x.owner_type, x.fund_id,
           x.recurring_item_id, x.account_from, x.account_to
    FROM (
        SELECT t.closing_month, t.date, t.amount, t.owner_type, t.fund_id, t.recurring_item_id,
               t.account_from, t.account_to,
               CASE
                   WHEN t.type = 'INCOME' THEN 'INCOME'
                   WHEN t.liability_id IS NOT NULL THEN 'DEBT'
                   WHEN t.type = 'EXPENSE' AND t.source = 'RECURRING' THEN 'EXP_FIXED'
                   WHEN t.type = 'EXPENSE' THEN 'EXP_MANUAL'
                   WHEN t.source = 'MANUAL' AND at.type = 'ADVANCE' THEN 'ADVANCE'
                   WHEN t.type = 'TRANSFER' AND t.fund_id IS NOT NULL THEN 'ALLOC_FUND'
                   WHEN t.type = 'TRANSFER'
                        AND fn_account_group(af.type) <> 'RESERVE'
                        AND fn_account_group(at.type) = 'RESERVE' THEN 'ALLOC_SAVINGS'
                   WHEN t.type = 'TRANSFER'
                        AND fn_account_group(af.type) = 'RESERVE'
                        AND fn_account_group(at.type) NOT IN ('RESERVE', 'ADVANCE') THEN 'WITHDRAWAL'
                   ELSE NULL
               END AS bucket
        FROM transactions t
        LEFT JOIN accounts af ON af.id = t.account_from
        LEFT JOIN accounts at ON at.id = t.account_to
        WHERE t.family_id = p_family
          AND t.status = 'ACTIVE'
          AND t.source IN ('RECURRING', 'MANUAL')
          AND t.closing_month BETWEEN p_from AND p_to
    ) x
    WHERE x.bucket IS NOT NULL;
$$;


/* ---------------------------------------------------------------------
   1.2 fn_month_flow — tổng theo tháng (một dòng mỗi tháng, kể cả tháng 0).
   Dùng cho tiêu đề trang Chi tiết tháng (summary.flow) và chỉ số theo thời gian.
   p_owner: lọc theo người chi (NULL = tất cả). Mua trả sau / lãi vay không lọc theo người.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_month_flow(p_family uuid, p_from text, p_to text, p_owner text[] DEFAULT NULL)
RETURNS TABLE (
    month                  text,
    income                 bigint,
    expense_fixed          bigint,
    expense_manual         bigint,
    debt_payment           bigint,
    advance_repay          bigint,
    expense                bigint,
    allocation_fund        bigint,
    allocation_savings     bigint,
    allocation             bigint,
    withdrawal             bigint,
    net_allocation         bigint,
    remaining              bigint,
    credit_purchases       bigint,
    remaining_after_credit bigint,
    loan_interest          bigint
)
LANGUAGE sql STABLE AS $$
    WITH months AS (
        SELECT to_char(m, 'YYYY-MM') AS month
        FROM generate_series(to_date(p_from || '-01', 'YYYY-MM-DD'),
                             to_date(p_to   || '-01', 'YYYY-MM-DD'),
                             interval '1 month') m
    ),
    agg AS (
        SELECT i.month,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'INCOME'), 0)        AS income,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'EXP_FIXED'), 0)     AS expense_fixed,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'EXP_MANUAL'), 0)    AS expense_manual,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'DEBT'), 0)          AS debt_payment,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'ADVANCE'), 0)       AS advance_repay,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'ALLOC_FUND'), 0)    AS allocation_fund,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'ALLOC_SAVINGS'), 0) AS allocation_savings,
               coalesce(sum(i.amount) FILTER (WHERE i.bucket = 'WITHDRAWAL'), 0)    AS withdrawal
        FROM fn_month_flow_items(p_family, p_from, p_to) i
        WHERE p_owner IS NULL OR i.owner_type = ANY (p_owner)
        GROUP BY i.month
    ),
    credit AS (
        SELECT a.effective_month AS month, sum(a.amount) AS amt
        FROM liability_movements a
        WHERE a.family_id = p_family
          AND a.kind = 'ORDER_ATTACH'
          AND a.effective_month BETWEEN p_from AND p_to
          AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id)
        GROUP BY a.effective_month
    ),
    base AS (
        SELECT ms.month,
               coalesce(a.income, 0)             AS income,
               coalesce(a.expense_fixed, 0)      AS expense_fixed,
               coalesce(a.expense_manual, 0)     AS expense_manual,
               coalesce(a.debt_payment, 0)       AS debt_payment,
               coalesce(a.advance_repay, 0)      AS advance_repay,
               coalesce(a.allocation_fund, 0)    AS allocation_fund,
               coalesce(a.allocation_savings, 0) AS allocation_savings,
               coalesce(a.withdrawal, 0)         AS withdrawal,
               coalesce(c.amt, 0)                AS credit_purchases
        FROM months ms
        LEFT JOIN agg a    ON a.month = ms.month
        LEFT JOIN credit c ON c.month = ms.month
    )
    SELECT b.month,
           b.income::bigint,
           b.expense_fixed::bigint,
           b.expense_manual::bigint,
           b.debt_payment::bigint,
           b.advance_repay::bigint,
           (b.expense_fixed + b.expense_manual + b.debt_payment + b.advance_repay)::bigint,
           b.allocation_fund::bigint,
           b.allocation_savings::bigint,
           (b.allocation_fund + b.allocation_savings)::bigint,
           b.withdrawal::bigint,
           (b.allocation_fund + b.allocation_savings - b.withdrawal)::bigint,
           (b.income - (b.expense_fixed + b.expense_manual + b.debt_payment + b.advance_repay)
                     - (b.allocation_fund + b.allocation_savings))::bigint,
           b.credit_purchases::bigint,
           (b.income - (b.expense_fixed + b.expense_manual + b.debt_payment + b.advance_repay)
                     - (b.allocation_fund + b.allocation_savings) - b.credit_purchases)::bigint,
           coalesce(fn_loan_interest_month(p_family, b.month), 0)::bigint
    FROM base b
    ORDER BY b.month;
$$;


/* ---------------------------------------------------------------------
   2.1 fn_account_balance_series — số dư cuối tháng từng tài khoản.
   Tháng có bản chốt ACTIVE (closed_at IS NOT NULL) lấy closing_balance của bản chốt;
   tháng khác = Σ ledger_lines có closing_month ≤ tháng. Không trả tháng > p_until
   (tháng hiện tại theo đồng hồ ứng dụng).
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_account_balance_series(p_family uuid, p_from text, p_to text, p_until text)
RETURNS TABLE (month text, account_id uuid, account_type text, balance bigint)
LANGUAGE sql STABLE AS $$
    WITH months AS (
        SELECT to_char(m, 'YYYY-MM') AS month
        FROM generate_series(to_date(p_from || '-01', 'YYYY-MM-DD'),
                             to_date(least(p_to, p_until) || '-01', 'YYYY-MM-DD'),
                             interval '1 month') m
    ),
    acc AS (
        SELECT a.id, a.type FROM accounts a WHERE a.family_id = p_family
    ),
    lines AS (
        SELECT ll.account_id, ll.closing_month, sum(ll.amount) AS amt
        FROM ledger_lines ll
        WHERE ll.family_id = p_family
          AND ll.closing_month <= least(p_to, p_until)
        GROUP BY ll.account_id, ll.closing_month
    ),
    snap AS (
        SELECT mc.month, b.account_id, b.closing_balance
        FROM monthly_closing mc
        JOIN monthly_closing_balances b ON b.closing_id = mc.id
        WHERE mc.family_id = p_family
          AND mc.status = 'ACTIVE'
          AND mc.closed_at IS NOT NULL
    )
    SELECT ms.month, a.id, a.type,
           coalesce(
               (SELECT s.closing_balance FROM snap s WHERE s.month = ms.month AND s.account_id = a.id LIMIT 1),
               (SELECT sum(l.amt) FROM lines l WHERE l.account_id = a.id AND l.closing_month <= ms.month),
               0)::bigint
    FROM months ms
    CROSS JOIN acc a
    ORDER BY ms.month, a.id;
$$;


/* ---------------------------------------------------------------------
   2.2 fn_fund_balance_series — số dư cuối tháng từng quỹ (công thức fn_fund_balance của
   007, giới hạn closing_month ≤ tháng), kèm dòng fund_id = NULL cho phần chưa phân bổ
   của mỗi tài khoản có quỹ hoặc loại FUND.
   Bất biến: Σ quỹ + chưa phân bổ = số dư tài khoản (data-model §3.5).
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_fund_balance_series(p_family uuid, p_from text, p_to text, p_until text)
RETURNS TABLE (month text, fund_id uuid, account_id uuid, fund_type text, balance bigint)
LANGUAGE sql STABLE AS $$
    WITH months AS (
        SELECT to_char(m, 'YYYY-MM') AS month
        FROM generate_series(to_date(p_from || '-01', 'YYYY-MM-DD'),
                             to_date(least(p_to, p_until) || '-01', 'YYYY-MM-DD'),
                             interval '1 month') m
    ),
    f AS (
        SELECT fu.id, fu.account_id, fu.type FROM funds fu WHERE fu.family_id = p_family
    ),
    led AS (
        SELECT le.fund_id, ll.closing_month, sum(ll.amount) AS amt
        FROM ledger_entries le
        JOIN funds fu        ON fu.id = le.fund_id
        JOIN ledger_lines ll ON ll.entry_id = le.id AND ll.account_id = fu.account_id
        WHERE fu.family_id = p_family
        GROUP BY le.fund_id, ll.closing_month
    ),
    mov AS (
        SELECT fm.to_fund_id AS fund_id, fm.closing_month, sum(fm.amount) AS amt
        FROM fund_movements fm
        WHERE fm.family_id = p_family AND fm.to_fund_id IS NOT NULL
        GROUP BY fm.to_fund_id, fm.closing_month
        UNION ALL
        SELECT fm.from_fund_id, fm.closing_month, -sum(fm.amount)
        FROM fund_movements fm
        WHERE fm.family_id = p_family AND fm.from_fund_id IS NOT NULL
        GROUP BY fm.from_fund_id, fm.closing_month
    ),
    fund_rows AS (
        SELECT ms.month, f.id AS fund_id, f.account_id, f.type AS fund_type,
               (coalesce((SELECT sum(l.amt) FROM led l WHERE l.fund_id = f.id AND l.closing_month <= ms.month), 0)
              + coalesce((SELECT sum(m.amt) FROM mov m WHERE m.fund_id = f.id AND m.closing_month <= ms.month), 0)
               )::bigint AS balance
        FROM months ms CROSS JOIN f
    ),
    fund_accounts AS (
        SELECT DISTINCT f.account_id FROM f
        UNION
        SELECT a.id FROM accounts a WHERE a.family_id = p_family AND a.type = 'FUND'
    ),
    acc_bal AS (
        SELECT s.month, s.account_id, s.balance
        FROM fn_account_balance_series(p_family, p_from, p_to, p_until) s
        WHERE s.account_id IN (SELECT account_id FROM fund_accounts)
    )
    SELECT r.month, r.fund_id, r.account_id, r.fund_type, r.balance FROM fund_rows r
    UNION ALL
    SELECT ab.month, NULL::uuid, ab.account_id, NULL::text,
           (ab.balance - coalesce((SELECT sum(r.balance) FROM fund_rows r
                                   WHERE r.month = ab.month AND r.account_id = ab.account_id), 0))::bigint
    FROM acc_bal ab
    ORDER BY 1, 3, 2;
$$;


/* ---------------------------------------------------------------------
   2.3 fn_liability_balance_series — dư nợ / đã trả theo tháng của mọi khoản nợ,
   ghép fn_liability_progress (003). Không trả tháng > p_until.
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_liability_balance_series(p_family uuid, p_from text, p_to text, p_until text)
RETURNS TABLE (month text, liability_id uuid, creditor_type text, remaining bigint, paid bigint)
LANGUAGE sql STABLE AS $$
    SELECT p.month, l.id, l.creditor_type, p.remaining, p.paid
    FROM liabilities l
    CROSS JOIN LATERAL fn_liability_progress(l.id, p_from, least(p_to, p_until)) p
    WHERE l.family_id = p_family
    ORDER BY p.month, l.id;
$$;


/* ---------------------------------------------------------------------
   3. Cấu hình dashboard chung của gia đình (data-model §1–2)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS dashboard_configs (
    family_id  uuid PRIMARY KEY REFERENCES families (id),
    content    jsonb NOT NULL,
    version    int4 NOT NULL,
    updated_by uuid NOT NULL REFERENCES users (id),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_dashboard_configs_version CHECK (version >= 1),
    CONSTRAINT ck_dashboard_configs_size CHECK (pg_column_size(content) <= 262144)
);

CREATE TABLE IF NOT EXISTS dashboard_config_revisions (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id             uuid NOT NULL,
    version               int4 NOT NULL,
    content               jsonb NOT NULL,
    summary               text NOT NULL,
    action                text NOT NULL,
    restored_from_version int4 NULL,
    created_by            uuid NOT NULL,
    created_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_dashboard_revision UNIQUE (family_id, version),
    CONSTRAINT ck_dashboard_revision_action CHECK (action IN ('SAVE', 'RESTORE', 'RESET_DEFAULT'))
);

CREATE INDEX IF NOT EXISTS idx_dashboard_revisions_family
    ON dashboard_config_revisions (family_id, version DESC);

-- Lịch sử chỉ ghi thêm: chặn UPDATE. DELETE chỉ dùng để cắt bớt bản cũ (giữ 50 bản gần nhất).
CREATE OR REPLACE FUNCTION trg_dashboard_revision_no_update() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'dashboard_config_revisions là bảng chỉ ghi thêm';
END;
$$;

DROP TRIGGER IF EXISTS tg_dashboard_revision_no_update ON dashboard_config_revisions;
CREATE TRIGGER tg_dashboard_revision_no_update
    BEFORE UPDATE ON dashboard_config_revisions
    FOR EACH ROW EXECUTE FUNCTION trg_dashboard_revision_no_update();
