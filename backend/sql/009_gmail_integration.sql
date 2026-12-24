/* =====================================================================
   009 — Trang Cài đặt và Kết nối Gmail
   ---------------------------------------------------------------------
   Chạy SAU 008_dashboard.sql. Chạy lại được (ADD COLUMN IF NOT EXISTS /
   CREATE TABLE IF NOT EXISTS / khối DO có kiểm tra). Không gắn tên schema:
   chạy với search_path = finance1.

   Không đụng bảng tiền, sổ cái, sp_save_transaction. Với bảng orders chỉ thêm
   một chỉ mục duy nhất một phần (mục 4).

   Nội dung (specs/009-gmail-integration-settings/data-model.md):
     1. Mở rộng gmail_account (§1) + chuyển dữ liệu cũ
     2. gmail_oauth_states, gmail_sync_settings (§2, §3)
     3. gmail_messages, gmail_sync_runs, gmail_sync_run_items (§6, §4, §5)
     4. uq_orders_family_email trên orders (§7)
   ===================================================================== */

/* ---------------------------------------------------------------------
   1. gmail_account — liên kết Gmail
   --------------------------------------------------------------------- */
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS label                 varchar(50);
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS linked_by_user_id     uuid;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS linked_at             timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS granted_scopes        text;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS relink_count          int NOT NULL DEFAULT 0;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS status                text NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS paused                boolean NOT NULL DEFAULT false;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_listed_at        timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_sync_started_at  timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_sync_finished_at timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_sync_status      text;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_success_at       timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS next_sync_at          timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS consecutive_failures  int NOT NULL DEFAULT 0;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_error_code       text;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS last_error_at         timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS current_run_id        uuid;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS lease_until           timestamptz;
ALTER TABLE gmail_account ADD COLUMN IF NOT EXISTS updated_at            timestamptz NOT NULL DEFAULT now();

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_gmail_account_status'
                     AND conrelid = 'gmail_account'::regclass) THEN
        ALTER TABLE gmail_account ADD CONSTRAINT ck_gmail_account_status
            CHECK (status IN ('INITIAL_SYNC', 'ACTIVE', 'TEMP_ERROR', 'NEEDS_RECONNECT'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS ix_gmail_account_family ON gmail_account (family_id);
CREATE INDEX IF NOT EXISTS ix_gmail_account_due ON gmail_account (next_sync_at) WHERE paused = false;

-- Chuyển dữ liệu cũ: chỉ dòng chưa chuyển (linked_at IS NULL).
UPDATE gmail_account
SET linked_at       = coalesce(created_at::timestamptz, now()),
    email           = lower(email),
    status          = CASE WHEN refresh_token IS NULL THEN 'NEEDS_RECONNECT' ELSE 'ACTIVE' END,
    last_error_code = CASE WHEN refresh_token IS NULL THEN 'GOOGLE_REFRESH_MISSING' END,
    last_error_at   = CASE WHEN refresh_token IS NULL THEN now() END,
    next_sync_at    = CASE WHEN refresh_token IS NULL THEN NULL ELSE now() END,
    updated_at      = now()
WHERE linked_at IS NULL;

-- Một địa chỉ Gmail thuộc tối đa một liên kết (FR-009, FR-010).
DO $$
DECLARE
    dup record;
    has_dup boolean := false;
BEGIN
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'uq_gmail_account_email') THEN
        RETURN;
    END IF;
    FOR dup IN
        SELECT lower(email) AS email, count(*) AS n, string_agg(id::text, ', ') AS ids
        FROM gmail_account
        WHERE email IS NOT NULL
        GROUP BY lower(email)
        HAVING count(*) > 1
    LOOP
        has_dup := true;
        RAISE NOTICE '009: địa chỉ Gmail % trùng ở % liên kết (id: %)', dup.email, dup.n, dup.ids;
    END LOOP;
    IF has_dup THEN
        RAISE NOTICE '009: CHƯA tạo uq_gmail_account_email. Hủy liên kết trùng rồi chạy lại script.';
    ELSE
        CREATE UNIQUE INDEX uq_gmail_account_email ON gmail_account (lower(email)) WHERE email IS NOT NULL;
    END IF;
END $$;

/* ---------------------------------------------------------------------
   2. Phiên liên kết đang chờ Google, thiết lập đồng bộ của gia đình
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS gmail_oauth_states (
    state         text PRIMARY KEY,
    family_id     uuid        NOT NULL,
    user_id       uuid        NOT NULL,
    purpose       text        NOT NULL,
    link_id       int4,
    code_verifier text        NOT NULL,
    return_origin text        NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    expires_at    timestamptz NOT NULL,
    used_at       timestamptz,
    CONSTRAINT ck_gmail_oauth_purpose CHECK (purpose IN ('CONNECT', 'RECONNECT')),
    CONSTRAINT ck_gmail_oauth_link CHECK (purpose = 'CONNECT' OR link_id IS NOT NULL)
);

CREATE TABLE IF NOT EXISTS gmail_sync_settings (
    family_id             uuid PRIMARY KEY,
    auto_sync_enabled     boolean     NOT NULL DEFAULT true,
    interval_minutes      int         NOT NULL DEFAULT 15,
    initial_lookback_days int         NOT NULL DEFAULT 30,
    updated_by_user_id    uuid,
    updated_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_gmail_sync_interval CHECK (interval_minutes IN (15, 30, 60, 360)),
    CONSTRAINT ck_gmail_sync_lookback CHECK (initial_lookback_days IN (7, 30, 90))
);

/* ---------------------------------------------------------------------
   3. Trạng thái từng email, lượt đồng bộ, email trong lượt
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS gmail_messages (
    id                  bigserial PRIMARY KEY,
    family_id           uuid        NOT NULL,
    mailbox_email       text        NOT NULL,
    message_id          text        NOT NULL,
    link_id             int4 REFERENCES gmail_account (id) ON DELETE SET NULL,
    status              text        NOT NULL,
    attempts            int         NOT NULL DEFAULT 0,
    reason_code         text,
    subject             text,
    received_at         timestamptz,
    order_id            int4 REFERENCES orders (id) ON DELETE SET NULL,
    first_seen_at       timestamptz NOT NULL DEFAULT now(),
    last_attempt_at     timestamptz,
    resolved_by_user_id uuid,
    resolved_at         timestamptz,
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_gmail_messages_status
        CHECK (status IN ('PENDING', 'ORDER_CREATED', 'DUPLICATE', 'FAILED', 'IGNORED')),
    CONSTRAINT uq_gmail_messages_mailbox_msg UNIQUE (family_id, mailbox_email, message_id)
);
CREATE INDEX IF NOT EXISTS ix_gmail_messages_queue
    ON gmail_messages (family_id, mailbox_email, status, first_seen_at);

CREATE TABLE IF NOT EXISTS gmail_sync_runs (
    id                   uuid PRIMARY KEY,
    family_id            uuid        NOT NULL,
    link_id              int4 REFERENCES gmail_account (id) ON DELETE SET NULL,
    mailbox_email        text,
    trigger              text        NOT NULL,
    triggered_by_user_id uuid,
    status               text        NOT NULL,
    started_at           timestamptz NOT NULL,
    finished_at          timestamptz,
    found_count          int         NOT NULL DEFAULT 0,
    created_count        int         NOT NULL DEFAULT 0,
    skipped_count        int         NOT NULL DEFAULT 0,
    failed_count         int         NOT NULL DEFAULT 0,
    pending_count        int         NOT NULL DEFAULT 0,
    error_code           text,
    has_changes          boolean     NOT NULL DEFAULT false,
    CONSTRAINT ck_gmail_runs_trigger CHECK (trigger IN ('INITIAL', 'AUTO', 'MANUAL', 'RETRY')),
    CONSTRAINT ck_gmail_runs_status CHECK (status IN ('RUNNING', 'SUCCESS', 'PARTIAL', 'FAILED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS ix_gmail_runs_family ON gmail_sync_runs (family_id, started_at DESC);
CREATE INDEX IF NOT EXISTS ix_gmail_runs_link ON gmail_sync_runs (link_id, started_at DESC);

CREATE TABLE IF NOT EXISTS gmail_sync_run_items (
    id            bigserial PRIMARY KEY,
    run_id        uuid        NOT NULL REFERENCES gmail_sync_runs (id) ON DELETE CASCADE,
    message_ref   bigint      NOT NULL REFERENCES gmail_messages (id) ON DELETE CASCADE,
    outcome       text        NOT NULL,
    reason_code   text,
    order_id      int4,
    auto_attached boolean,
    processed_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_gmail_run_items_outcome
        CHECK (outcome IN ('ORDER_CREATED', 'DUPLICATE', 'FAILED', 'DEFERRED'))
);
CREATE INDEX IF NOT EXISTS ix_gmail_run_items_run ON gmail_sync_run_items (run_id);

/* ---------------------------------------------------------------------
   4. orders: một email không tạo quá một đơn (research R8, lớp 3)
   --------------------------------------------------------------------- */
DO $$
DECLARE
    dup record;
    has_dup boolean := false;
BEGIN
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'uq_orders_family_email') THEN
        RETURN;
    END IF;
    FOR dup IN
        SELECT family_id, email_id, count(*) AS n, string_agg(id::text, ', ') AS ids
        FROM orders
        WHERE email_id IS NOT NULL
        GROUP BY family_id, email_id
        HAVING count(*) > 1
    LOOP
        has_dup := true;
        RAISE NOTICE '009: email % của gia đình % có % đơn (id: %)', dup.email_id, dup.family_id, dup.n, dup.ids;
    END LOOP;
    IF has_dup THEN
        RAISE NOTICE '009: CHƯA tạo uq_orders_family_email. Xử lý đơn trùng rồi chạy lại script.';
    ELSE
        CREATE UNIQUE INDEX uq_orders_family_email ON orders (family_id, email_id) WHERE email_id IS NOT NULL;
    END IF;
END $$;
