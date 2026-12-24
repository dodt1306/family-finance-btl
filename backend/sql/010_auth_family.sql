/* =====================================================================
   010 — Đăng nhập, đăng ký, tạo gia đình và quản lý thành viên
   ---------------------------------------------------------------------
   Chạy SAU 009_gmail_integration.sql. Chạy lại được (ADD COLUMN IF NOT
   EXISTS / CREATE TABLE IF NOT EXISTS / khối DO có kiểm tra). Không gắn
   tên schema: chạy với search_path = finance1.

   Không đụng bảng tiền, sổ cái, sp_save_transaction. Hàm giải tán gia
   đình (mục 8) chỉ xóa gia đình KHÔNG có dữ liệu tài chính.

   Nội dung (specs/010-auth-family-members/data-model.md):
     1. users: tên hiển thị, gia đình tùy chọn, chống trùng (§1)
     2. families: người tạo, chống tạo trùng (§2)
     3. user_sessions: phiên đăng nhập thu hồi được (§3)
     4. family_invitations: lời mời (§4)
     5. family_activities: nhật ký gia đình (§5)
     6. password_reset_tokens: đặt lại mật khẩu (§6)
     7. auth_throttle: chống dò (§7)
     8. fn_family_has_financial_data, fn_dissolve_empty_family (§8)
   ===================================================================== */

/* ---------------------------------------------------------------------
   1. users
   --------------------------------------------------------------------- */

-- Cổng kiểm tra trùng (không phân biệt hoa thường). Có trùng: dừng, không tự sửa dữ liệu (research R4).
DO $$
DECLARE
    dups text;
BEGIN
    SELECT string_agg(format('%s "%s" (%s tài khoản)', kind, val, n), '; ')
    INTO dups
    FROM (
        SELECT 'username' AS kind, lower(username) AS val, count(*) AS n
        FROM users GROUP BY lower(username) HAVING count(*) > 1
        UNION ALL
        SELECT 'email', lower(email), count(*)
        FROM users WHERE email IS NOT NULL GROUP BY lower(email) HAVING count(*) > 1
    ) d;
    IF dups IS NOT NULL THEN
        RAISE EXCEPTION 'Trùng tên đăng nhập/email (không phân biệt hoa thường), xử lý tay trước khi chạy 010: %', dups;
    END IF;
END $$;

ALTER TABLE users ADD COLUMN IF NOT EXISTS display_name            varchar(60);
ALTER TABLE users ADD COLUMN IF NOT EXISTS family_joined_at        timestamptz;
ALTER TABLE users ADD COLUMN IF NOT EXISTS registration_request_id uuid;
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_login_at           timestamptz;
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_changed_at     timestamptz;

ALTER TABLE users ALTER COLUMN family_id DROP NOT NULL;
ALTER TABLE users ALTER COLUMN role DROP NOT NULL;
ALTER TABLE users ALTER COLUMN role DROP DEFAULT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'uq_users_registration_request' AND conrelid = 'users'::regclass) THEN
        ALTER TABLE users ADD CONSTRAINT uq_users_registration_request UNIQUE (registration_request_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_users_family_role' AND conrelid = 'users'::regclass) THEN
        ALTER TABLE users ADD CONSTRAINT ck_users_family_role CHECK ((family_id IS NULL) = (role IS NULL));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_users_role' AND conrelid = 'users'::regclass) THEN
        ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IS NULL OR role IN ('ADMIN', 'MEMBER'));
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_users_username_lower ON users (lower(username));
CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email_lower ON users (lower(email)) WHERE email IS NOT NULL;

-- Xóa gia đình không bao giờ được xóa tài khoản: CASCADE -> RESTRICT (data-model §1).
ALTER TABLE users DROP CONSTRAINT IF EXISTS fk_users_family;
ALTER TABLE users ADD CONSTRAINT fk_users_family
    FOREIGN KEY (family_id) REFERENCES families (id) ON DELETE RESTRICT;

UPDATE users SET display_name = username WHERE display_name IS NULL;
UPDATE users SET family_joined_at = created_at WHERE family_id IS NOT NULL AND family_joined_at IS NULL;

/* ---------------------------------------------------------------------
   2. families
   --------------------------------------------------------------------- */
ALTER TABLE families ADD COLUMN IF NOT EXISTS created_at        timestamptz NOT NULL DEFAULT now();
ALTER TABLE families ADD COLUMN IF NOT EXISTS created_by        uuid REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE families ADD COLUMN IF NOT EXISTS create_request_id uuid;
ALTER TABLE families ADD COLUMN IF NOT EXISTS updated_at        timestamptz NOT NULL DEFAULT now();

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'uq_families_create_request' AND conrelid = 'families'::regclass) THEN
        ALTER TABLE families ADD CONSTRAINT uq_families_create_request UNIQUE (create_request_id);
    END IF;
    -- NOT VALID: tên cũ (ví dụ 'haha') không chặn migration; ứng dụng kiểm tra khi tạo / đổi tên.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_families_name_len' AND conrelid = 'families'::regclass) THEN
        ALTER TABLE families ADD CONSTRAINT ck_families_name_len
            CHECK (char_length(btrim(name)) BETWEEN 2 AND 60) NOT VALID;
    END IF;
END $$;

/* ---------------------------------------------------------------------
   3. user_sessions — mỗi hàng là một lần đăng nhập (research R1)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS user_sessions (
    id            uuid PRIMARY KEY,
    user_id       uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    remember_me   boolean     NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    expires_at    timestamptz NOT NULL,
    last_seen_at  timestamptz NOT NULL,
    revoked_at    timestamptz,
    revoke_reason text CHECK (revoke_reason IS NULL
                              OR revoke_reason IN ('LOGOUT', 'LOGOUT_OTHERS', 'PASSWORD_CHANGED', 'PASSWORD_RESET')),
    user_agent    varchar(255)
);

CREATE INDEX IF NOT EXISTS idx_user_sessions_user_active ON user_sessions (user_id) WHERE revoked_at IS NULL;

/* ---------------------------------------------------------------------
   4. family_invitations (research R8)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS family_invitations (
    id         uuid PRIMARY KEY,
    family_id  uuid        NOT NULL REFERENCES families (id) ON DELETE CASCADE,
    code       char(8)     NOT NULL UNIQUE,
    role       text        NOT NULL CHECK (role IN ('ADMIN', 'MEMBER')),
    note       varchar(60),
    created_by uuid REFERENCES users (id) ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    status     text        NOT NULL DEFAULT 'PENDING'
                           CHECK (status IN ('PENDING', 'USED', 'REVOKED', 'EXPIRED')),
    used_by    uuid REFERENCES users (id) ON DELETE SET NULL,
    used_at    timestamptz,
    revoked_by uuid REFERENCES users (id) ON DELETE SET NULL,
    revoked_at timestamptz,
    request_id uuid,
    CONSTRAINT ck_invitation_code CHECK (code ~ '^[A-HJ-KM-NP-Z2-9]{8}$'),
    CONSTRAINT ck_invitation_used CHECK ((status = 'USED') = (used_by IS NOT NULL AND used_at IS NOT NULL)),
    CONSTRAINT uq_invitations_family_request UNIQUE (family_id, request_id)
);

CREATE INDEX IF NOT EXISTS idx_invitations_family_pending
    ON family_invitations (family_id, expires_at) WHERE status = 'PENDING';

/* ---------------------------------------------------------------------
   5. family_activities — nhật ký chỉ ghi thêm (research R10)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS family_activities (
    id             bigserial PRIMARY KEY,
    family_id      uuid        NOT NULL REFERENCES families (id) ON DELETE CASCADE,
    type           text        NOT NULL CHECK (type IN (
                       'FAMILY_CREATED', 'FAMILY_RENAMED', 'INVITATION_CREATED', 'INVITATION_REVOKED',
                       'INVITATION_EXPIRED', 'MEMBER_JOINED', 'ROLE_CHANGED', 'MEMBER_REMOVED', 'MEMBER_LEFT')),
    actor_user_id  uuid REFERENCES users (id) ON DELETE SET NULL,
    target_user_id uuid REFERENCES users (id) ON DELETE SET NULL,
    invitation_id  uuid REFERENCES family_invitations (id) ON DELETE SET NULL,
    details        jsonb       NOT NULL DEFAULT '{}',
    occurred_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_family_activities_family ON family_activities (family_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_family_activities_departed
    ON family_activities (family_id, target_user_id) WHERE type IN ('MEMBER_LEFT', 'MEMBER_REMOVED');

-- Thành viên có sẵn: một hàng MEMBER_JOINED (via = MIGRATION) để nhật ký không trống và có ngày tham gia.
INSERT INTO family_activities (family_id, type, actor_user_id, target_user_id, details, occurred_at)
SELECT u.family_id, 'MEMBER_JOINED', u.id, u.id,
       jsonb_build_object('role', u.role, 'via', 'MIGRATION'), u.created_at
FROM users u
WHERE u.family_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM family_activities a
                  WHERE a.family_id = u.family_id AND a.target_user_id = u.id AND a.type = 'MEMBER_JOINED');

/* ---------------------------------------------------------------------
   6. password_reset_tokens — chỉ lưu SHA-256 của token (research R11)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS password_reset_tokens (
    id           uuid PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash   char(64)    NOT NULL UNIQUE,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL,
    status       text        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'USED', 'SUPERSEDED')),
    used_at      timestamptz,
    mail_status  text        NOT NULL DEFAULT 'QUEUED' CHECK (mail_status IN ('QUEUED', 'SENT', 'FAILED')),
    mail_error   varchar(255),
    requested_ip varchar(64)
);

CREATE INDEX IF NOT EXISTS idx_reset_tokens_user_recent ON password_reset_tokens (user_id, created_at DESC);

/* ---------------------------------------------------------------------
   7. auth_throttle — chống dò mật khẩu / mã mời (research R6)
   --------------------------------------------------------------------- */
CREATE TABLE IF NOT EXISTS auth_throttle (
    key               varchar(160) PRIMARY KEY,
    attempts          int         NOT NULL,
    window_started_at timestamptz NOT NULL,
    locked_until      timestamptz,
    updated_at        timestamptz NOT NULL DEFAULT now()
);

/* ---------------------------------------------------------------------
   8. Hàm gia đình (research R9)
   --------------------------------------------------------------------- */
CREATE OR REPLACE FUNCTION fn_family_has_financial_data(p_family uuid) RETURNS boolean
LANGUAGE plpgsql STABLE AS $$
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

-- Giải tán gia đình trống. Thông điệp lỗi dạng "CODE: message" để StoredProcedureErrors đọc ra mã.
CREATE OR REPLACE FUNCTION fn_dissolve_empty_family(p_family uuid) RETURNS void
LANGUAGE plpgsql AS $$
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
