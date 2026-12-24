-- =====================================================================================================
-- 000_full_schema.sql: dựng MỚI toàn bộ schema finance1 (bảng, hàm, trigger, stored procedure, view).
-- Chỉ có cấu trúc, KHÔNG có dữ liệu. Tương đương finance1.sql + các script 002 ... 013 trong thư mục này.
-- Chỉ dùng cho database trống; database đang có dữ liệu thì chạy lần lượt các script theo README.md.
--   createdb finance
--   psql -d finance -v ON_ERROR_STOP=1 -f backend/sql/000_full_schema.sql
--   psql -d finance -v ON_ERROR_STOP=1 -f backend/sql/seed_test_3months.sql   (tùy chọn: dữ liệu mẫu)
-- =====================================================================================================

--
-- PostgreSQL database dump
--


-- Dumped from database version 16.16 (Debian 16.16-1.pgdg13+1)
-- Dumped by pg_dump version 16.16 (Debian 16.16-1.pgdg13+1)

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: finance1; Type: SCHEMA; Schema: -; Owner: -
--

CREATE SCHEMA finance1;


--
-- Name: fn_account_balance_series(uuid, text, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_account_balance_series(p_family uuid, p_from text, p_to text, p_until text) RETURNS TABLE(month text, account_id uuid, account_type text, balance bigint)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_account_group(text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_account_group(p_type text) RETURNS text
    LANGUAGE sql IMMUTABLE
    AS $$
    SELECT CASE
        WHEN p_type IN ('SALARY', 'CASH', 'BANK') THEN 'SPENDABLE'
        WHEN p_type IN ('SAVINGS', 'FUND')        THEN 'RESERVE'
        WHEN p_type = 'ADVANCE'                    THEN 'ADVANCE'
        ELSE 'SPENDABLE'
    END;
$$;


--
-- Name: fn_adjust_transaction(uuid, uuid, uuid, text, bigint, uuid, uuid, text, date, text, text, uuid, uuid, uuid, text, integer, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_adjust_transaction(p_new_id uuid, p_target uuid, p_family uuid, p_type text, p_amount bigint, p_from uuid, p_to uuid, p_note text, p_date date, p_month text, p_owner text, p_fund uuid, p_liability uuid, p_actor uuid, p_idem text, p_expected_version integer, p_reason text) RETURNS void
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_orig            transactions%ROWTYPE;
    v_last            uuid;
    v_rev             uuid;
    v_new             uuid;
    v_from            uuid;
    v_to              uuid;
    v_date            date := coalesce(p_date, current_date);
    v_has_replacement boolean := p_amount IS NOT NULL;
BEGIN
    IF p_reason IS NULL OR btrim(p_reason) = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Điều chỉnh phải có lý do');
    END IF;
    PERFORM fn_assert_month(p_month);

    SELECT * INTO v_orig FROM transactions WHERE id = p_target FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_target));
    END IF;
    IF v_orig.family_id <> p_family THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;
    IF v_orig.status = 'VOIDED' THEN
        PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
    END IF;
    IF p_expected_version IS NOT NULL AND p_expected_version <> v_orig.version THEN
        PERFORM fn_raise('TX_VERSION_CONFLICT', 'Giao dịch đã bị thay đổi. Hãy tải lại.');
    END IF;
    IF NOT fn_period_locked(p_family, v_orig.closing_month) THEN
        PERFORM fn_raise('ADJUST_TARGET_OPEN',
            format('Tháng %s chưa chốt; hãy sửa hoặc xóa giao dịch trực tiếp', v_orig.closing_month));
    END IF;
    PERFORM fn_assert_period_open(p_family, p_month);

    IF v_has_replacement THEN
        IF EXISTS (SELECT 1 FROM transactions WHERE id = p_new_id) THEN
            PERFORM fn_raise('TX_ID_CONFLICT', 'Mã giao dịch thay thế đã tồn tại');
        END IF;
        SELECT r.o_from, r.o_to INTO v_from, v_to
        FROM fn_resolve_accounts(p_family, p_type, p_amount, p_from, p_to, p_fund) r;
    END IF;

    v_last := fn_effective_entry(p_target);
    IF v_last IS NULL THEN
        PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
    END IF;

    v_rev := fn_post_entry(p_family, p_target, v_orig.version + 1, 'ADJUSTMENT', v_last, p_target,
                           v_orig.type, v_date, p_month, v_orig.amount,
                           v_orig.account_from, v_orig.account_to, v_orig.fund_id, v_orig.liability_id,
                           v_orig.recurring_item_id, v_orig.owner_type, 'ADJUSTMENT', v_orig.note, p_reason,
                           CASE WHEN v_has_replacement THEN NULL ELSE p_idem END, p_actor);

    UPDATE transactions SET
        status = 'VOIDED', version = v_orig.version + 1,
        voided_at = now(), voided_by = p_actor, updated_by = p_actor, updated_at = now()
    WHERE id = p_target;

    IF v_has_replacement THEN
        INSERT INTO transactions (
            id, family_id, date, closing_month, type, amount, account_from, account_to, owner_type,
            fund_id, liability_id, source, recurring_item_id, note,
            status, version, created_by, created_at, updated_by, updated_at, adjusts_transaction_id
        ) VALUES (
            p_new_id, p_family, v_date, p_month, p_type, p_amount, v_from, v_to, coalesce(p_owner, v_orig.owner_type),
            p_fund, p_liability, 'ADJUSTMENT', NULL, p_note,
            'ACTIVE', 1, p_actor, now(), p_actor, now(), p_target
        );

        v_new := fn_post_entry(p_family, p_new_id, 1, 'ADJUSTMENT', NULL, p_target,
                               p_type, v_date, p_month, p_amount,
                               v_from, v_to, p_fund, p_liability, NULL,
                               coalesce(p_owner, v_orig.owner_type), 'ADJUSTMENT', p_note, p_reason, p_idem, p_actor);

        PERFORM fn_check_negative(ARRAY[v_rev, v_new]);
    END IF;
END;
$$;


--
-- Name: fn_advance_current_item(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_advance_current_item(p_tx uuid) RETURNS uuid
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_advance_inflows(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_advance_inflows(p_account uuid) RETURNS TABLE(source_type text, source_id uuid, date date, created_at timestamp with time zone, amount bigint, account_from uuid, note text, closing_month text, created_by uuid)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_advance_items(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_advance_items(p_account uuid) RETURNS TABLE(item_type text, item_id uuid, date date, created_at timestamp with time zone, amount bigint, note text, tx_type text, closing_month text, version integer, created_by uuid)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_assert_fund_sources(uuid, uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_assert_fund_sources(p_account uuid, p_batch uuid) RETURNS void
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: fn_assert_liability_ready(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_assert_liability_ready(p_liability uuid, p_name text) RETURNS void
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM liabilities WHERE id = p_liability AND ledger_ready) THEN
        PERFORM fn_raise('LEDGER_MISSING',
            format('Khoản nợ "%s" chưa được chuyển đổi sang sổ cái; hãy chạy 003_liability_migration.sql', p_name));
    END IF;
END;
$$;


--
-- Name: fn_assert_month(text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_assert_month(p_month text) RETURNS void
    LANGUAGE plpgsql
    AS $_$
BEGIN
    IF p_month IS NULL OR p_month !~ '^[0-9]{4}-(0[1-9]|1[0-2])$' THEN
        PERFORM fn_raise('MONTH_INVALID', format('Tháng hạch toán không hợp lệ: %s', p_month));
    END IF;
END;
$_$;


--
-- Name: fn_assert_period_open(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_assert_period_open(p_family uuid, p_month text) RETURNS void
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_locked boolean;
BEGIN
    PERFORM fn_assert_month(p_month);
    -- Hai bước tách rời (không dùng OR): SQL không bảo đảm thứ tự đánh giá, mà fn_ensure_period có ghi.
    v_locked := fn_period_locked(p_family, p_month);
    IF NOT v_locked THEN
        v_locked := fn_ensure_period(p_family, p_month, 'SHARE') = 'CLOSED';
    END IF;
    IF v_locked THEN
        PERFORM fn_raise('PERIOD_CLOSED',
            format('Tháng %s đã khóa (tháng chốt muộn nhất: %s); hãy dùng chức năng điều chỉnh',
                   p_month, fn_latest_closed_month(p_family)));
    END IF;
END;
$$;


--
-- Name: fn_check_negative(uuid[]); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_check_negative(p_entries uuid[]) RETURNS void
    LANGUAGE plpgsql
    AS $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT a.name, fn_ledger_balance(a.id) AS ledger_balance
        FROM (SELECT account_id, sum(amount) AS net FROM ledger_lines
              WHERE entry_id = ANY (p_entries) GROUP BY account_id) n
        JOIN accounts a ON a.id = n.account_id
        WHERE n.net < 0 AND fn_account_group(a.type) <> 'ADVANCE'
          AND fn_ledger_balance(a.id) < 0
    LOOP
        PERFORM fn_raise('NEGATIVE_BALANCE',
            format('Tài khoản "%s" sẽ bị âm (%s). Chỉ tài khoản ứng trước được phép âm.', r.name, r.ledger_balance));
    END LOOP;
END;
$$;


--
-- Name: fn_close_blocker(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_close_blocker(p_family_id uuid, p_month text) RETURNS text
    LANGUAGE sql STABLE
    AS $$
    SELECT CASE
        WHEN fn_period_locked(p_family_id, p_month) THEN 'MONTH_ALREADY_CLOSED'
        WHEN EXISTS (SELECT 1 FROM ledger_entries e
                     WHERE e.family_id = p_family_id AND e.closing_month < p_month)
         AND NOT EXISTS (SELECT 1 FROM accounting_periods ap
                         WHERE ap.family_id = p_family_id
                           AND ap.month = fn_prev_month(p_month)
                           AND ap.status = 'CLOSED')
            THEN 'PREV_MONTH_NOT_CLOSED'
        ELSE NULL
    END;
$$;


--
-- Name: fn_dissolve_empty_family(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_dissolve_empty_family(p_family uuid) RETURNS void
    LANGUAGE plpgsql
    AS $$
BEGIN
    PERFORM 1 FROM families WHERE id = p_family FOR UPDATE;
    IF fn_family_has_financial_data(p_family) THEN
        RAISE EXCEPTION 'FAMILY_LAST_MEMBER_HAS_DATA: Gia đình đã có dữ liệu tài chính nên không thể giải tán';
    END IF;
    IF EXISTS (SELECT 1 FROM users WHERE family_id = p_family) THEN
        RAISE EXCEPTION 'FAMILY_NOT_EMPTY: Gia đình vẫn còn thành viên';
    END IF;

    DELETE FROM gmail_sync_run_items i USING gmail_sync_runs r
        WHERE i.run_id = r.id AND r.family_id = p_family;
    DELETE FROM gmail_sync_runs            WHERE family_id = p_family;
    DELETE FROM gmail_messages             WHERE family_id = p_family;
    DELETE FROM gmail_oauth_states         WHERE family_id = p_family;
    DELETE FROM gmail_sync_settings        WHERE family_id = p_family;
    DELETE FROM auto_configs               WHERE family_id = p_family;
    DELETE FROM dashboard_config_revisions WHERE family_id = p_family;
    DELETE FROM dashboard_configs          WHERE family_id = p_family;
    DELETE FROM families                   WHERE id = p_family;
END $$;


--
-- Name: fn_effective_entry(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_effective_entry(p_tx uuid) RETURNS uuid
    LANGUAGE sql STABLE
    AS $$
    SELECT e.id FROM ledger_entries e
    WHERE e.transaction_id = p_tx
      AND e.kind IN ('ORIGINAL', 'REPLACEMENT', 'ADJUSTMENT')
      AND e.reverses_entry_id IS NULL
      AND NOT EXISTS (SELECT 1 FROM ledger_entries r WHERE r.reverses_entry_id = e.id)
    ORDER BY e.transaction_version DESC, e.created_at DESC
    LIMIT 1;
$$;


--
-- Name: fn_ensure_period(uuid, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_ensure_period(p_family uuid, p_month text, p_lock text) RETURNS text
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_status text;
BEGIN
    PERFORM fn_assert_month(p_month);

    INSERT INTO accounting_periods (family_id, month, status, updated_at)
    VALUES (p_family, p_month, 'OPEN', now())
    ON CONFLICT (family_id, month) DO NOTHING;

    IF p_lock = 'UPDATE' THEN
        SELECT status INTO v_status FROM accounting_periods
        WHERE family_id = p_family AND month = p_month FOR UPDATE;
    ELSE
        SELECT status INTO v_status FROM accounting_periods
        WHERE family_id = p_family AND month = p_month FOR SHARE;
    END IF;
    RETURN v_status;
END;
$$;


--
-- Name: fn_family_has_financial_data(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_family_has_financial_data(p_family uuid) RETURNS boolean
    LANGUAGE plpgsql STABLE
    AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM accounts           WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM transactions       WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM ledger_entries     WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM orders             WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM liabilities        WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM funds              WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM recurring_items    WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM gmail_account      WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM monthly_closing    WHERE family_id = p_family)
        OR EXISTS (SELECT 1 FROM accounting_periods WHERE family_id = p_family);
END $$;


--
-- Name: fn_fund_balance(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_fund_balance(p_fund uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_fund_balance_series(uuid, text, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_fund_balance_series(p_family uuid, p_from text, p_to text, p_until text) RETURNS TABLE(month text, fund_id uuid, account_id uuid, fund_type text, balance bigint)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_fund_unallocated(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_fund_unallocated(p_account uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT (fn_ledger_balance(p_account)
            - coalesce((SELECT sum(fn_fund_balance(f.id)) FROM funds f WHERE f.account_id = p_account), 0))::bigint;
$$;


--
-- Name: fn_latest_closed_month(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_latest_closed_month(p_family uuid) RETURNS text
    LANGUAGE sql STABLE
    AS $$
    SELECT max(month) FROM accounting_periods WHERE family_id = p_family AND status = 'CLOSED';
$$;


--
-- Name: fn_ledger_balance(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_ledger_balance(p_account uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(sum(amount), 0)::bigint FROM ledger_lines WHERE account_id = p_account;
$$;


--
-- Name: fn_liability_balance_series(uuid, text, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_liability_balance_series(p_family uuid, p_from text, p_to text, p_until text) RETURNS TABLE(month text, liability_id uuid, creditor_type text, remaining bigint, paid bigint)
    LANGUAGE sql STABLE
    AS $$
    SELECT p.month, l.id, l.creditor_type, p.remaining, p.paid
    FROM liabilities l
    CROSS JOIN LATERAL fn_liability_progress(l.id, p_from, least(p_to, p_until)) p
    WHERE l.family_id = p_family
    ORDER BY p.month, l.id;
$$;


--
-- Name: fn_liability_paid(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_liability_paid(p_liability uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(sum(CASE WHEN reverses_entry_id IS NOT NULL THEN -amount ELSE amount END), 0)::bigint
    FROM ledger_entries
    WHERE liability_id = p_liability
      AND type IN ('EXPENSE', 'TRANSFER')
      AND kind <> 'OPENING';
$$;


--
-- Name: fn_liability_principal(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_liability_principal(p_liability uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(sum(amount), 0)::bigint FROM liability_movements WHERE liability_id = p_liability;
$$;


--
-- Name: fn_liability_progress(uuid, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_liability_progress(p_liability uuid, p_from text, p_to text) RETURNS TABLE(month text, paid bigint, remaining bigint)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_liability_remaining(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_liability_remaining(p_liability uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT fn_liability_principal(p_liability) - fn_liability_paid(p_liability);
$$;


--
-- Name: fn_live_adjustment_entry(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_live_adjustment_entry(p_tx uuid) RETURNS uuid
    LANGUAGE sql STABLE
    AS $$
    SELECT e.id
    FROM (SELECT id, kind, reverses_entry_id FROM ledger_entries
          WHERE transaction_id = p_tx
          ORDER BY transaction_version DESC, created_at DESC
          LIMIT 1) e
    WHERE e.kind = 'ADJUSTMENT' AND e.reverses_entry_id IS NOT NULL;
$$;


--
-- Name: fn_loan_interest_month(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_loan_interest_month(p_family_id uuid, p_month text) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)::bigint
    FROM ledger_entries e
    JOIN loan_payments p ON p.transaction_id = e.transaction_id AND p.component = 'INTEREST'
    WHERE p.family_id = p_family_id
      AND e.family_id = p_family_id
      AND e.closing_month = p_month
      AND e.kind <> 'OPENING';
$$;


--
-- Name: fn_loan_interest_total(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_loan_interest_total(p_liability_id uuid) RETURNS bigint
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)::bigint
    FROM ledger_entries e
    JOIN loan_payments p ON p.transaction_id = e.transaction_id AND p.component = 'INTEREST'
    WHERE p.liability_id = p_liability_id
      AND e.kind <> 'OPENING';
$$;


--
-- Name: fn_lock_family(uuid, boolean); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_lock_family(p_family uuid, p_exclusive boolean) RETURNS void
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF p_exclusive THEN
        PERFORM pg_advisory_xact_lock(hashtextextended('family:' || p_family::text, 0));
    ELSE
        PERFORM pg_advisory_xact_lock_shared(hashtextextended('family:' || p_family::text, 0));
    END IF;
END;
$$;


--
-- Name: fn_lock_loan_liability(uuid, uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_lock_loan_liability(p_family_id uuid, p_liability_id uuid) RETURNS text
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: fn_month_account_balances(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_month_account_balances(p_family_id uuid, p_month text) RETURNS TABLE(account_id uuid, account_name text, account_type text, opening_balance bigint, total_increase bigint, total_decrease bigint, closing_balance bigint)
    LANGUAGE sql STABLE
    AS $$
    WITH prev AS (
        SELECT mc.id FROM monthly_closing mc
        WHERE mc.family_id = p_family_id
          AND mc.month = fn_prev_month(p_month)
          AND mc.status = 'ACTIVE'
          AND mc.closed_at IS NOT NULL
        LIMIT 1
    ),
    op AS (
        SELECT a.id,
               coalesce(
                   (SELECT b.closing_balance FROM monthly_closing_balances b JOIN prev ON b.closing_id = prev.id
                    WHERE b.account_id = a.id),
                   (SELECT sum(l.amount) FROM ledger_lines l
                    WHERE l.account_id = a.id AND l.closing_month < p_month),
                   0)::bigint AS opening
        FROM accounts a
        WHERE a.family_id = p_family_id
    ),
    mv AS (
        SELECT l.account_id,
               coalesce(sum(l.amount) FILTER (WHERE l.amount > 0), 0)::bigint AS inc,
               coalesce(-sum(l.amount) FILTER (WHERE l.amount < 0), 0)::bigint AS dec
        FROM ledger_lines l
        WHERE l.family_id = p_family_id AND l.closing_month = p_month
        GROUP BY l.account_id
    )
    SELECT a.id, a.name, a.type,
           op.opening,
           coalesce(mv.inc, 0)::bigint,
           coalesce(mv.dec, 0)::bigint,
           (op.opening + coalesce(mv.inc, 0) - coalesce(mv.dec, 0))::bigint
    FROM accounts a
    JOIN op ON op.id = a.id
    LEFT JOIN mv ON mv.account_id = a.id
    WHERE a.family_id = p_family_id
    ORDER BY a.name;
$$;


--
-- Name: fn_month_flow(uuid, text, text, text[]); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_month_flow(p_family uuid, p_from text, p_to text, p_owner text[] DEFAULT NULL::text[]) RETURNS TABLE(month text, income bigint, expense_fixed bigint, expense_manual bigint, debt_payment bigint, advance_repay bigint, expense bigint, allocation_fund bigint, allocation_savings bigint, allocation bigint, withdrawal bigint, net_allocation bigint, remaining bigint, credit_purchases bigint, remaining_after_credit bigint, loan_interest bigint)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_month_flow_items(uuid, text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_month_flow_items(p_family uuid, p_from text, p_to text) RETURNS TABLE(month text, tx_date date, bucket text, amount bigint, owner_type text, fund_id uuid, recurring_item_id uuid, account_from uuid, account_to uuid)
    LANGUAGE sql STABLE
    AS $$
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


--
-- Name: fn_month_summary(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_month_summary(p_family_id uuid, p_month text) RETURNS TABLE(carry_in bigint, income bigint, expense bigint, allocation bigint, withdrawal bigint, adjustment_net bigint, spendable bigint)
    LANGUAGE sql STABLE
    AS $$
    WITH e AS (
        SELECT
            (le.adjusts_transaction_id IS NOT NULL) AS is_adj,
            CASE WHEN le.reverses_entry_id IS NOT NULL THEN -le.amount ELSE le.amount END AS a,
            le.type,
            fn_account_group(acc_from.type) AS gf,
            fn_account_group(acc_to.type) AS gt
        FROM ledger_entries le
        LEFT JOIN accounts acc_from ON acc_from.id = le.account_from
        LEFT JOIN accounts acc_to   ON acc_to.id   = le.account_to
        WHERE le.family_id = p_family_id
          AND le.closing_month = p_month
          AND le.kind <> 'OPENING'
    ),
    c AS (
        SELECT
            is_adj,
            CASE WHEN type = 'INCOME' THEN a ELSE 0 END AS inc,
            CASE WHEN type = 'EXPENSE' THEN a ELSE 0 END AS exp,
            CASE
                WHEN type = 'INCOME' AND gt = 'RESERVE' THEN a
                WHEN type = 'TRANSFER' AND gf <> 'RESERVE' AND gt = 'RESERVE' THEN a
                ELSE 0 END AS alloc,
            CASE
                WHEN type = 'EXPENSE' AND gf = 'RESERVE' THEN a
                WHEN type = 'TRANSFER' AND gf = 'RESERVE' AND gt <> 'RESERVE' THEN a
                ELSE 0 END AS wdr
        FROM e
    ),
    s AS (
        SELECT
            coalesce(sum(inc)   FILTER (WHERE NOT is_adj), 0)::bigint AS income,
            coalesce(sum(exp)   FILTER (WHERE NOT is_adj), 0)::bigint AS expense,
            coalesce(sum(alloc) FILTER (WHERE NOT is_adj), 0)::bigint AS allocation,
            coalesce(sum(wdr)   FILTER (WHERE NOT is_adj), 0)::bigint AS withdrawal,
            coalesce(sum(inc - exp - alloc + wdr) FILTER (WHERE is_adj), 0)::bigint AS adjustment_net
        FROM c
    ),
    ci AS (
        SELECT coalesce((
            SELECT mc.carry_over_to_next FROM monthly_closing mc
            WHERE mc.family_id = p_family_id
              AND mc.month = fn_prev_month(p_month)
              AND mc.status = 'ACTIVE'
              AND mc.closed_at IS NOT NULL      -- chỉ bản chốt theo mô hình mới (kết quả có dấu)
            LIMIT 1), 0)::bigint AS carry_in
    )
    SELECT ci.carry_in, s.income, s.expense, s.allocation, s.withdrawal, s.adjustment_net,
           (ci.carry_in + s.income - s.expense - s.allocation + s.withdrawal + s.adjustment_net)::bigint
    FROM s, ci;
$$;


--
-- Name: fn_period_locked(uuid, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_period_locked(p_family uuid, p_month text) RETURNS boolean
    LANGUAGE sql STABLE
    AS $$
    SELECT coalesce(p_month <= fn_latest_closed_month(p_family), false);
$$;


--
-- Name: fn_post_entry(uuid, uuid, integer, text, uuid, uuid, text, date, text, bigint, uuid, uuid, uuid, uuid, uuid, text, text, text, text, text, uuid, boolean); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_post_entry(p_family uuid, p_tx uuid, p_tx_version integer, p_kind text, p_reverses uuid, p_adjusts uuid, p_type text, p_date date, p_month text, p_amount bigint, p_from uuid, p_to uuid, p_fund uuid, p_liability uuid, p_recurring uuid, p_owner text, p_source text, p_note text, p_reason text, p_idem text, p_actor uuid, p_update_balance boolean DEFAULT true) RETURNS uuid
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_id uuid := gen_random_uuid();
BEGIN
    INSERT INTO ledger_entries (
        id, family_id, transaction_id, transaction_version, kind, reverses_entry_id, adjusts_transaction_id,
        type, date, closing_month, amount, account_from, account_to, fund_id, liability_id, recurring_item_id,
        owner_type, source, note, reason, idempotency_key, created_by
    ) VALUES (
        v_id, p_family, p_tx, p_tx_version, p_kind, p_reverses, p_adjusts,
        p_type, p_date, p_month, p_amount, p_from, p_to, p_fund, p_liability, p_recurring,
        p_owner, p_source, p_note, p_reason, p_idem, p_actor
    );

    IF p_reverses IS NOT NULL THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        SELECT v_id, p_family, l.account_id, p_month, -l.amount
        FROM ledger_lines l WHERE l.entry_id = p_reverses;
    ELSIF p_type = 'INCOME' OR (p_kind = 'OPENING' AND p_to IS NOT NULL) THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_to, p_month, p_amount);
    ELSIF p_type = 'EXPENSE' OR (p_kind = 'OPENING' AND p_from IS NOT NULL) THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_from, p_month, -p_amount);
    ELSIF p_type = 'TRANSFER' THEN
        INSERT INTO ledger_lines (entry_id, family_id, account_id, closing_month, amount)
        VALUES (v_id, p_family, p_from, p_month, -p_amount),
               (v_id, p_family, p_to,   p_month,  p_amount);
    ELSE
        PERFORM fn_raise('TYPE_INVALID', format('Không sinh được dòng ghi sổ cho %s/%s', p_kind, p_type));
    END IF;

    IF p_update_balance THEN
        -- Khóa theo thứ tự id để tránh deadlock rồi cập nhật cache số dư.
        PERFORM 1 FROM accounts a
        WHERE a.id IN (SELECT account_id FROM ledger_lines WHERE entry_id = v_id)
        ORDER BY a.id FOR UPDATE;

        -- Mở chốt tg_accounts_balance_guard chỉ cho đúng câu UPDATE này (FR-008).
        PERFORM set_config('finance.ledger_posting', 'on', true);
        UPDATE accounts a SET balance = a.balance + s.delta
        FROM (SELECT account_id, sum(amount) AS delta FROM ledger_lines
              WHERE entry_id = v_id GROUP BY account_id) s
        WHERE a.id = s.account_id;
        PERFORM set_config('finance.ledger_posting', 'off', true);
    END IF;

    RETURN v_id;
END;
$$;


--
-- Name: fn_prev_month(text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_prev_month(p_month text) RETURNS text
    LANGUAGE sql IMMUTABLE
    AS $$
    SELECT to_char(to_date(p_month || '-01', 'YYYY-MM-DD') - interval '1 month', 'YYYY-MM');
$$;


--
-- Name: fn_raise(text, text); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_raise(p_code text, p_msg text) RETURNS void
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = p_code || ': ' || p_msg;
END;
$$;


--
-- Name: fn_refresh_liability(uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_refresh_liability(p_liability uuid) RETURNS void
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: fn_resolve_accounts(uuid, text, bigint, uuid, uuid, uuid); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.fn_resolve_accounts(p_family uuid, p_type text, p_amount bigint, p_from uuid, p_to uuid, p_fund uuid, OUT o_from uuid, OUT o_to uuid) RETURNS record
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_fund_acc uuid;
    v_bad      int;
BEGIN
    o_from := p_from;
    o_to := p_to;

    IF p_fund IS NOT NULL THEN
        SELECT account_id INTO v_fund_acc FROM funds WHERE id = p_fund AND family_id = p_family;
        IF v_fund_acc IS NULL THEN
            PERFORM fn_raise('ACCOUNT_REQUIRED', format('Quỹ %s không tồn tại hoặc không có tài khoản', p_fund));
        END IF;
        IF p_type = 'EXPENSE' THEN
            o_from := coalesce(p_from, v_fund_acc);   -- chi từ quỹ
        ELSE
            o_to := v_fund_acc;                       -- nạp vào quỹ
        END IF;
    END IF;

    IF p_type = 'INCOME' THEN
        o_from := NULL;
    ELSIF p_type = 'EXPENSE' THEN
        o_to := NULL;
    END IF;

    IF p_amount IS NULL OR p_amount <= 0 THEN
        PERFORM fn_raise('AMOUNT_INVALID', 'Số tiền phải > 0');
    END IF;

    IF p_type = 'INCOME' THEN
        IF o_to IS NULL THEN PERFORM fn_raise('ACCOUNT_REQUIRED', 'Khoản thu phải có tài khoản nhận'); END IF;
    ELSIF p_type = 'EXPENSE' THEN
        IF o_from IS NULL THEN PERFORM fn_raise('ACCOUNT_REQUIRED', 'Khoản chi phải có tài khoản nguồn'); END IF;
    ELSIF p_type = 'TRANSFER' THEN
        IF o_from IS NULL OR o_to IS NULL THEN
            PERFORM fn_raise('ACCOUNT_REQUIRED', 'Chuyển khoản phải có tài khoản nguồn và đích');
        END IF;
        IF o_from = o_to THEN
            PERFORM fn_raise('SAME_ACCOUNT', 'Tài khoản nguồn và đích trùng nhau');
        END IF;
    ELSE
        PERFORM fn_raise('TYPE_INVALID', format('Loại giao dịch không hợp lệ: %s', p_type));
    END IF;

    SELECT count(*) INTO v_bad FROM accounts
    WHERE id IN (o_from, o_to) AND family_id <> p_family;
    IF v_bad > 0 OR (o_from IS NOT NULL AND NOT EXISTS (SELECT 1 FROM accounts WHERE id = o_from))
                 OR (o_to   IS NOT NULL AND NOT EXISTS (SELECT 1 FROM accounts WHERE id = o_to)) THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Tài khoản không thuộc gia đình hiện tại');
    END IF;
END;
$$;


--
-- Name: sp_close_month(uuid, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_close_month(IN p_family_id uuid, IN p_month text, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_id    uuid := gen_random_uuid();
    v_block text;
    s       record;
BEGIN
    PERFORM fn_assert_month(p_month);
    -- T071: khóa family độc quyền trước mọi kiểm tra
    PERFORM fn_lock_family(p_family_id, true);
    PERFORM fn_ensure_period(p_family_id, p_month, 'UPDATE');

    v_block := fn_close_blocker(p_family_id, p_month);
    IF v_block = 'MONTH_ALREADY_CLOSED' THEN
        PERFORM fn_raise('MONTH_ALREADY_CLOSED', format('Tháng %s đã được chốt', p_month));
    ELSIF v_block = 'PREV_MONTH_NOT_CLOSED' THEN
        PERFORM fn_raise('PREV_MONTH_NOT_CLOSED',
            format('Phải chốt tháng %s trước khi chốt tháng %s', fn_prev_month(p_month), p_month));
    END IF;

    SELECT * INTO s FROM fn_month_summary(p_family_id, p_month);

    INSERT INTO monthly_closing (
        id, family_id, month, closed, carry_over_to_next, status,
        carry_in, total_income, total_expense, total_allocation, total_withdrawal, adjustment_net, result,
        closed_by, closed_at
    ) VALUES (
        v_id, p_family_id, p_month, true, s.spendable, 'ACTIVE',
        s.carry_in, s.income, s.expense, s.allocation, s.withdrawal, s.adjustment_net, s.spendable,
        p_actor, now()
    );

    INSERT INTO monthly_closing_balances (
        closing_id, account_id, opening_balance, total_increase, total_decrease, closing_balance
    )
    SELECT v_id, b.account_id, b.opening_balance, b.total_increase, b.total_decrease, b.closing_balance
    FROM fn_month_account_balances(p_family_id, p_month) b;

    UPDATE accounting_periods SET status = 'CLOSED', updated_at = now()
    WHERE family_id = p_family_id AND month = p_month;
END;
$$;


--
-- Name: sp_create_account(uuid, uuid, text, text, text, bigint, date, uuid, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_create_account(IN p_id uuid, IN p_family_id uuid, IN p_name text, IN p_type text, IN p_note text, IN p_opening bigint, IN p_opening_date date, IN p_actor uuid, IN p_idem text)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_create_liability(uuid, uuid, text, text, bigint, date, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_create_liability(IN p_id uuid, IN p_family_id uuid, IN p_name text, IN p_creditor_type text, IN p_principal bigint, IN p_start_date date, IN p_note text, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_create_loan_terms(uuid, uuid, text, text, bigint, date, date, integer, numeric, bigint, bigint, date, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_create_loan_terms(IN p_family_id uuid, IN p_liability_id uuid, IN p_contract_no text, IN p_lender text, IN p_loan_amount bigint, IN p_loan_date date, IN p_maturity_date date, IN p_payment_day integer, IN p_annual_rate numeric, IN p_installment_principal bigint, IN p_tracking_balance bigint, IN p_tracking_due_date date, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_delete_transaction(uuid, uuid, integer, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_delete_transaction(IN p_id uuid, IN p_actor uuid DEFAULT NULL::uuid, IN p_expected_version integer DEFAULT NULL::integer, IN p_reason text DEFAULT NULL::text, IN p_family_id uuid DEFAULT NULL::uuid)
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_tx     transactions%ROWTYPE;
    v_last   uuid;
    v_family uuid;
BEGIN
    -- Thứ tự khóa giống sp_save_transaction: family (chia sẻ) -> hàng giao dịch -> kỳ -> tài khoản.
    v_family := coalesce(p_family_id, (SELECT family_id FROM transactions WHERE id = p_id));
    IF v_family IS NULL THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_id));
    END IF;
    PERFORM fn_lock_family(v_family, false);

    SELECT * INTO v_tx FROM transactions WHERE id = p_id FOR UPDATE;
    IF NOT FOUND THEN
        PERFORM fn_raise('TX_NOT_FOUND', format('Giao dịch không tồn tại: %s', p_id));
    END IF;
    IF v_tx.family_id <> v_family THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
    END IF;
    IF v_tx.status = 'VOIDED' THEN
        PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
    END IF;
    IF p_expected_version IS NOT NULL AND p_expected_version <> v_tx.version THEN
        PERFORM fn_raise('TX_VERSION_CONFLICT', 'Giao dịch đã bị thay đổi. Hãy tải lại.');
    END IF;
    PERFORM fn_assert_period_open(v_tx.family_id, v_tx.closing_month);

    v_last := fn_effective_entry(p_id);
    IF v_last IS NULL THEN
        PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
    END IF;

    PERFORM fn_post_entry(v_tx.family_id, p_id, v_tx.version + 1, 'REVERSAL', v_last, v_tx.adjusts_transaction_id,
                          v_tx.type, v_tx.date, v_tx.closing_month, v_tx.amount,
                          v_tx.account_from, v_tx.account_to, v_tx.fund_id, v_tx.liability_id, v_tx.recurring_item_id,
                          v_tx.owner_type, v_tx.source, v_tx.note, p_reason, NULL, p_actor);

    UPDATE transactions SET
        status = 'VOIDED', version = v_tx.version + 1,
        voided_at = now(), voided_by = p_actor, updated_by = p_actor, updated_at = now()
    WHERE id = p_id;
END;
$$;


--
-- Name: sp_record_advance_allocations(uuid, uuid, uuid, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_record_advance_allocations(IN p_family_id uuid, IN p_advance_account_id uuid, IN p_repay_transaction_id uuid, IN p_lines text, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_record_fund_movements(uuid, uuid, uuid, text, date, text, uuid, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_record_fund_movements(IN p_family_id uuid, IN p_account_id uuid, IN p_batch_id uuid, IN p_lines text, IN p_date date, IN p_note text, IN p_actor uuid, IN p_idem text)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_record_liability_movement(uuid, uuid, text, bigint, text, integer, uuid, text, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_record_liability_movement(IN p_family_id uuid, IN p_liability_id uuid, IN p_kind text, IN p_amount bigint, IN p_effective_month text, IN p_order_id integer, IN p_reverses_movement_id uuid, IN p_source text, IN p_note text, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_record_loan_payment(uuid, uuid, uuid, uuid, text, integer, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_record_loan_payment(IN p_transaction_id uuid, IN p_liability_id uuid, IN p_family_id uuid, IN p_payment_group uuid, IN p_component text, IN p_installment_no integer, IN p_prepay_mode text)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_record_loan_term_change(uuid, uuid, text, numeric, date, text, text, uuid); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_record_loan_term_change(IN p_family_id uuid, IN p_liability_id uuid, IN p_kind text, IN p_value numeric, IN p_effective_date date, IN p_source text, IN p_reason text, IN p_actor uuid)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_reopen_month(uuid, text, uuid, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_reopen_month(IN p_family_id uuid, IN p_month text, IN p_actor uuid, IN p_reason text)
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_status text;
BEGIN
    IF p_reason IS NULL OR btrim(p_reason) = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Mở lại tháng phải có lý do');
    END IF;
    PERFORM fn_assert_month(p_month);
    -- T071: khóa family độc quyền trước mọi kiểm tra
    PERFORM fn_lock_family(p_family_id, true);

    SELECT status INTO v_status FROM accounting_periods
    WHERE family_id = p_family_id AND month = p_month FOR UPDATE;
    IF v_status IS DISTINCT FROM 'CLOSED' THEN
        PERFORM fn_raise('MONTH_NOT_CLOSED', format('Tháng %s chưa được chốt', p_month));
    END IF;
    IF EXISTS (SELECT 1 FROM accounting_periods
               WHERE family_id = p_family_id AND month > p_month AND status = 'CLOSED') THEN
        PERFORM fn_raise('REOPEN_NOT_LATEST',
            format('Chỉ mở lại được tháng chốt muộn nhất (%s)', fn_latest_closed_month(p_family_id)));
    END IF;

    UPDATE monthly_closing SET
        status = 'SUPERSEDED', closed = false,
        superseded_by = p_actor, superseded_at = now(), superseded_reason = btrim(p_reason)
    WHERE family_id = p_family_id AND month = p_month AND status = 'ACTIVE';

    UPDATE accounting_periods SET status = 'OPEN', updated_at = now()
    WHERE family_id = p_family_id AND month = p_month;
END;
$$;


--
-- Name: sp_reverse_fund_batch(uuid, uuid, uuid, uuid, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_reverse_fund_batch(IN p_family_id uuid, IN p_batch_id uuid, IN p_new_batch_id uuid, IN p_actor uuid, IN p_idem text)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: sp_save_transaction(uuid, character varying, bigint, uuid, uuid, text, date, character varying, character varying, uuid, text, uuid, uuid, uuid, uuid, text, integer, uuid, text); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_save_transaction(IN p_id uuid, IN p_type character varying, IN p_amount bigint, IN p_account_from uuid, IN p_account_to uuid, IN p_note text, IN p_date date, IN p_closing_month character varying, IN p_source character varying, IN p_family_id uuid, IN p_owner_type text, IN p_fund_id uuid DEFAULT NULL::uuid, IN p_liability_id uuid DEFAULT NULL::uuid, IN p_recurring_item_id uuid DEFAULT NULL::uuid, IN p_actor uuid DEFAULT NULL::uuid, IN p_idempotency_key text DEFAULT NULL::text, IN p_expected_version integer DEFAULT NULL::integer, IN p_adjusts_transaction_id uuid DEFAULT NULL::uuid, IN p_reason text DEFAULT NULL::text)
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_from     uuid;
    v_to       uuid;
    v_tx       transactions%ROWTYPE;
    v_exists   boolean;
    v_last     uuid;
    v_rev      uuid;
    v_new      uuid;
    v_entries  uuid[];
    v_source   text;
BEGIN
    IF p_family_id IS NULL THEN
        PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Thiếu gia đình của giao dịch');
    END IF;

    /* 0. Khóa family dạng chia sẻ: không chạy chồng với chốt / mở lại tháng (research R5) */
    PERFORM fn_lock_family(p_family_id, false);

    /* 1. Chống ghi trùng */
    IF p_idempotency_key IS NOT NULL AND EXISTS (
        SELECT 1 FROM ledger_entries WHERE family_id = p_family_id AND idempotency_key = p_idempotency_key
    ) THEN
        RETURN;
    END IF;

    /* Điều chỉnh giao dịch thuộc kỳ đã khóa (US4) */
    IF p_adjusts_transaction_id IS NOT NULL THEN
        PERFORM fn_adjust_transaction(
            p_id, p_adjusts_transaction_id, p_family_id, p_type, p_amount, p_account_from, p_account_to,
            p_note, p_date, p_closing_month, p_owner_type, p_fund_id, p_liability_id,
            p_actor, p_idempotency_key, p_expected_version, p_reason);
        RETURN;
    END IF;

    /* 2-3. Chuẩn hóa + kiểm tra */
    PERFORM fn_assert_month(p_closing_month);
    SELECT r.o_from, r.o_to INTO v_from, v_to
    FROM fn_resolve_accounts(p_family_id, p_type, p_amount, p_account_from, p_account_to, p_fund_id) r;

    /* 4. Tạo mới hoặc sửa */
    SELECT * INTO v_tx FROM transactions WHERE id = p_id FOR UPDATE;
    v_exists := FOUND;

    IF NOT v_exists THEN
        PERFORM fn_assert_period_open(p_family_id, p_closing_month);

        INSERT INTO transactions (
            id, family_id, date, closing_month, type, amount, account_from, account_to, owner_type,
            fund_id, liability_id, source, recurring_item_id, note,
            status, version, created_by, created_at, updated_by, updated_at
        ) VALUES (
            p_id, p_family_id, p_date, p_closing_month, p_type, p_amount, v_from, v_to, p_owner_type,
            p_fund_id, p_liability_id, p_source, p_recurring_item_id, p_note,
            'ACTIVE', 1, p_actor, now(), p_actor, now()
        );

        v_new := fn_post_entry(p_family_id, p_id, 1, 'ORIGINAL', NULL, NULL,
                               p_type, p_date, p_closing_month, p_amount,
                               v_from, v_to, p_fund_id, p_liability_id, p_recurring_item_id,
                               p_owner_type, p_source, p_note, p_reason, p_idempotency_key, p_actor);
        v_entries := ARRAY[v_new];
    ELSE
        IF v_tx.family_id <> p_family_id THEN
            PERFORM fn_raise('TX_FAMILY_MISMATCH', 'Giao dịch không thuộc gia đình hiện tại');
        END IF;
        IF v_tx.status = 'VOIDED' THEN
            PERFORM fn_raise('TX_ALREADY_VOIDED', 'Giao dịch đã được hủy');
        END IF;
        IF p_expected_version IS NOT NULL AND p_expected_version <> v_tx.version THEN
            PERFORM fn_raise('TX_VERSION_CONFLICT',
                format('Giao dịch đã bị thay đổi (phiên bản %s, bạn đang sửa %s). Hãy tải lại.', v_tx.version, p_expected_version));
        END IF;

        -- Tháng cũ và tháng mới đều phải đang mở; khóa kỳ theo thứ tự tháng để tránh deadlock.
        PERFORM fn_assert_period_open(p_family_id, least(v_tx.closing_month, p_closing_month));
        PERFORM fn_assert_period_open(p_family_id, greatest(v_tx.closing_month, p_closing_month));

        v_last := fn_effective_entry(p_id);
        IF v_last IS NULL THEN
            PERFORM fn_raise('LEDGER_MISSING', 'Giao dịch chưa có trong sổ cái (chưa chạy 002_ledger_migration.sql)');
        END IF;

        -- Giao dịch thay thế sinh từ điều chỉnh giữ nguồn ADJUSTMENT và liên kết gốc khi bị sửa,
        -- để các bút toán của nó vẫn được tính vào "điều chỉnh kỳ trước" (research R11).
        v_source := CASE WHEN v_tx.adjusts_transaction_id IS NOT NULL THEN v_tx.source ELSE p_source END;

        v_rev := fn_post_entry(p_family_id, p_id, v_tx.version + 1, 'REVERSAL', v_last, v_tx.adjusts_transaction_id,
                               v_tx.type, v_tx.date, v_tx.closing_month, v_tx.amount,
                               v_tx.account_from, v_tx.account_to, v_tx.fund_id, v_tx.liability_id, v_tx.recurring_item_id,
                               v_tx.owner_type, v_tx.source, v_tx.note, p_reason, NULL, p_actor);

        v_new := fn_post_entry(p_family_id, p_id, v_tx.version + 1, 'REPLACEMENT', NULL, v_tx.adjusts_transaction_id,
                               p_type, p_date, p_closing_month, p_amount,
                               v_from, v_to, p_fund_id, p_liability_id, p_recurring_item_id,
                               p_owner_type, v_source, p_note, p_reason, p_idempotency_key, p_actor);

        UPDATE transactions SET
            type = p_type, amount = p_amount, account_from = v_from, account_to = v_to,
            note = p_note, date = p_date, closing_month = p_closing_month, source = v_source,
            owner_type = p_owner_type, fund_id = p_fund_id, liability_id = p_liability_id,
            recurring_item_id = p_recurring_item_id,
            version = v_tx.version + 1, updated_by = p_actor, updated_at = now()
        WHERE id = p_id;

        v_entries := ARRAY[v_rev, v_new];
    END IF;

    PERFORM fn_check_negative(v_entries);
END;
$$;


--
-- Name: sp_undo_adjustment(uuid, uuid, uuid, text, text, integer); Type: PROCEDURE; Schema: finance1; Owner: -
--

CREATE PROCEDURE finance1.sp_undo_adjustment(IN p_id uuid, IN p_family_id uuid, IN p_actor uuid, IN p_reason text, IN p_idempotency_key text DEFAULT NULL::text, IN p_expected_version integer DEFAULT NULL::integer)
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: trg_accounts_balance_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_accounts_balance_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NEW.balance IS DISTINCT FROM OLD.balance
       AND coalesce(current_setting('finance.ledger_posting', true), 'off') <> 'on' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001',
            MESSAGE = 'BALANCE_READONLY: Số dư tài khoản được tính từ sổ cái, không sửa trực tiếp. '
                   || 'Hãy ghi giao dịch hoặc điều chỉnh để thay đổi số dư.';
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: trg_accounts_type_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_accounts_type_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NEW.type IS DISTINCT FROM OLD.type
       AND EXISTS (SELECT 1 FROM ledger_lines WHERE account_id = OLD.id) THEN
        PERFORM fn_raise('ACCOUNT_TYPE_LOCKED',
            format('Tài khoản "%s" đã có giao dịch, không đổi được loại', OLD.name));
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: trg_dashboard_revision_no_update(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_dashboard_revision_no_update() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION 'dashboard_config_revisions là bảng chỉ ghi thêm';
END;
$$;


--
-- Name: trg_ledger_entries_007_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_ledger_entries_007_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: trg_ledger_entries_liability(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_ledger_entries_liability() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: trg_ledger_immutable(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_ledger_immutable() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE = 'P0001',
        MESSAGE = 'LEDGER_IMMUTABLE: Bảng ' || TG_TABLE_NAME || ' chỉ cho phép thêm mới (' || TG_OP || ' bị chặn)';
END;
$$;


--
-- Name: trg_liabilities_cache_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_liabilities_cache_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: trg_liability_movements_reason(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_liability_movements_reason() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NEW.kind = 'MANUAL_ADJUST' AND coalesce(btrim(NEW.note), '') = '' THEN
        PERFORM fn_raise('REASON_REQUIRED', 'Điều chỉnh dư nợ phải có lý do');
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: trg_loan_terms_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_loan_terms_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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


--
-- Name: trg_monthly_closing_guard(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_monthly_closing_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'LEDGER_IMMUTABLE: Không được xóa bản chốt tháng';
    END IF;
    IF OLD.status = 'ACTIVE' AND NEW.status = 'SUPERSEDED'
       AND NEW.id = OLD.id AND NEW.family_id = OLD.family_id AND NEW.month = OLD.month
       AND NEW.carry_over_to_next = OLD.carry_over_to_next AND NEW.carry_in = OLD.carry_in
       AND NEW.total_income = OLD.total_income AND NEW.total_expense = OLD.total_expense
       AND NEW.total_allocation = OLD.total_allocation AND NEW.total_withdrawal = OLD.total_withdrawal
       AND NEW.adjustment_net = OLD.adjustment_net AND NEW.result = OLD.result
       AND NEW.closed_by IS NOT DISTINCT FROM OLD.closed_by
       AND NEW.closed_at IS NOT DISTINCT FROM OLD.closed_at THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION USING ERRCODE = 'P0001',
        MESSAGE = 'LEDGER_IMMUTABLE: Bản chốt tháng chỉ được chuyển sang SUPERSEDED khi mở lại';
END;
$$;


--
-- Name: trg_savings_details_type(); Type: FUNCTION; Schema: finance1; Owner: -
--

CREATE FUNCTION finance1.trg_savings_details_type() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM accounts WHERE id = NEW.account_id AND type = 'SAVINGS') THEN
        PERFORM fn_raise('ACCOUNT_NOT_SAVINGS', 'Chỉ tài khoản tiết kiệm có thông tin sổ');
    END IF;
    RETURN NEW;
END;
$$;


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: accounting_periods; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.accounting_periods (
    family_id uuid NOT NULL,
    month text NOT NULL,
    status text DEFAULT 'OPEN'::text NOT NULL,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_ap_status CHECK ((status = ANY (ARRAY['OPEN'::text, 'CLOSED'::text])))
);


--
-- Name: accounts; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.accounts (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    name text NOT NULL,
    type text NOT NULL,
    balance bigint DEFAULT 0 NOT NULL,
    note text,
    closed_at timestamp(6) with time zone,
    version integer DEFAULT 1 NOT NULL,
    CONSTRAINT accounts_type_check CHECK ((type = ANY (ARRAY['CASH'::text, 'BANK'::text, 'SAVINGS'::text, 'FUND'::text, 'ADVANCE'::text, 'SALARY'::text])))
);


--
-- Name: advance_allocations; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.advance_allocations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    family_id uuid NOT NULL,
    advance_account_id uuid NOT NULL,
    repay_transaction_id uuid NOT NULL,
    item_transaction_id uuid,
    item_entry_id uuid,
    amount bigint NOT NULL,
    line_no integer NOT NULL,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_aa_amount CHECK ((amount > 0)),
    CONSTRAINT ck_aa_item CHECK (((item_transaction_id IS NULL) <> (item_entry_id IS NULL)))
);


--
-- Name: auth_throttle; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.auth_throttle (
    key character varying(160) NOT NULL,
    attempts integer NOT NULL,
    window_started_at timestamp(6) with time zone NOT NULL,
    locked_until timestamp(6) with time zone,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL
);


--
-- Name: auto_configs; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.auto_configs (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    liability_id uuid NOT NULL,
    type character varying(50) DEFAULT 'DEFAULT'::character varying NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);


--
-- Name: dashboard_config_revisions; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.dashboard_config_revisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    family_id uuid NOT NULL,
    version integer NOT NULL,
    content jsonb NOT NULL,
    summary text NOT NULL,
    action text NOT NULL,
    restored_from_version integer,
    created_by uuid NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_dashboard_revision_action CHECK ((action = ANY (ARRAY['SAVE'::text, 'RESTORE'::text, 'RESET_DEFAULT'::text])))
);


--
-- Name: dashboard_configs; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.dashboard_configs (
    family_id uuid NOT NULL,
    content jsonb NOT NULL,
    version integer NOT NULL,
    updated_by uuid NOT NULL,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_dashboard_configs_size CHECK ((pg_column_size(content) <= 262144)),
    CONSTRAINT ck_dashboard_configs_version CHECK ((version >= 1))
);


--
-- Name: families; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.families (
    id uuid NOT NULL,
    name text NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    created_by uuid,
    create_request_id uuid,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL
);


--
-- Name: family_activities; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.family_activities (
    id bigint NOT NULL,
    family_id uuid NOT NULL,
    type text NOT NULL,
    actor_user_id uuid,
    target_user_id uuid,
    invitation_id uuid,
    details jsonb DEFAULT '{}'::jsonb NOT NULL,
    occurred_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT family_activities_type_check CHECK ((type = ANY (ARRAY['FAMILY_CREATED'::text, 'FAMILY_RENAMED'::text, 'INVITATION_CREATED'::text, 'INVITATION_REVOKED'::text, 'INVITATION_EXPIRED'::text, 'MEMBER_JOINED'::text, 'ROLE_CHANGED'::text, 'MEMBER_REMOVED'::text, 'MEMBER_LEFT'::text])))
);


--
-- Name: family_activities_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.family_activities_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: family_activities_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.family_activities_id_seq OWNED BY finance1.family_activities.id;


--
-- Name: family_invitations; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.family_invitations (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    code character(8) NOT NULL,
    role text NOT NULL,
    note character varying(60),
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    status text DEFAULT 'PENDING'::text NOT NULL,
    used_by uuid,
    used_at timestamp(6) with time zone,
    revoked_by uuid,
    revoked_at timestamp(6) with time zone,
    request_id uuid,
    CONSTRAINT ck_invitation_code CHECK ((code ~ '^[A-HJ-KM-NP-Z2-9]{8}$'::text)),
    CONSTRAINT ck_invitation_used CHECK (((status = 'USED'::text) = ((used_by IS NOT NULL) AND (used_at IS NOT NULL)))),
    CONSTRAINT family_invitations_role_check CHECK ((role = ANY (ARRAY['ADMIN'::text, 'MEMBER'::text]))),
    CONSTRAINT family_invitations_status_check CHECK ((status = ANY (ARRAY['PENDING'::text, 'USED'::text, 'REVOKED'::text, 'EXPIRED'::text])))
);


--
-- Name: fund_movements; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.fund_movements (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    account_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    from_fund_id uuid,
    to_fund_id uuid,
    amount bigint NOT NULL,
    date date NOT NULL,
    closing_month text NOT NULL,
    reverses_movement_id uuid,
    note text,
    idempotency_key text,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_fm_amount CHECK ((amount > 0)),
    CONSTRAINT ck_fm_ends CHECK (((from_fund_id IS NOT NULL) OR (to_fund_id IS NOT NULL))),
    CONSTRAINT ck_fm_month CHECK ((closing_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'::text)),
    CONSTRAINT ck_fm_same CHECK ((from_fund_id IS DISTINCT FROM to_fund_id))
);


--
-- Name: funds; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.funds (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    name text NOT NULL,
    type text NOT NULL,
    locked boolean DEFAULT false NOT NULL,
    account_id uuid NOT NULL,
    liability_id uuid,
    target_amount bigint,
    note text,
    closed_at timestamp(6) with time zone,
    version integer DEFAULT 1 NOT NULL,
    CONSTRAINT ck_funds_target CHECK (((target_amount IS NULL) OR (target_amount > 0))),
    CONSTRAINT funds_type_check CHECK ((type = ANY (ARRAY['GENERAL'::text, 'YEARLY'::text, 'DEBT'::text, 'PARENTS'::text])))
);


--
-- Name: gmail_account; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_account (
    id integer NOT NULL,
    family_id uuid,
    email character varying(255),
    access_token text,
    refresh_token text,
    expiry timestamp(6) without time zone,
    created_at timestamp(6) without time zone DEFAULT now(),
    label character varying(50),
    linked_by_user_id uuid,
    linked_at timestamp(6) with time zone,
    granted_scopes text,
    relink_count integer DEFAULT 0 NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    paused boolean DEFAULT false NOT NULL,
    last_listed_at timestamp(6) with time zone,
    last_sync_started_at timestamp(6) with time zone,
    last_sync_finished_at timestamp(6) with time zone,
    last_sync_status text,
    last_success_at timestamp(6) with time zone,
    next_sync_at timestamp(6) with time zone,
    consecutive_failures integer DEFAULT 0 NOT NULL,
    last_error_code text,
    last_error_at timestamp(6) with time zone,
    current_run_id uuid,
    lease_until timestamp(6) with time zone,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_gmail_account_status CHECK ((status = ANY (ARRAY['INITIAL_SYNC'::text, 'ACTIVE'::text, 'TEMP_ERROR'::text, 'NEEDS_RECONNECT'::text])))
);


--
-- Name: gmail_accounts_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.gmail_accounts_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    MAXVALUE 2147483647
    CACHE 1;


--
-- Name: gmail_accounts_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.gmail_accounts_id_seq OWNED BY finance1.gmail_account.id;


--
-- Name: gmail_messages; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_messages (
    id bigint NOT NULL,
    family_id uuid NOT NULL,
    mailbox_email text NOT NULL,
    message_id text NOT NULL,
    link_id integer,
    status text NOT NULL,
    attempts integer DEFAULT 0 NOT NULL,
    reason_code text,
    subject text,
    received_at timestamp(6) with time zone,
    order_id integer,
    first_seen_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    last_attempt_at timestamp(6) with time zone,
    resolved_by_user_id uuid,
    resolved_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_gmail_messages_status CHECK ((status = ANY (ARRAY['PENDING'::text, 'ORDER_CREATED'::text, 'DUPLICATE'::text, 'FAILED'::text, 'IGNORED'::text])))
);


--
-- Name: gmail_messages_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.gmail_messages_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gmail_messages_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.gmail_messages_id_seq OWNED BY finance1.gmail_messages.id;


--
-- Name: gmail_oauth_states; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_oauth_states (
    state text NOT NULL,
    family_id uuid NOT NULL,
    user_id uuid NOT NULL,
    purpose text NOT NULL,
    link_id integer,
    code_verifier text NOT NULL,
    return_origin text NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    used_at timestamp(6) with time zone,
    CONSTRAINT ck_gmail_oauth_link CHECK (((purpose = 'CONNECT'::text) OR (link_id IS NOT NULL))),
    CONSTRAINT ck_gmail_oauth_purpose CHECK ((purpose = ANY (ARRAY['CONNECT'::text, 'RECONNECT'::text])))
);


--
-- Name: gmail_sync_run_items; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_sync_run_items (
    id bigint NOT NULL,
    run_id uuid NOT NULL,
    message_ref bigint NOT NULL,
    outcome text NOT NULL,
    reason_code text,
    order_id integer,
    auto_attached boolean,
    processed_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_gmail_run_items_outcome CHECK ((outcome = ANY (ARRAY['ORDER_CREATED'::text, 'DUPLICATE'::text, 'FAILED'::text, 'DEFERRED'::text])))
);


--
-- Name: gmail_sync_run_items_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.gmail_sync_run_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: gmail_sync_run_items_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.gmail_sync_run_items_id_seq OWNED BY finance1.gmail_sync_run_items.id;


--
-- Name: gmail_sync_runs; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_sync_runs (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    link_id integer,
    mailbox_email text,
    trigger text NOT NULL,
    triggered_by_user_id uuid,
    status text NOT NULL,
    started_at timestamp(6) with time zone NOT NULL,
    finished_at timestamp(6) with time zone,
    found_count integer DEFAULT 0 NOT NULL,
    created_count integer DEFAULT 0 NOT NULL,
    skipped_count integer DEFAULT 0 NOT NULL,
    failed_count integer DEFAULT 0 NOT NULL,
    pending_count integer DEFAULT 0 NOT NULL,
    error_code text,
    has_changes boolean DEFAULT false NOT NULL,
    CONSTRAINT ck_gmail_runs_status CHECK ((status = ANY (ARRAY['RUNNING'::text, 'SUCCESS'::text, 'PARTIAL'::text, 'FAILED'::text, 'CANCELLED'::text]))),
    CONSTRAINT ck_gmail_runs_trigger CHECK ((trigger = ANY (ARRAY['INITIAL'::text, 'AUTO'::text, 'MANUAL'::text, 'RETRY'::text])))
);


--
-- Name: gmail_sync_settings; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.gmail_sync_settings (
    family_id uuid NOT NULL,
    auto_sync_enabled boolean DEFAULT true NOT NULL,
    interval_minutes integer DEFAULT 15 NOT NULL,
    initial_lookback_days integer DEFAULT 30 NOT NULL,
    updated_by_user_id uuid,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_gmail_sync_interval CHECK ((interval_minutes = ANY (ARRAY[15, 30, 60, 360]))),
    CONSTRAINT ck_gmail_sync_lookback CHECK ((initial_lookback_days = ANY (ARRAY[7, 30, 90])))
);


--
-- Name: ledger_entries; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.ledger_entries (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    transaction_id uuid,
    transaction_version integer,
    kind text NOT NULL,
    reverses_entry_id uuid,
    adjusts_transaction_id uuid,
    type text NOT NULL,
    date date NOT NULL,
    closing_month text NOT NULL,
    amount bigint NOT NULL,
    account_from uuid,
    account_to uuid,
    fund_id uuid,
    liability_id uuid,
    recurring_item_id uuid,
    owner_type text,
    source text NOT NULL,
    note text,
    reason text,
    idempotency_key text,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_le_adj CHECK (((kind <> 'ADJUSTMENT'::text) OR (adjusts_transaction_id IS NOT NULL))),
    CONSTRAINT ck_le_amount CHECK ((amount > 0)),
    CONSTRAINT ck_le_kind CHECK ((kind = ANY (ARRAY['ORIGINAL'::text, 'REVERSAL'::text, 'REPLACEMENT'::text, 'ADJUSTMENT'::text, 'OPENING'::text]))),
    CONSTRAINT ck_le_month CHECK ((closing_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'::text)),
    CONSTRAINT ck_le_rev CHECK (
CASE kind
    WHEN 'REVERSAL'::text THEN (reverses_entry_id IS NOT NULL)
    WHEN 'ADJUSTMENT'::text THEN true
    ELSE (reverses_entry_id IS NULL)
END),
    CONSTRAINT ck_le_tx CHECK (((kind = 'OPENING'::text) OR (transaction_id IS NOT NULL))),
    CONSTRAINT ck_le_type CHECK ((type = ANY (ARRAY['INCOME'::text, 'EXPENSE'::text, 'TRANSFER'::text, 'OPENING'::text])))
);


--
-- Name: ledger_lines; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.ledger_lines (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    entry_id uuid NOT NULL,
    family_id uuid NOT NULL,
    account_id uuid NOT NULL,
    closing_month text NOT NULL,
    amount bigint NOT NULL,
    CONSTRAINT ck_ll_amount CHECK ((amount <> 0))
);


--
-- Name: liabilities; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.liabilities (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    name text NOT NULL,
    creditor_type text NOT NULL,
    principal_amount bigint NOT NULL,
    remaining_amount bigint NOT NULL,
    start_date date,
    end_date date,
    note text,
    status text NOT NULL,
    ledger_ready boolean DEFAULT false NOT NULL,
    version integer DEFAULT 1 NOT NULL,
    CONSTRAINT liabilities_creditor_type_check CHECK ((creditor_type = ANY (ARRAY['BANK'::text, 'PARENTS'::text, 'PERSON'::text]))),
    CONSTRAINT liabilities_status_check CHECK ((status = ANY (ARRAY['ACTIVE'::text, 'PAID_OFF'::text])))
);


--
-- Name: liability_baseline; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.liability_baseline (
    liability_id uuid NOT NULL,
    principal_amount bigint NOT NULL,
    remaining_amount bigint NOT NULL,
    source text NOT NULL,
    captured_at timestamp(6) with time zone DEFAULT now() NOT NULL
);


--
-- Name: liability_movements; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.liability_movements (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    family_id uuid NOT NULL,
    liability_id uuid NOT NULL,
    kind text NOT NULL,
    amount bigint NOT NULL,
    effective_month text NOT NULL,
    order_id integer,
    reverses_movement_id uuid,
    source text NOT NULL,
    note text,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_lm_amount CHECK ((amount <> 0)),
    CONSTRAINT ck_lm_kind CHECK ((kind = ANY (ARRAY['INITIAL_PRINCIPAL'::text, 'ORDER_ATTACH'::text, 'ORDER_DETACH'::text, 'MIGRATION_ADJUST'::text, 'MANUAL_ADJUST'::text]))),
    CONSTRAINT ck_lm_month CHECK ((effective_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'::text)),
    CONSTRAINT ck_lm_reverses CHECK (
CASE
    WHEN (kind = 'ORDER_DETACH'::text) THEN (reverses_movement_id IS NOT NULL)
    ELSE (reverses_movement_id IS NULL)
END),
    CONSTRAINT ck_lm_sign CHECK (
CASE kind
    WHEN 'ORDER_ATTACH'::text THEN (amount > 0)
    WHEN 'ORDER_DETACH'::text THEN (amount < 0)
    WHEN 'INITIAL_PRINCIPAL'::text THEN ((amount > 0) OR (source = 'MIGRATION'::text))
    ELSE true
END),
    CONSTRAINT ck_lm_source CHECK ((source = ANY (ARRAY['MANUAL'::text, 'AUTO_EMAIL'::text, 'MIGRATION'::text])))
);


--
-- Name: loan_payments; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.loan_payments (
    transaction_id uuid NOT NULL,
    liability_id uuid NOT NULL,
    family_id uuid NOT NULL,
    payment_group uuid NOT NULL,
    component text NOT NULL,
    installment_no integer,
    prepay_mode text,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_lp_shape CHECK (
CASE
    WHEN (component = ANY (ARRAY['PRINCIPAL'::text, 'INTEREST'::text])) THEN ((installment_no IS NOT NULL) AND (prepay_mode IS NULL))
    ELSE ((installment_no IS NULL) AND (prepay_mode IS NOT NULL))
END),
    CONSTRAINT loan_payments_component_check CHECK ((component = ANY (ARRAY['PRINCIPAL'::text, 'INTEREST'::text, 'PREPAYMENT'::text]))),
    CONSTRAINT loan_payments_prepay_mode_check CHECK ((prepay_mode = ANY (ARRAY['SHORTEN_TERM'::text, 'REDUCE_INSTALLMENT'::text])))
);


--
-- Name: loan_term_changes; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.loan_term_changes (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    liability_id uuid NOT NULL,
    kind text NOT NULL,
    value numeric(18,4) NOT NULL,
    effective_date date NOT NULL,
    source text NOT NULL,
    reason text,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_ltc_reason CHECK (((source <> 'USER'::text) OR (COALESCE(btrim(reason), ''::text) <> ''::text))),
    CONSTRAINT ck_ltc_value CHECK (
CASE kind
    WHEN 'RATE'::text THEN ((value >= (0)::numeric) AND (value < (100)::numeric))
    ELSE ((value > (0)::numeric) AND (value = trunc(value)))
END),
    CONSTRAINT loan_term_changes_kind_check CHECK ((kind = ANY (ARRAY['RATE'::text, 'INSTALLMENT_PRINCIPAL'::text]))),
    CONSTRAINT loan_term_changes_source_check CHECK ((source = ANY (ARRAY['INITIAL'::text, 'USER'::text, 'PREPAYMENT'::text])))
);


--
-- Name: loan_terms; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.loan_terms (
    liability_id uuid NOT NULL,
    family_id uuid NOT NULL,
    contract_no text NOT NULL,
    lender text,
    loan_amount bigint NOT NULL,
    loan_date date NOT NULL,
    maturity_date date NOT NULL,
    payment_day smallint NOT NULL,
    currency text DEFAULT 'VND'::text NOT NULL,
    tracking_start_balance bigint NOT NULL,
    tracking_start_due_date date,
    created_by uuid,
    created_at timestamp(6) with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT ck_lt_dates CHECK ((maturity_date > loan_date)),
    CONSTRAINT loan_terms_currency_check CHECK ((currency = 'VND'::text)),
    CONSTRAINT loan_terms_loan_amount_check CHECK ((loan_amount > 0)),
    CONSTRAINT loan_terms_payment_day_check CHECK (((payment_day >= 1) AND (payment_day <= 31))),
    CONSTRAINT loan_terms_tracking_start_balance_check CHECK ((tracking_start_balance > 0))
);


--
-- Name: monthly_closing; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.monthly_closing (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    month text NOT NULL,
    closed boolean DEFAULT false NOT NULL,
    carry_over_to_next bigint DEFAULT 0 NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    carry_in bigint DEFAULT 0 NOT NULL,
    total_income bigint DEFAULT 0 NOT NULL,
    total_expense bigint DEFAULT 0 NOT NULL,
    total_allocation bigint DEFAULT 0 NOT NULL,
    total_withdrawal bigint DEFAULT 0 NOT NULL,
    adjustment_net bigint DEFAULT 0 NOT NULL,
    result bigint DEFAULT 0 NOT NULL,
    closed_by uuid,
    closed_at timestamp(6) with time zone,
    superseded_by uuid,
    superseded_at timestamp(6) with time zone,
    superseded_reason text,
    CONSTRAINT monthly_closing_status_check CHECK ((status = ANY (ARRAY['ACTIVE'::text, 'SUPERSEDED'::text])))
);


--
-- Name: monthly_closing_balances; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.monthly_closing_balances (
    closing_id uuid NOT NULL,
    account_id uuid NOT NULL,
    opening_balance bigint NOT NULL,
    total_increase bigint NOT NULL,
    total_decrease bigint NOT NULL,
    closing_balance bigint NOT NULL
);


--
-- Name: order_items; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.order_items (
    id integer NOT NULL,
    order_id integer,
    product_name text,
    quantity integer,
    price bigint,
    image_url text
);


--
-- Name: order_items_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.order_items_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    MAXVALUE 2147483647
    CACHE 1;


--
-- Name: order_items_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.order_items_id_seq OWNED BY finance1.order_items.id;


--
-- Name: orders; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.orders (
    id integer NOT NULL,
    family_id uuid,
    order_id character varying(50),
    seller character varying(255),
    order_date timestamp(6) without time zone,
    delivered_date date,
    total_items_price bigint,
    voucher_shopee bigint,
    voucher_shop bigint,
    shipping_fee bigint,
    total_payment bigint,
    created_at timestamp(6) without time zone DEFAULT now(),
    email_id character varying(255),
    transaction_id uuid,
    liabilities_id uuid
);


--
-- Name: orders_id_seq; Type: SEQUENCE; Schema: finance1; Owner: -
--

CREATE SEQUENCE finance1.orders_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    MAXVALUE 2147483647
    CACHE 1;


--
-- Name: orders_id_seq; Type: SEQUENCE OWNED BY; Schema: finance1; Owner: -
--

ALTER SEQUENCE finance1.orders_id_seq OWNED BY finance1.orders.id;


--
-- Name: password_reset_tokens; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.password_reset_tokens (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    token_hash character(64) NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    status text DEFAULT 'PENDING'::text NOT NULL,
    used_at timestamp(6) with time zone,
    mail_status text DEFAULT 'QUEUED'::text NOT NULL,
    mail_error character varying(255),
    requested_ip character varying(64),
    CONSTRAINT password_reset_tokens_mail_status_check CHECK ((mail_status = ANY (ARRAY['QUEUED'::text, 'SENT'::text, 'FAILED'::text]))),
    CONSTRAINT password_reset_tokens_status_check CHECK ((status = ANY (ARRAY['PENDING'::text, 'USED'::text, 'SUPERSEDED'::text])))
);


--
-- Name: recurring_amount_patterns; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.recurring_amount_patterns (
    id uuid NOT NULL,
    recurring_item_id uuid NOT NULL,
    cycle_index integer NOT NULL,
    amount bigint NOT NULL,
    CONSTRAINT recurring_amount_patterns_amount_check CHECK ((amount > 0)),
    CONSTRAINT recurring_amount_patterns_cycle_index_check CHECK ((cycle_index >= 0))
);


--
-- Name: recurring_decisions; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.recurring_decisions (
    recurring_item_id uuid NOT NULL,
    month text NOT NULL,
    family_id uuid NOT NULL,
    status text NOT NULL,
    transaction_id uuid,
    version integer DEFAULT 1 NOT NULL,
    decided_by uuid,
    decided_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_rd_link CHECK (((status = 'ACCEPTED'::text) = (transaction_id IS NOT NULL))),
    CONSTRAINT recurring_decisions_month_check CHECK ((month ~ '^\d{4}-(0[1-9]|1[0-2])$'::text)),
    CONSTRAINT recurring_decisions_status_check CHECK ((status = ANY (ARRAY['ACCEPTED'::text, 'SKIPPED'::text])))
);


--
-- Name: recurring_items; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.recurring_items (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    name text NOT NULL,
    type text NOT NULL,
    owner_type text NOT NULL,
    account_from uuid,
    account_to uuid,
    pattern_type text NOT NULL,
    cycle_length integer,
    start_month text NOT NULL,
    active boolean DEFAULT true NOT NULL,
    liability_id uuid,
    fixed_amount bigint,
    fund_id uuid,
    suggestion_day integer DEFAULT 1 NOT NULL,
    first_suggestion_month text NOT NULL,
    note text,
    archived_at timestamp(6) with time zone,
    version integer DEFAULT 1 NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_ri_amount CHECK ((((pattern_type = 'FIXED'::text) AND (fixed_amount IS NOT NULL) AND (fixed_amount > 0) AND (cycle_length IS NULL)) OR ((pattern_type = 'CYCLIC'::text) AND (fixed_amount IS NULL) AND (cycle_length IS NOT NULL) AND ((cycle_length >= 2) AND (cycle_length <= 12))))),
    CONSTRAINT ck_ri_day CHECK (((suggestion_day >= 1) AND (suggestion_day <= 31))),
    CONSTRAINT recurring_items_cycle_length_check CHECK ((cycle_length > 0)),
    CONSTRAINT recurring_items_owner_type_check CHECK ((owner_type = ANY (ARRAY['HUSBAND'::text, 'WIFE'::text, 'FAMILY'::text]))),
    CONSTRAINT recurring_items_pattern_type_check CHECK ((pattern_type = ANY (ARRAY['FIXED'::text, 'CYCLIC'::text]))),
    CONSTRAINT recurring_items_type_check CHECK ((type = ANY (ARRAY['INCOME'::text, 'EXPENSE'::text, 'TRANSFER'::text])))
);


--
-- Name: savings_details; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.savings_details (
    account_id uuid NOT NULL,
    family_id uuid NOT NULL,
    deposit_no text,
    bank text,
    deposit_date date,
    term_months smallint,
    annual_rate numeric(6,3),
    version integer DEFAULT 1 NOT NULL,
    updated_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_sd_rate CHECK (((annual_rate IS NULL) OR ((annual_rate >= (0)::numeric) AND (annual_rate <= (100)::numeric)))),
    CONSTRAINT ck_sd_term CHECK (((term_months IS NULL) OR ((term_months >= 1) AND (term_months <= 120))))
);


--
-- Name: transactions; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.transactions (
    id uuid NOT NULL,
    family_id uuid NOT NULL,
    date date NOT NULL,
    closing_month text NOT NULL,
    type text NOT NULL,
    amount bigint NOT NULL,
    account_from uuid,
    account_to uuid,
    owner_type text NOT NULL,
    fund_id uuid,
    liability_id uuid,
    source text NOT NULL,
    recurring_item_id uuid,
    note text,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    version integer DEFAULT 1 NOT NULL,
    voided_at timestamp(6) with time zone,
    voided_by uuid,
    created_by uuid,
    updated_by uuid,
    created_at timestamp(6) with time zone DEFAULT now(),
    updated_at timestamp(6) with time zone,
    adjusts_transaction_id uuid,
    CONSTRAINT transactions_amount_check CHECK ((amount > 0)),
    CONSTRAINT transactions_owner_type_check CHECK ((owner_type = ANY (ARRAY['HUSBAND'::text, 'WIFE'::text, 'FAMILY'::text]))),
    CONSTRAINT transactions_source_check CHECK ((source = ANY (ARRAY['MANUAL'::text, 'RECURRING'::text, 'MIGRATION'::text, 'ADJUSTMENT'::text]))),
    CONSTRAINT transactions_status_check CHECK ((status = ANY (ARRAY['ACTIVE'::text, 'VOIDED'::text]))),
    CONSTRAINT transactions_type_check CHECK ((type = ANY (ARRAY['INCOME'::text, 'EXPENSE'::text, 'TRANSFER'::text])))
);


--
-- Name: user_sessions; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.user_sessions (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    remember_me boolean NOT NULL,
    created_at timestamp(6) with time zone DEFAULT now() NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    last_seen_at timestamp(6) with time zone NOT NULL,
    revoked_at timestamp(6) with time zone,
    revoke_reason text,
    user_agent character varying(255),
    CONSTRAINT user_sessions_revoke_reason_check CHECK (((revoke_reason IS NULL) OR (revoke_reason = ANY (ARRAY['LOGOUT'::text, 'LOGOUT_OTHERS'::text, 'PASSWORD_CHANGED'::text, 'PASSWORD_RESET'::text]))))
);


--
-- Name: users; Type: TABLE; Schema: finance1; Owner: -
--

CREATE TABLE finance1.users (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    username text NOT NULL,
    password text NOT NULL,
    email text,
    family_id uuid,
    role text,
    created_at timestamp(6) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(6) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    display_name character varying(60),
    family_joined_at timestamp(6) with time zone,
    registration_request_id uuid,
    last_login_at timestamp(6) with time zone,
    password_changed_at timestamp(6) with time zone,
    CONSTRAINT ck_users_family_role CHECK (((family_id IS NULL) = (role IS NULL))),
    CONSTRAINT ck_users_role CHECK (((role IS NULL) OR (role = ANY (ARRAY['ADMIN'::text, 'MEMBER'::text]))))
);


--
-- Name: v_account_reconciliation; Type: VIEW; Schema: finance1; Owner: -
--

CREATE VIEW finance1.v_account_reconciliation AS
 SELECT a.id AS account_id,
    a.family_id,
    a.name AS account_name,
    a.balance AS cached_balance,
    (COALESCE(l.total, (0)::numeric))::bigint AS ledger_balance,
    (((a.balance)::numeric - COALESCE(l.total, (0)::numeric)))::bigint AS diff
   FROM (finance1.accounts a
     LEFT JOIN ( SELECT ledger_lines.account_id,
            sum(ledger_lines.amount) AS total
           FROM finance1.ledger_lines
          GROUP BY ledger_lines.account_id) l ON ((l.account_id = a.id)));


--
-- Name: v_liability_reconciliation; Type: VIEW; Schema: finance1; Owner: -
--

CREATE VIEW finance1.v_liability_reconciliation AS
 SELECT id AS liability_id,
    family_id,
    name,
    remaining_amount AS cached_remaining,
    finance1.fn_liability_remaining(id) AS ledger_remaining,
    (remaining_amount - finance1.fn_liability_remaining(id)) AS diff
   FROM finance1.liabilities l;


--
-- Name: family_activities id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities ALTER COLUMN id SET DEFAULT nextval('finance1.family_activities_id_seq'::regclass);


--
-- Name: gmail_account id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_account ALTER COLUMN id SET DEFAULT nextval('finance1.gmail_accounts_id_seq'::regclass);


--
-- Name: gmail_messages id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_messages ALTER COLUMN id SET DEFAULT nextval('finance1.gmail_messages_id_seq'::regclass);


--
-- Name: gmail_sync_run_items id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_run_items ALTER COLUMN id SET DEFAULT nextval('finance1.gmail_sync_run_items_id_seq'::regclass);


--
-- Name: order_items id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.order_items ALTER COLUMN id SET DEFAULT nextval('finance1.order_items_id_seq'::regclass);


--
-- Name: orders id; Type: DEFAULT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.orders ALTER COLUMN id SET DEFAULT nextval('finance1.orders_id_seq'::regclass);


--
-- Name: accounting_periods accounting_periods_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.accounting_periods
    ADD CONSTRAINT accounting_periods_pkey PRIMARY KEY (family_id, month);


--
-- Name: accounts accounts_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.accounts
    ADD CONSTRAINT accounts_pkey PRIMARY KEY (id);


--
-- Name: advance_allocations advance_allocations_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_pkey PRIMARY KEY (id);


--
-- Name: auth_throttle auth_throttle_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.auth_throttle
    ADD CONSTRAINT auth_throttle_pkey PRIMARY KEY (key);


--
-- Name: auto_configs auto_configs_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.auto_configs
    ADD CONSTRAINT auto_configs_pkey PRIMARY KEY (id);


--
-- Name: families ck_families_name_len; Type: CHECK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE finance1.families
    ADD CONSTRAINT ck_families_name_len CHECK (((char_length(btrim(name)) >= 2) AND (char_length(btrim(name)) <= 60))) NOT VALID;


--
-- Name: dashboard_config_revisions dashboard_config_revisions_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.dashboard_config_revisions
    ADD CONSTRAINT dashboard_config_revisions_pkey PRIMARY KEY (id);


--
-- Name: dashboard_configs dashboard_configs_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.dashboard_configs
    ADD CONSTRAINT dashboard_configs_pkey PRIMARY KEY (family_id);


--
-- Name: families families_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.families
    ADD CONSTRAINT families_pkey PRIMARY KEY (id);


--
-- Name: family_activities family_activities_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities
    ADD CONSTRAINT family_activities_pkey PRIMARY KEY (id);


--
-- Name: family_invitations family_invitations_code_key; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_code_key UNIQUE (code);


--
-- Name: family_invitations family_invitations_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_pkey PRIMARY KEY (id);


--
-- Name: fund_movements fund_movements_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_pkey PRIMARY KEY (id);


--
-- Name: fund_movements fund_movements_reverses_movement_id_key; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_reverses_movement_id_key UNIQUE (reverses_movement_id);


--
-- Name: funds funds_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.funds
    ADD CONSTRAINT funds_pkey PRIMARY KEY (id);


--
-- Name: gmail_account gmail_accounts_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_account
    ADD CONSTRAINT gmail_accounts_pkey PRIMARY KEY (id);


--
-- Name: gmail_messages gmail_messages_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_messages
    ADD CONSTRAINT gmail_messages_pkey PRIMARY KEY (id);


--
-- Name: gmail_oauth_states gmail_oauth_states_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_oauth_states
    ADD CONSTRAINT gmail_oauth_states_pkey PRIMARY KEY (state);


--
-- Name: gmail_sync_run_items gmail_sync_run_items_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_run_items
    ADD CONSTRAINT gmail_sync_run_items_pkey PRIMARY KEY (id);


--
-- Name: gmail_sync_runs gmail_sync_runs_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_runs
    ADD CONSTRAINT gmail_sync_runs_pkey PRIMARY KEY (id);


--
-- Name: gmail_sync_settings gmail_sync_settings_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_settings
    ADD CONSTRAINT gmail_sync_settings_pkey PRIMARY KEY (family_id);


--
-- Name: ledger_entries ledger_entries_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_pkey PRIMARY KEY (id);


--
-- Name: ledger_lines ledger_lines_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_lines
    ADD CONSTRAINT ledger_lines_pkey PRIMARY KEY (id);


--
-- Name: liabilities liabilities_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liabilities
    ADD CONSTRAINT liabilities_pkey PRIMARY KEY (id);


--
-- Name: liability_baseline liability_baseline_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_baseline
    ADD CONSTRAINT liability_baseline_pkey PRIMARY KEY (liability_id);


--
-- Name: liability_movements liability_movements_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_movements
    ADD CONSTRAINT liability_movements_pkey PRIMARY KEY (id);


--
-- Name: loan_payments loan_payments_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_payments
    ADD CONSTRAINT loan_payments_pkey PRIMARY KEY (transaction_id);


--
-- Name: loan_term_changes loan_term_changes_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_term_changes
    ADD CONSTRAINT loan_term_changes_pkey PRIMARY KEY (id);


--
-- Name: loan_terms loan_terms_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_terms
    ADD CONSTRAINT loan_terms_pkey PRIMARY KEY (liability_id);


--
-- Name: monthly_closing_balances monthly_closing_balances_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.monthly_closing_balances
    ADD CONSTRAINT monthly_closing_balances_pkey PRIMARY KEY (closing_id, account_id);


--
-- Name: monthly_closing monthly_closing_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.monthly_closing
    ADD CONSTRAINT monthly_closing_pkey PRIMARY KEY (id);


--
-- Name: order_items order_items_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.order_items
    ADD CONSTRAINT order_items_pkey PRIMARY KEY (id);


--
-- Name: orders orders_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.orders
    ADD CONSTRAINT orders_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens password_reset_tokens_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens password_reset_tokens_token_hash_key; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_token_hash_key UNIQUE (token_hash);


--
-- Name: recurring_decisions pk_recurring_decisions; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_decisions
    ADD CONSTRAINT pk_recurring_decisions PRIMARY KEY (recurring_item_id, month);


--
-- Name: recurring_amount_patterns recurring_amount_patterns_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_amount_patterns
    ADD CONSTRAINT recurring_amount_patterns_pkey PRIMARY KEY (id);


--
-- Name: recurring_items recurring_items_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_items
    ADD CONSTRAINT recurring_items_pkey PRIMARY KEY (id);


--
-- Name: savings_details savings_details_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.savings_details
    ADD CONSTRAINT savings_details_pkey PRIMARY KEY (account_id);


--
-- Name: transactions transactions_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT transactions_pkey PRIMARY KEY (id);


--
-- Name: recurring_amount_patterns uk_pattern_cycle; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_amount_patterns
    ADD CONSTRAINT uk_pattern_cycle UNIQUE (recurring_item_id, cycle_index);


--
-- Name: auto_configs uq_auto_configs_family_type; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.auto_configs
    ADD CONSTRAINT uq_auto_configs_family_type UNIQUE (family_id, type);


--
-- Name: dashboard_config_revisions uq_dashboard_revision; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.dashboard_config_revisions
    ADD CONSTRAINT uq_dashboard_revision UNIQUE (family_id, version);


--
-- Name: families uq_families_create_request; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.families
    ADD CONSTRAINT uq_families_create_request UNIQUE (create_request_id);


--
-- Name: gmail_messages uq_gmail_messages_mailbox_msg; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_messages
    ADD CONSTRAINT uq_gmail_messages_mailbox_msg UNIQUE (family_id, mailbox_email, message_id);


--
-- Name: family_invitations uq_invitations_family_request; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT uq_invitations_family_request UNIQUE (family_id, request_id);


--
-- Name: ledger_entries uq_le_reverses; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT uq_le_reverses UNIQUE (reverses_entry_id);


--
-- Name: liability_movements uq_lm_reverses; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_movements
    ADD CONSTRAINT uq_lm_reverses UNIQUE (reverses_movement_id);


--
-- Name: loan_terms uq_lt_contract; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_terms
    ADD CONSTRAINT uq_lt_contract UNIQUE (family_id, contract_no);


--
-- Name: users uq_users_registration_request; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.users
    ADD CONSTRAINT uq_users_registration_request UNIQUE (registration_request_id);


--
-- Name: user_sessions user_sessions_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.user_sessions
    ADD CONSTRAINT user_sessions_pkey PRIMARY KEY (id);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: users users_username_key; Type: CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.users
    ADD CONSTRAINT users_username_key UNIQUE (username);


--
-- Name: idx_aa_account; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_aa_account ON finance1.advance_allocations USING btree (advance_account_id);


--
-- Name: idx_aa_item_tx; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_aa_item_tx ON finance1.advance_allocations USING btree (item_transaction_id) WHERE (item_transaction_id IS NOT NULL);


--
-- Name: idx_aa_repay; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_aa_repay ON finance1.advance_allocations USING btree (repay_transaction_id);


--
-- Name: idx_dashboard_revisions_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_dashboard_revisions_family ON finance1.dashboard_config_revisions USING btree (family_id, version DESC);


--
-- Name: idx_family_activities_departed; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_family_activities_departed ON finance1.family_activities USING btree (family_id, target_user_id) WHERE (type = ANY (ARRAY['MEMBER_LEFT'::text, 'MEMBER_REMOVED'::text]));


--
-- Name: idx_family_activities_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_family_activities_family ON finance1.family_activities USING btree (family_id, id DESC);


--
-- Name: idx_fm_batch; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_fm_batch ON finance1.fund_movements USING btree (batch_id);


--
-- Name: idx_fm_from; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_fm_from ON finance1.fund_movements USING btree (from_fund_id);


--
-- Name: idx_fm_to; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_fm_to ON finance1.fund_movements USING btree (to_fund_id);


--
-- Name: idx_invitations_family_pending; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_invitations_family_pending ON finance1.family_invitations USING btree (family_id, expires_at) WHERE (status = 'PENDING'::text);


--
-- Name: idx_le_family_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_le_family_month ON finance1.ledger_entries USING btree (family_id, closing_month);


--
-- Name: idx_le_fund; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_le_fund ON finance1.ledger_entries USING btree (fund_id) WHERE (fund_id IS NOT NULL);


--
-- Name: idx_le_liability; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_le_liability ON finance1.ledger_entries USING btree (liability_id) WHERE (liability_id IS NOT NULL);


--
-- Name: idx_le_transaction; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_le_transaction ON finance1.ledger_entries USING btree (transaction_id, created_at);


--
-- Name: idx_ll_account_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_ll_account_month ON finance1.ledger_lines USING btree (account_id, closing_month);


--
-- Name: idx_ll_entry; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_ll_entry ON finance1.ledger_lines USING btree (entry_id);


--
-- Name: idx_ll_family_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_ll_family_month ON finance1.ledger_lines USING btree (family_id, closing_month);


--
-- Name: idx_lm_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lm_family ON finance1.liability_movements USING btree (family_id);


--
-- Name: idx_lm_liability_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lm_liability_month ON finance1.liability_movements USING btree (liability_id, effective_month);


--
-- Name: idx_lm_order; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lm_order ON finance1.liability_movements USING btree (order_id) WHERE (order_id IS NOT NULL);


--
-- Name: idx_lp_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lp_family ON finance1.loan_payments USING btree (family_id, component);


--
-- Name: idx_lp_group; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lp_group ON finance1.loan_payments USING btree (payment_group);


--
-- Name: idx_lp_installment; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_lp_installment ON finance1.loan_payments USING btree (liability_id, installment_no);


--
-- Name: idx_ltc_liability; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_ltc_liability ON finance1.loan_term_changes USING btree (liability_id, effective_date);


--
-- Name: idx_pattern_recurring; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_pattern_recurring ON finance1.recurring_amount_patterns USING btree (recurring_item_id);


--
-- Name: idx_rd_family_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_rd_family_month ON finance1.recurring_decisions USING btree (family_id, month);


--
-- Name: idx_rd_tx; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_rd_tx ON finance1.recurring_decisions USING btree (transaction_id);


--
-- Name: idx_recurring_active; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_recurring_active ON finance1.recurring_items USING btree (family_id, active);


--
-- Name: idx_reset_tokens_user_recent; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_reset_tokens_user_recent ON finance1.password_reset_tokens USING btree (user_id, created_at DESC);


--
-- Name: idx_ri_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_ri_family ON finance1.recurring_items USING btree (family_id) WHERE (archived_at IS NULL);


--
-- Name: idx_tx_family_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_tx_family_month ON finance1.transactions USING btree (family_id, closing_month);


--
-- Name: idx_tx_liability_month; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_tx_liability_month ON finance1.transactions USING btree (liability_id, closing_month);


--
-- Name: idx_tx_type; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_tx_type ON finance1.transactions USING btree (type);


--
-- Name: idx_user_sessions_user_active; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_user_sessions_user_active ON finance1.user_sessions USING btree (user_id) WHERE (revoked_at IS NULL);


--
-- Name: idx_users_family_id; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_users_family_id ON finance1.users USING btree (family_id);


--
-- Name: idx_users_username; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX idx_users_username ON finance1.users USING btree (username);


--
-- Name: ix_gmail_account_due; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_account_due ON finance1.gmail_account USING btree (next_sync_at) WHERE (paused = false);


--
-- Name: ix_gmail_account_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_account_family ON finance1.gmail_account USING btree (family_id);


--
-- Name: ix_gmail_messages_queue; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_messages_queue ON finance1.gmail_messages USING btree (family_id, mailbox_email, status, first_seen_at);


--
-- Name: ix_gmail_run_items_run; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_run_items_run ON finance1.gmail_sync_run_items USING btree (run_id);


--
-- Name: ix_gmail_runs_family; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_runs_family ON finance1.gmail_sync_runs USING btree (family_id, started_at DESC);


--
-- Name: ix_gmail_runs_link; Type: INDEX; Schema: finance1; Owner: -
--

CREATE INDEX ix_gmail_runs_link ON finance1.gmail_sync_runs USING btree (link_id, started_at DESC);


--
-- Name: uq_aa_repay_item_entry; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_aa_repay_item_entry ON finance1.advance_allocations USING btree (repay_transaction_id, item_entry_id) WHERE (item_entry_id IS NOT NULL);


--
-- Name: uq_aa_repay_item_tx; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_aa_repay_item_tx ON finance1.advance_allocations USING btree (repay_transaction_id, item_transaction_id) WHERE (item_transaction_id IS NOT NULL);


--
-- Name: uq_accounts_open_name; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_accounts_open_name ON finance1.accounts USING btree (family_id, lower(name)) WHERE (closed_at IS NULL);


--
-- Name: uq_closing_active; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_closing_active ON finance1.monthly_closing USING btree (family_id, month) WHERE (status = 'ACTIVE'::text);


--
-- Name: uq_fm_idempotency; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_fm_idempotency ON finance1.fund_movements USING btree (family_id, idempotency_key) WHERE (idempotency_key IS NOT NULL);


--
-- Name: uq_funds_open_name; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_funds_open_name ON finance1.funds USING btree (account_id, lower(name)) WHERE (closed_at IS NULL);


--
-- Name: uq_gmail_account_email; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_gmail_account_email ON finance1.gmail_account USING btree (lower((email)::text)) WHERE (email IS NOT NULL);


--
-- Name: uq_le_idempotency; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_le_idempotency ON finance1.ledger_entries USING btree (family_id, idempotency_key) WHERE (idempotency_key IS NOT NULL);


--
-- Name: uq_ltc_initial; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_ltc_initial ON finance1.loan_term_changes USING btree (liability_id, kind) WHERE (source = 'INITIAL'::text);


--
-- Name: uq_orders_family_email; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_orders_family_email ON finance1.orders USING btree (family_id, email_id) WHERE (email_id IS NOT NULL);


--
-- Name: uq_tx_recurring_active; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_tx_recurring_active ON finance1.transactions USING btree (recurring_item_id, closing_month) WHERE ((status = 'ACTIVE'::text) AND (recurring_item_id IS NOT NULL));


--
-- Name: uq_users_email_lower; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_users_email_lower ON finance1.users USING btree (lower(email)) WHERE (email IS NOT NULL);


--
-- Name: uq_users_username_lower; Type: INDEX; Schema: finance1; Owner: -
--

CREATE UNIQUE INDEX uq_users_username_lower ON finance1.users USING btree (lower(username));


--
-- Name: accounts tg_accounts_balance_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_accounts_balance_guard BEFORE UPDATE OF balance ON finance1.accounts FOR EACH ROW EXECUTE FUNCTION finance1.trg_accounts_balance_guard();


--
-- Name: accounts tg_accounts_type_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_accounts_type_guard BEFORE UPDATE OF type ON finance1.accounts FOR EACH ROW EXECUTE FUNCTION finance1.trg_accounts_type_guard();


--
-- Name: advance_allocations tg_advance_allocations_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_advance_allocations_immutable BEFORE DELETE OR UPDATE ON finance1.advance_allocations FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: monthly_closing_balances tg_closing_balances_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_closing_balances_immutable BEFORE DELETE OR UPDATE ON finance1.monthly_closing_balances FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: dashboard_config_revisions tg_dashboard_revision_no_update; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_dashboard_revision_no_update BEFORE UPDATE ON finance1.dashboard_config_revisions FOR EACH ROW EXECUTE FUNCTION finance1.trg_dashboard_revision_no_update();


--
-- Name: fund_movements tg_fund_movements_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_fund_movements_immutable BEFORE DELETE OR UPDATE ON finance1.fund_movements FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: ledger_entries tg_ledger_entries_007_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_ledger_entries_007_guard BEFORE INSERT ON finance1.ledger_entries FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_entries_007_guard();


--
-- Name: ledger_entries tg_ledger_entries_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_ledger_entries_immutable BEFORE DELETE OR UPDATE ON finance1.ledger_entries FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: ledger_entries tg_ledger_entries_liability; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_ledger_entries_liability AFTER INSERT ON finance1.ledger_entries FOR EACH ROW WHEN ((new.liability_id IS NOT NULL)) EXECUTE FUNCTION finance1.trg_ledger_entries_liability();


--
-- Name: ledger_lines tg_ledger_lines_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_ledger_lines_immutable BEFORE DELETE OR UPDATE ON finance1.ledger_lines FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: liabilities tg_liabilities_cache_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_liabilities_cache_guard BEFORE UPDATE OF principal_amount, remaining_amount, status ON finance1.liabilities FOR EACH ROW EXECUTE FUNCTION finance1.trg_liabilities_cache_guard();


--
-- Name: liability_movements tg_liability_movements_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_liability_movements_immutable BEFORE DELETE OR UPDATE ON finance1.liability_movements FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: liability_movements tg_liability_movements_reason; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_liability_movements_reason BEFORE INSERT ON finance1.liability_movements FOR EACH ROW EXECUTE FUNCTION finance1.trg_liability_movements_reason();


--
-- Name: loan_payments tg_loan_payments_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_loan_payments_immutable BEFORE DELETE OR UPDATE ON finance1.loan_payments FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: loan_term_changes tg_loan_term_changes_immutable; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_loan_term_changes_immutable BEFORE DELETE OR UPDATE ON finance1.loan_term_changes FOR EACH ROW EXECUTE FUNCTION finance1.trg_ledger_immutable();


--
-- Name: loan_terms tg_loan_terms_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_loan_terms_guard BEFORE DELETE OR UPDATE ON finance1.loan_terms FOR EACH ROW EXECUTE FUNCTION finance1.trg_loan_terms_guard();


--
-- Name: monthly_closing tg_monthly_closing_guard; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_monthly_closing_guard BEFORE DELETE OR UPDATE ON finance1.monthly_closing FOR EACH ROW EXECUTE FUNCTION finance1.trg_monthly_closing_guard();


--
-- Name: savings_details tg_savings_details_type; Type: TRIGGER; Schema: finance1; Owner: -
--

CREATE TRIGGER tg_savings_details_type BEFORE INSERT OR UPDATE ON finance1.savings_details FOR EACH ROW EXECUTE FUNCTION finance1.trg_savings_details_type();


--
-- Name: accounting_periods accounting_periods_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.accounting_periods
    ADD CONSTRAINT accounting_periods_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: advance_allocations advance_allocations_advance_account_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_advance_account_id_fkey FOREIGN KEY (advance_account_id) REFERENCES finance1.accounts(id);


--
-- Name: advance_allocations advance_allocations_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: advance_allocations advance_allocations_item_entry_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_item_entry_id_fkey FOREIGN KEY (item_entry_id) REFERENCES finance1.ledger_entries(id);


--
-- Name: advance_allocations advance_allocations_item_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_item_transaction_id_fkey FOREIGN KEY (item_transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: advance_allocations advance_allocations_repay_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.advance_allocations
    ADD CONSTRAINT advance_allocations_repay_transaction_id_fkey FOREIGN KEY (repay_transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: dashboard_configs dashboard_configs_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.dashboard_configs
    ADD CONSTRAINT dashboard_configs_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: dashboard_configs dashboard_configs_updated_by_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.dashboard_configs
    ADD CONSTRAINT dashboard_configs_updated_by_fkey FOREIGN KEY (updated_by) REFERENCES finance1.users(id);


--
-- Name: families families_created_by_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.families
    ADD CONSTRAINT families_created_by_fkey FOREIGN KEY (created_by) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: family_activities family_activities_actor_user_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities
    ADD CONSTRAINT family_activities_actor_user_id_fkey FOREIGN KEY (actor_user_id) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: family_activities family_activities_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities
    ADD CONSTRAINT family_activities_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id) ON DELETE CASCADE;


--
-- Name: family_activities family_activities_invitation_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities
    ADD CONSTRAINT family_activities_invitation_id_fkey FOREIGN KEY (invitation_id) REFERENCES finance1.family_invitations(id) ON DELETE SET NULL;


--
-- Name: family_activities family_activities_target_user_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_activities
    ADD CONSTRAINT family_activities_target_user_id_fkey FOREIGN KEY (target_user_id) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: family_invitations family_invitations_created_by_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_created_by_fkey FOREIGN KEY (created_by) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: family_invitations family_invitations_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id) ON DELETE CASCADE;


--
-- Name: family_invitations family_invitations_revoked_by_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_revoked_by_fkey FOREIGN KEY (revoked_by) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: family_invitations family_invitations_used_by_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.family_invitations
    ADD CONSTRAINT family_invitations_used_by_fkey FOREIGN KEY (used_by) REFERENCES finance1.users(id) ON DELETE SET NULL;


--
-- Name: accounts fk_accounts_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.accounts
    ADD CONSTRAINT fk_accounts_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: monthly_closing fk_closing_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.monthly_closing
    ADD CONSTRAINT fk_closing_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: funds fk_funds_account; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.funds
    ADD CONSTRAINT fk_funds_account FOREIGN KEY (account_id) REFERENCES finance1.accounts(id);


--
-- Name: funds fk_funds_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.funds
    ADD CONSTRAINT fk_funds_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: liabilities fk_liabilities_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liabilities
    ADD CONSTRAINT fk_liabilities_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: recurring_amount_patterns fk_pattern_recurring; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_amount_patterns
    ADD CONSTRAINT fk_pattern_recurring FOREIGN KEY (recurring_item_id) REFERENCES finance1.recurring_items(id);


--
-- Name: recurring_items fk_recurring_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_items
    ADD CONSTRAINT fk_recurring_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: recurring_items fk_recurring_from; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_items
    ADD CONSTRAINT fk_recurring_from FOREIGN KEY (account_from) REFERENCES finance1.accounts(id);


--
-- Name: recurring_items fk_recurring_to; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_items
    ADD CONSTRAINT fk_recurring_to FOREIGN KEY (account_to) REFERENCES finance1.accounts(id);


--
-- Name: transactions fk_tx_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT fk_tx_family FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: transactions fk_tx_from; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT fk_tx_from FOREIGN KEY (account_from) REFERENCES finance1.accounts(id);


--
-- Name: transactions fk_tx_fund; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT fk_tx_fund FOREIGN KEY (fund_id) REFERENCES finance1.funds(id);


--
-- Name: transactions fk_tx_liability; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT fk_tx_liability FOREIGN KEY (liability_id) REFERENCES finance1.liabilities(id);


--
-- Name: transactions fk_tx_to; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT fk_tx_to FOREIGN KEY (account_to) REFERENCES finance1.accounts(id);


--
-- Name: users fk_users_family; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.users
    ADD CONSTRAINT fk_users_family FOREIGN KEY (family_id) REFERENCES finance1.families(id) ON DELETE RESTRICT;


--
-- Name: fund_movements fund_movements_account_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_account_id_fkey FOREIGN KEY (account_id) REFERENCES finance1.accounts(id);


--
-- Name: fund_movements fund_movements_from_fund_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_from_fund_id_fkey FOREIGN KEY (from_fund_id) REFERENCES finance1.funds(id);


--
-- Name: fund_movements fund_movements_reverses_movement_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_reverses_movement_id_fkey FOREIGN KEY (reverses_movement_id) REFERENCES finance1.fund_movements(id);


--
-- Name: fund_movements fund_movements_to_fund_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.fund_movements
    ADD CONSTRAINT fund_movements_to_fund_id_fkey FOREIGN KEY (to_fund_id) REFERENCES finance1.funds(id);


--
-- Name: gmail_messages gmail_messages_link_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_messages
    ADD CONSTRAINT gmail_messages_link_id_fkey FOREIGN KEY (link_id) REFERENCES finance1.gmail_account(id) ON DELETE SET NULL;


--
-- Name: gmail_messages gmail_messages_order_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_messages
    ADD CONSTRAINT gmail_messages_order_id_fkey FOREIGN KEY (order_id) REFERENCES finance1.orders(id) ON DELETE SET NULL;


--
-- Name: gmail_sync_run_items gmail_sync_run_items_message_ref_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_run_items
    ADD CONSTRAINT gmail_sync_run_items_message_ref_fkey FOREIGN KEY (message_ref) REFERENCES finance1.gmail_messages(id) ON DELETE CASCADE;


--
-- Name: gmail_sync_run_items gmail_sync_run_items_run_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_run_items
    ADD CONSTRAINT gmail_sync_run_items_run_id_fkey FOREIGN KEY (run_id) REFERENCES finance1.gmail_sync_runs(id) ON DELETE CASCADE;


--
-- Name: gmail_sync_runs gmail_sync_runs_link_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.gmail_sync_runs
    ADD CONSTRAINT gmail_sync_runs_link_id_fkey FOREIGN KEY (link_id) REFERENCES finance1.gmail_account(id) ON DELETE SET NULL;


--
-- Name: ledger_entries ledger_entries_account_from_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_account_from_fkey FOREIGN KEY (account_from) REFERENCES finance1.accounts(id);


--
-- Name: ledger_entries ledger_entries_account_to_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_account_to_fkey FOREIGN KEY (account_to) REFERENCES finance1.accounts(id);


--
-- Name: ledger_entries ledger_entries_adjusts_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_adjusts_transaction_id_fkey FOREIGN KEY (adjusts_transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: ledger_entries ledger_entries_family_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_family_id_fkey FOREIGN KEY (family_id) REFERENCES finance1.families(id);


--
-- Name: ledger_entries ledger_entries_reverses_entry_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_reverses_entry_id_fkey FOREIGN KEY (reverses_entry_id) REFERENCES finance1.ledger_entries(id);


--
-- Name: ledger_entries ledger_entries_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_entries
    ADD CONSTRAINT ledger_entries_transaction_id_fkey FOREIGN KEY (transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: ledger_lines ledger_lines_account_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_lines
    ADD CONSTRAINT ledger_lines_account_id_fkey FOREIGN KEY (account_id) REFERENCES finance1.accounts(id);


--
-- Name: ledger_lines ledger_lines_entry_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.ledger_lines
    ADD CONSTRAINT ledger_lines_entry_id_fkey FOREIGN KEY (entry_id) REFERENCES finance1.ledger_entries(id);


--
-- Name: liability_baseline liability_baseline_liability_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_baseline
    ADD CONSTRAINT liability_baseline_liability_id_fkey FOREIGN KEY (liability_id) REFERENCES finance1.liabilities(id);


--
-- Name: liability_movements liability_movements_liability_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_movements
    ADD CONSTRAINT liability_movements_liability_id_fkey FOREIGN KEY (liability_id) REFERENCES finance1.liabilities(id);


--
-- Name: liability_movements liability_movements_reverses_movement_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.liability_movements
    ADD CONSTRAINT liability_movements_reverses_movement_id_fkey FOREIGN KEY (reverses_movement_id) REFERENCES finance1.liability_movements(id);


--
-- Name: loan_payments loan_payments_liability_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_payments
    ADD CONSTRAINT loan_payments_liability_id_fkey FOREIGN KEY (liability_id) REFERENCES finance1.loan_terms(liability_id);


--
-- Name: loan_payments loan_payments_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_payments
    ADD CONSTRAINT loan_payments_transaction_id_fkey FOREIGN KEY (transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: loan_term_changes loan_term_changes_liability_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_term_changes
    ADD CONSTRAINT loan_term_changes_liability_id_fkey FOREIGN KEY (liability_id) REFERENCES finance1.loan_terms(liability_id);


--
-- Name: loan_terms loan_terms_liability_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.loan_terms
    ADD CONSTRAINT loan_terms_liability_id_fkey FOREIGN KEY (liability_id) REFERENCES finance1.liabilities(id);


--
-- Name: monthly_closing_balances monthly_closing_balances_account_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.monthly_closing_balances
    ADD CONSTRAINT monthly_closing_balances_account_id_fkey FOREIGN KEY (account_id) REFERENCES finance1.accounts(id);


--
-- Name: monthly_closing_balances monthly_closing_balances_closing_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.monthly_closing_balances
    ADD CONSTRAINT monthly_closing_balances_closing_id_fkey FOREIGN KEY (closing_id) REFERENCES finance1.monthly_closing(id);


--
-- Name: password_reset_tokens password_reset_tokens_user_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES finance1.users(id) ON DELETE CASCADE;


--
-- Name: recurring_decisions recurring_decisions_recurring_item_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_decisions
    ADD CONSTRAINT recurring_decisions_recurring_item_id_fkey FOREIGN KEY (recurring_item_id) REFERENCES finance1.recurring_items(id) ON DELETE CASCADE;


--
-- Name: recurring_decisions recurring_decisions_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.recurring_decisions
    ADD CONSTRAINT recurring_decisions_transaction_id_fkey FOREIGN KEY (transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: savings_details savings_details_account_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.savings_details
    ADD CONSTRAINT savings_details_account_id_fkey FOREIGN KEY (account_id) REFERENCES finance1.accounts(id);


--
-- Name: transactions transactions_adjusts_transaction_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.transactions
    ADD CONSTRAINT transactions_adjusts_transaction_id_fkey FOREIGN KEY (adjusts_transaction_id) REFERENCES finance1.transactions(id);


--
-- Name: user_sessions user_sessions_user_id_fkey; Type: FK CONSTRAINT; Schema: finance1; Owner: -
--

ALTER TABLE ONLY finance1.user_sessions
    ADD CONSTRAINT user_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES finance1.users(id) ON DELETE CASCADE;


--
-- PostgreSQL database dump complete
--


