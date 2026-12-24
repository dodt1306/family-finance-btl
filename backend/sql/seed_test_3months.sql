/* =====================================================================================================
   seed_test_3months.sql — XÓA TOÀN BỘ dữ liệu schema finance1 rồi nạp dữ liệu test 3 tháng (09–11/2026).

   !!! CẢNH BÁO: script TRUNCATE mọi bảng trong finance1 (người dùng, giao dịch, sổ cái, đơn hàng, Gmail...).
   !!! Không nạp lại đơn hàng và liên kết Gmail: các bảng orders, order_items, gmail_*, auto_configs để trống.
   !!! Sao lưu trước khi chạy. Chạy trong MỘT transaction: lỗi ở bất kỳ bước nào thì không có gì thay đổi.

   Mọi bút toán đi qua đúng stored procedure của ứng dụng (sp_save_transaction, sp_close_month,
   sp_record_*...), nên sổ cái, số dư tài khoản, dư nợ và quỹ khớp nhau như dữ liệu tạo từ giao diện.
   Cột created_at của các bảng sổ cái là thời điểm chạy script (bảng chỉ ghi thêm, không sửa được).

   Tài khoản đăng nhập (mật khẩu chung: Test@1234)
     chong     ADMIN  — người tạo gia đình
     vo        ADMIN  — vào bằng lời mời (MEMBER), sau đó được nâng ADMIN
     con       MEMBER — vào bằng lời mời
     nguoi.cu  (không gia đình) — đã tự rời gia đình
     tam.tru   (không gia đình) — bị ADMIN xóa khỏi gia đình
     khach     (không gia đình) — mới đăng ký, chưa vào gia đình nào

   Các tình huống có trong dữ liệu
     Thu nhập: lương chồng 50.000.000, lương vợ 30.000.000 mỗi tháng, nộp hết về quỹ chung (chuyển SALARY → CASH);
               tháng 11 vợ nhận 31.000.000, còn 1.000.000 chưa nộp (để thử nút "Nộp về quỹ").
     Tháng   : 09 đã chốt; 10 chốt → mở lại (bản chốt SUPERSEDED) → bổ sung → chốt lại; 11 đang mở.
     Giao dịch: thu / chi / chuyển khoản; owner HUSBAND / WIFE / FAMILY; sửa (version 2); xóa (VOIDED);
               điều chỉnh tháng đã chốt có thay thế và không thay thế (ADJUSTMENT).
     Tài khoản: SALARY, CASH (Tài khoản chi tiêu chung = quỹ chung), BANK, FUND, SAVINGS (3 sổ, 1 sổ tất toán + đóng), ADVANCE (2), 1 tài khoản đã đóng.
     Quỹ     : GENERAL (có mục tiêu, bị khóa), YEARLY, DEBT, PARENTS, 1 quỹ đã đóng; nộp quỹ định kỳ mỗi tháng
               09–11 (khẩn cấp 5tr, du lịch 3tr, trả nợ bố mẹ 5tr, biếu bố mẹ 2tr); phân bổ ban đầu,
               nạp vào phần chưa phân bổ rồi phân bổ, chuyển giữa quỹ, lô bị hủy, chi từ quỹ, rút phần chưa phân bổ.
     Nợ      : vay ngân hàng có lịch trả (trả đúng hạn, trả trễ, đổi lãi suất, trả trước giảm số trả mỗi kỳ);
               nợ bố mẹ (trả từ quỹ DEBT, trả trực tiếp, điều chỉnh tay dư nợ); vay bạn đã trả hết (PAID_OFF).
     Định kỳ : FIXED và CYCLIC; nhận, bỏ qua, nhận với số tiền khác, đang chờ, chưa tới ngày, đã lưu trữ, tạm dừng.
     Tạm ứng : số dư ban đầu âm, chi hộ, hoàn trả đủ / một phần (advance_allocations).
     Khác    : lời mời PENDING / USED / REVOKED / EXPIRED, nhật ký gia đình, phiên đăng nhập, mã đặt lại
               mật khẩu, cấu hình dashboard có lịch sử SAVE / RESET_DEFAULT / RESTORE.
   ===================================================================================================== */

BEGIN;
SET LOCAL search_path = finance1;

/* ---------------------------------------------------------------- 0. Xóa sạch */
DO $$
DECLARE v_list text;
BEGIN
    SELECT string_agg(format('finance1.%I', tablename), ', ') INTO v_list
    FROM pg_tables WHERE schemaname = 'finance1';
    EXECUTE 'TRUNCATE ' || v_list;
END $$;

/* ---------------------------------------------------------------- 1. Hàm hỗ trợ (chỉ tồn tại trong phiên) */
CREATE TEMP TABLE seed_ref (k text PRIMARY KEY, id uuid NOT NULL);

CREATE FUNCTION pg_temp.fam() RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT 'a0000000-0000-4000-8000-000000000001'::uuid $$;

CREATE FUNCTION pg_temp.u(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    IF p IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO STRICT v FROM finance1.users WHERE username = p;
    RETURN v;
END $$;

CREATE FUNCTION pg_temp.acc(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    IF p IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO STRICT v FROM finance1.accounts WHERE family_id = pg_temp.fam() AND name = p;
    RETURN v;
END $$;

CREATE FUNCTION pg_temp.fund(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    IF p IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO STRICT v FROM finance1.funds WHERE family_id = pg_temp.fam() AND name = p;
    RETURN v;
END $$;

CREATE FUNCTION pg_temp.liab(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    IF p IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO STRICT v FROM finance1.liabilities WHERE family_id = pg_temp.fam() AND name = p;
    RETURN v;
END $$;

CREATE FUNCTION pg_temp.ri(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    IF p IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO STRICT v FROM finance1.recurring_items WHERE family_id = pg_temp.fam() AND name = p;
    RETURN v;
END $$;

CREATE FUNCTION pg_temp.ref(p text) RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v uuid;
BEGIN
    SELECT id INTO STRICT v FROM seed_ref WHERE k = p;
    RETURN v;
END $$;

/* Ghi một giao dịch qua sp_save_transaction (giống TransactionService.save). */
CREATE FUNCTION pg_temp.tx(p_date date, p_type text, p_amount bigint, p_from text, p_to text, p_note text,
                           p_actor text, owner text DEFAULT 'FAMILY', fund text DEFAULT NULL,
                           liab text DEFAULT NULL, ref text DEFAULT NULL, source text DEFAULT 'MANUAL',
                           ri text DEFAULT NULL, month text DEFAULT NULL)
RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE v_id uuid := gen_random_uuid();
BEGIN
    CALL finance1.sp_save_transaction(
        v_id, p_type, p_amount, pg_temp.acc(p_from), pg_temp.acc(p_to), p_note, p_date,
        coalesce(month, to_char(p_date, 'YYYY-MM')), source, pg_temp.fam(), owner,
        pg_temp.fund(fund), pg_temp.liab(liab), pg_temp.ri(ri), pg_temp.u(p_actor),
        'seed:' || v_id, NULL, NULL, NULL);
    IF ref IS NOT NULL THEN
        INSERT INTO seed_ref VALUES (ref, v_id);
    END IF;
    RETURN v_id;
END $$;

/* Nhận gợi ý định kỳ (RecurringSuggestionService.accept). */
CREATE FUNCTION pg_temp.rec_accept(p_item text, p_month text, p_actor text, p_amount bigint DEFAULT NULL)
RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE
    r      finance1.recurring_items%ROWTYPE;
    v_id   uuid := gen_random_uuid();
    v_amt  bigint;
    v_date date;
    v_idx  int;
    v_m    date := to_date(p_month || '-01', 'YYYY-MM-DD');
BEGIN
    SELECT * INTO STRICT r FROM finance1.recurring_items WHERE id = pg_temp.ri(p_item);
    IF r.pattern_type = 'FIXED' THEN
        v_amt := r.fixed_amount;
    ELSE
        v_idx := mod(((extract(year FROM v_m) * 12 + extract(month FROM v_m))
                     - (substr(r.start_month, 1, 4)::int * 12 + substr(r.start_month, 6, 2)::int))::int,
                     r.cycle_length) + 1;
        SELECT amount INTO STRICT v_amt FROM finance1.recurring_amount_patterns
        WHERE recurring_item_id = r.id AND cycle_index = v_idx;
    END IF;
    v_amt := coalesce(p_amount, v_amt);
    v_date := v_m + (least(r.suggestion_day, extract(day FROM (v_m + interval '1 month - 1 day'))::int) - 1);

    CALL finance1.sp_save_transaction(
        v_id, r.type, v_amt,
        CASE WHEN r.type IN ('EXPENSE', 'TRANSFER') THEN r.account_from END,
        CASE WHEN r.type IN ('INCOME', 'TRANSFER') THEN r.account_to END,
        coalesce(r.note, r.name), v_date, p_month, 'RECURRING', pg_temp.fam(), r.owner_type,
        CASE WHEN r.type = 'TRANSFER' OR (r.type = 'EXPENSE' AND r.liability_id IS NOT NULL) THEN r.fund_id END,
        CASE WHEN r.type = 'EXPENSE' THEN r.liability_id END,
        r.id, pg_temp.u(p_actor), gen_random_uuid()::text, NULL, NULL, NULL);

    INSERT INTO finance1.recurring_decisions (recurring_item_id, month, family_id, status, transaction_id,
                                              version, decided_by, decided_at)
    VALUES (r.id, p_month, pg_temp.fam(), 'ACCEPTED', v_id, 0, pg_temp.u(p_actor), v_date + time '20:00');
    RETURN v_id;
END $$;

CREATE FUNCTION pg_temp.rec_skip(p_item text, p_month text, p_actor text, p_at timestamptz)
RETURNS void LANGUAGE sql AS $$
    INSERT INTO finance1.recurring_decisions (recurring_item_id, month, family_id, status, transaction_id,
                                              version, decided_by, decided_at)
    VALUES (pg_temp.ri(p_item), p_month, pg_temp.fam(), 'SKIPPED', NULL, 0, pg_temp.u(p_actor), p_at);
$$;

/* Trả một kỳ khoản vay: 2 giao dịch gốc + lãi, cùng payment_group (TransactionService.recordLoanPayment). */
CREATE FUNCTION pg_temp.loan_pay(p_date date, p_no int, p_principal bigint, p_interest bigint,
                                 p_from text, p_actor text) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    v_l   uuid := pg_temp.liab('Vay mua nhà VCB');
    v_c   text;
    v_g   uuid := gen_random_uuid();
    v_tx  uuid;
BEGIN
    SELECT contract_no INTO STRICT v_c FROM finance1.loan_terms WHERE liability_id = v_l;
    v_tx := pg_temp.tx(p_date, 'EXPENSE', p_principal, p_from, NULL,
                       format('Trả gốc vay %s kỳ %s', v_c, p_no), p_actor, liab => 'Vay mua nhà VCB');
    CALL finance1.sp_record_loan_payment(v_tx, v_l, pg_temp.fam(), v_g, 'PRINCIPAL', p_no, NULL);
    v_tx := pg_temp.tx(p_date, 'EXPENSE', p_interest, p_from, NULL,
                       format('Lãi vay %s kỳ %s', v_c, p_no), p_actor);
    CALL finance1.sp_record_loan_payment(v_tx, v_l, pg_temp.fam(), v_g, 'INTEREST', p_no, NULL);
END $$;

/* Một lô phân bổ quỹ trên tài khoản "Quỹ gia đình". p_lines: [{"from": tên|null, "to": tên|null, "amount": N}] */
CREATE FUNCTION pg_temp.fund_move(p_date date, p_lines jsonb, p_note text, p_actor text, ref text DEFAULT NULL)
RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE
    v_batch uuid := gen_random_uuid();
    v_lines jsonb;
BEGIN
    SELECT jsonb_agg(jsonb_build_object('from', pg_temp.fund(l ->> 'from'),
                                        'to', pg_temp.fund(l ->> 'to'),
                                        'amount', (l ->> 'amount')::bigint))
    INTO v_lines FROM jsonb_array_elements(p_lines) l;
    CALL finance1.sp_record_fund_movements(pg_temp.fam(), pg_temp.acc('Quỹ gia đình'), v_batch, v_lines::text,
                                           p_date, p_note, pg_temp.u(p_actor), 'fund-move:' || gen_random_uuid());
    IF ref IS NOT NULL THEN
        INSERT INTO seed_ref VALUES (ref, v_batch);
    END IF;
    RETURN v_batch;
END $$;

/* Hoàn trả tạm ứng + phân bổ (TransactionService repay). p_lines: [{"itemType","itemId","amount"}] */
CREATE FUNCTION pg_temp.adv_repay(p_date date, p_from text, p_adv text, p_lines jsonb, p_actor text)
RETURNS uuid LANGUAGE plpgsql AS $$
DECLARE
    v_sum bigint;
    v_tx  uuid;
BEGIN
    SELECT sum((l ->> 'amount')::bigint) INTO v_sum FROM jsonb_array_elements(p_lines) l;
    v_tx := pg_temp.tx(p_date, 'TRANSFER', v_sum, p_from, p_adv,
                       format('Hoàn trả %s: %s khoản', p_adv, jsonb_array_length(p_lines)), p_actor);
    CALL finance1.sp_record_advance_allocations(pg_temp.fam(), pg_temp.acc(p_adv), v_tx, p_lines::text,
                                                pg_temp.u(p_actor));
    RETURN v_tx;
END $$;

/* ---------------------------------------------------------------- 2. Người dùng, gia đình, lời mời */
DO $$
DECLARE
    h   text := '$2a$10$cHrEQYxy.z0dFDiyrgmp/.R3v1U0MYRsZOo3iH17PXJuH8t9O1YbG';   -- BCrypt("Test@1234")
    f   uuid := pg_temp.fam();
BEGIN
    INSERT INTO users (id, username, password, email, family_id, role, created_at, updated_at, display_name,
                       family_joined_at, last_login_at, password_changed_at) VALUES
    ('a0000000-0000-4000-8000-0000000000c1', 'chong',    h, 'chong.test@example.com',    NULL, NULL,
     '2026-09-01 07:30', '2026-09-01 07:30', 'Chồng',            NULL, '2026-11-24 08:00+07', '2026-09-01 07:30+07'),
    ('a0000000-0000-4000-8000-0000000000c2', 'vo',       h, 'vo.test@example.com',       NULL, NULL,
     '2026-09-01 07:45', '2026-10-02 08:10', 'Vợ',               NULL, '2026-11-23 21:00+07', '2026-10-02 08:10+07'),
    ('a0000000-0000-4000-8000-0000000000c3', 'con',      h, 'con.test@example.com',      NULL, NULL,
     '2026-09-03 19:00', '2026-09-03 19:00', 'Con',              NULL, '2026-11-20 18:00+07', '2026-09-03 19:00+07'),
    ('a0000000-0000-4000-8000-0000000000c4', 'nguoi.cu', h, 'nguoicu.test@example.com',  NULL, NULL,
     '2026-09-04 09:00', '2026-10-10 10:00', 'Người đã rời',     NULL, '2026-10-10 09:55+07', '2026-09-04 09:00+07'),
    ('a0000000-0000-4000-8000-0000000000c5', 'tam.tru',  h, 'tamtru.test@example.com',   NULL, NULL,
     '2026-09-06 14:00', '2026-10-25 20:00', 'Người bị xóa',     NULL, '2026-10-20 14:00+07', '2026-09-06 14:00+07'),
    ('a0000000-0000-4000-8000-0000000000c6', 'khach',    h, 'khach.test@example.com',    NULL, NULL,
     '2026-11-23 10:00', '2026-11-23 10:00', 'Khách chưa vào nhà', NULL, '2026-11-23 10:00+07', '2026-11-23 10:00+07');

    INSERT INTO families (id, name, created_at, created_by, updated_at)
    VALUES (f, 'Gia đình Test', '2026-09-01 07:35+07', pg_temp.u('chong'), '2026-09-02 08:00+07');

    UPDATE users SET family_id = f, role = 'ADMIN',  family_joined_at = '2026-09-01 07:35+07' WHERE username = 'chong';
    UPDATE users SET family_id = f, role = 'ADMIN',  family_joined_at = '2026-09-01 07:50+07' WHERE username = 'vo';
    UPDATE users SET family_id = f, role = 'MEMBER', family_joined_at = '2026-09-03 19:05+07' WHERE username = 'con';

    -- Lời mời: 4 USED, 1 REVOKED, 1 EXPIRED, 1 PENDING
    INSERT INTO family_invitations (id, family_id, code, role, note, created_by, created_at, expires_at, status,
                                    used_by, used_at, revoked_by, revoked_at, request_id) VALUES
    ('a0000000-0000-4000-8000-0000000001a1', f, 'HV8KQ3MN', 'MEMBER', 'Mời vợ',        pg_temp.u('chong'),
     '2026-09-01 07:40+07', '2026-09-08 07:40+07', 'USED', pg_temp.u('vo'), '2026-09-01 07:50+07', NULL, NULL, gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a2', f, 'CN4PX7RT', 'MEMBER', 'Mời con',       pg_temp.u('chong'),
     '2026-09-03 18:30+07', '2026-09-10 18:30+07', 'USED', pg_temp.u('con'), '2026-09-03 19:05+07', NULL, NULL, gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a3', f, 'BN6WZ2HJ', 'MEMBER', 'Mời cô út',     pg_temp.u('vo'),
     '2026-09-04 08:30+07', '2026-09-11 08:30+07', 'USED', pg_temp.u('nguoi.cu'), '2026-09-04 09:05+07', NULL, NULL, gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a4', f, 'TT9AE5KM', 'MEMBER', 'Mời người ở nhờ', pg_temp.u('chong'),
     '2026-09-06 13:30+07', '2026-09-13 13:30+07', 'USED', pg_temp.u('tam.tru'), '2026-09-06 14:05+07', NULL, NULL, gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a5', f, 'RV3GH8PQ', 'ADMIN',  'Gửi nhầm quyền', pg_temp.u('chong'),
     '2026-10-02 09:00+07', '2026-10-09 09:00+07', 'REVOKED', NULL, NULL, pg_temp.u('chong'), '2026-10-02 09:05+07', gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a6', f, 'EX7MN4WA', 'MEMBER', 'Mời ông bà nội', pg_temp.u('vo'),
     '2026-10-20 10:00+07', '2026-10-27 10:00+07', 'EXPIRED', NULL, NULL, NULL, NULL, gen_random_uuid()),
    ('a0000000-0000-4000-8000-0000000001a7', f, 'PD5QK9XY', 'MEMBER', 'Mời ông bà ngoại', pg_temp.u('vo'),
     '2026-11-20 20:00+07', '2026-11-27 20:00+07', 'PENDING', NULL, NULL, NULL, NULL, gen_random_uuid());

    INSERT INTO family_activities (family_id, type, actor_user_id, target_user_id, invitation_id, details, occurred_at) VALUES
    (f, 'FAMILY_CREATED',     pg_temp.u('chong'), NULL, NULL, '{"name":"Nhà mình"}', '2026-09-01 07:35+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('chong'), NULL, 'a0000000-0000-4000-8000-0000000001a1', '{"role":"MEMBER","note":"Mời vợ"}', '2026-09-01 07:40+07'),
    (f, 'MEMBER_JOINED',      pg_temp.u('vo'), pg_temp.u('vo'), 'a0000000-0000-4000-8000-0000000001a1', '{"role":"MEMBER","via":"INVITATION"}', '2026-09-01 07:50+07'),
    (f, 'FAMILY_RENAMED',     pg_temp.u('vo'), NULL, NULL, '{"from":"Nhà mình","to":"Gia đình Test"}', '2026-09-02 08:00+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('chong'), NULL, 'a0000000-0000-4000-8000-0000000001a2', '{"role":"MEMBER","note":"Mời con"}', '2026-09-03 18:30+07'),
    (f, 'MEMBER_JOINED',      pg_temp.u('con'), pg_temp.u('con'), 'a0000000-0000-4000-8000-0000000001a2', '{"role":"MEMBER","via":"INVITATION"}', '2026-09-03 19:05+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('vo'), NULL, 'a0000000-0000-4000-8000-0000000001a3', '{"role":"MEMBER","note":"Mời cô út"}', '2026-09-04 08:30+07'),
    (f, 'MEMBER_JOINED',      pg_temp.u('nguoi.cu'), pg_temp.u('nguoi.cu'), 'a0000000-0000-4000-8000-0000000001a3', '{"role":"MEMBER","via":"INVITATION"}', '2026-09-04 09:05+07'),
    (f, 'ROLE_CHANGED',       pg_temp.u('chong'), pg_temp.u('vo'), NULL, '{"from":"MEMBER","to":"ADMIN"}', '2026-09-05 21:00+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('chong'), NULL, 'a0000000-0000-4000-8000-0000000001a4', '{"role":"MEMBER","note":"Mời người ở nhờ"}', '2026-09-06 13:30+07'),
    (f, 'MEMBER_JOINED',      pg_temp.u('tam.tru'), pg_temp.u('tam.tru'), 'a0000000-0000-4000-8000-0000000001a4', '{"role":"MEMBER","via":"INVITATION"}', '2026-09-06 14:05+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('chong'), NULL, 'a0000000-0000-4000-8000-0000000001a5', '{"role":"ADMIN","note":"Gửi nhầm quyền"}', '2026-10-02 09:00+07'),
    (f, 'INVITATION_REVOKED', pg_temp.u('chong'), NULL, 'a0000000-0000-4000-8000-0000000001a5', '{"note":"Gửi nhầm quyền"}', '2026-10-02 09:05+07'),
    (f, 'MEMBER_LEFT',        pg_temp.u('nguoi.cu'), pg_temp.u('nguoi.cu'), NULL, '{"role":"MEMBER"}', '2026-10-10 10:00+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('vo'), NULL, 'a0000000-0000-4000-8000-0000000001a6', '{"role":"MEMBER","note":"Mời ông bà nội"}', '2026-10-20 10:00+07'),
    (f, 'MEMBER_REMOVED',     pg_temp.u('chong'), pg_temp.u('tam.tru'), NULL, '{"role":"MEMBER"}', '2026-10-25 20:00+07'),
    (f, 'INVITATION_EXPIRED', NULL, NULL, 'a0000000-0000-4000-8000-0000000001a6', '{"note":"Mời ông bà nội"}', '2026-10-27 10:00+07'),
    (f, 'INVITATION_CREATED', pg_temp.u('vo'), NULL, 'a0000000-0000-4000-8000-0000000001a7', '{"role":"MEMBER","note":"Mời ông bà ngoại"}', '2026-11-20 20:00+07');

    -- Phiên đăng nhập (JWT cũ không khớp sid nào → mọi người phải đăng nhập lại)
    INSERT INTO user_sessions (id, user_id, remember_me, created_at, expires_at, last_seen_at, revoked_at, revoke_reason, user_agent) VALUES
    (gen_random_uuid(), pg_temp.u('chong'), false, '2026-10-01 08:00+07', '2026-10-02 08:00+07', '2026-10-01 22:00+07', '2026-10-01 22:00+07', 'LOGOUT', 'Mozilla/5.0 (Windows NT 10.0) Chrome/130'),
    (gen_random_uuid(), pg_temp.u('vo'),    true,  '2026-09-01 07:45+07', '2026-10-01 07:45+07', '2026-10-01 20:00+07', '2026-10-02 08:10+07', 'PASSWORD_RESET', 'Mozilla/5.0 (iPhone) Safari/18'),
    (gen_random_uuid(), pg_temp.u('vo'),    false, '2026-11-10 08:00+07', '2026-11-11 08:00+07', '2026-11-10 09:00+07', '2026-11-12 21:00+07', 'LOGOUT_OTHERS', 'Mozilla/5.0 (Macintosh) Safari/18'),
    (gen_random_uuid(), pg_temp.u('con'),   true,  '2026-11-20 18:00+07', '2026-12-20 18:00+07', '2026-11-20 18:30+07', NULL, NULL, 'Mozilla/5.0 (Android 15) Chrome/130');

    -- Đặt lại mật khẩu: SUPERSEDED → USED (vo); PENDING gửi mail lỗi (khach)
    INSERT INTO password_reset_tokens (id, user_id, token_hash, created_at, expires_at, status, used_at, mail_status, mail_error, requested_ip) VALUES
    (gen_random_uuid(), pg_temp.u('vo'),    encode(sha256(convert_to('seed-reset-1', 'UTF8')), 'hex'), '2026-10-02 08:00+07', '2026-10-02 08:30+07', 'SUPERSEDED', NULL, 'SENT', NULL, '192.168.1.20'),
    (gen_random_uuid(), pg_temp.u('vo'),    encode(sha256(convert_to('seed-reset-2', 'UTF8')), 'hex'), '2026-10-02 08:05+07', '2026-10-02 08:35+07', 'USED', '2026-10-02 08:10+07', 'SENT', NULL, '192.168.1.20'),
    (gen_random_uuid(), pg_temp.u('khach'), encode(sha256(convert_to('seed-reset-3', 'UTF8')), 'hex'), '2026-11-23 10:30+07', '2026-11-23 11:00+07', 'PENDING', NULL, 'FAILED', 'SMTP timeout', '192.168.1.45');
END $$;

/* ---------------------------------------------------------------- 3. Tài khoản, sổ tiết kiệm, quỹ, khoản nợ */
DO $$
DECLARE f uuid := pg_temp.fam(); c uuid := pg_temp.u('chong');
BEGIN
    CALL sp_create_account(gen_random_uuid(), f, 'Lương Chồng',        'SALARY',  'Tài khoản nhận lương của chồng', 0,          '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Lương Vợ',           'SALARY',  'Tài khoản nhận lương của vợ',    0,          '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Tài khoản chi tiêu chung', 'CASH', 'Thẻ Techcombank dùng chi tiêu chung, nhận lương nộp về', 80000000,   '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Ngân hàng VCB', 'BANK', 'Tài khoản cá nhân, nhận thưởng và tiền tất toán sổ', 5000000, '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Tiền mặt',           'CASH',    NULL,                            3000000,    '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Ví cũ',              'CASH',    'Gom về tiền mặt rồi đóng',      500000,     '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Quỹ gia đình',       'FUND',    'Tài khoản chứa các quỹ',        50000000,   '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Sổ TK 6 tháng VCB',  'SAVINGS', NULL,                            100000000,  '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Sổ TK 3 tháng BIDV', 'SAVINGS', 'Đáo hạn 20/11, tất toán',       20000000,   '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Tạm ứng Chồng',      'ADVANCE', 'Chồng ứng trước cho gia đình',  -2000000,   '2026-09-01', c, 'account-opening:' || gen_random_uuid());
    CALL sp_create_account(gen_random_uuid(), f, 'Tạm ứng Vợ',         'ADVANCE', 'Vợ trả hộ cho gia đình',        0,          '2026-09-01', c, 'account-opening:' || gen_random_uuid());

    INSERT INTO savings_details (account_id, family_id, deposit_no, bank, deposit_date, term_months, annual_rate, version, updated_at) VALUES
    (pg_temp.acc('Sổ TK 6 tháng VCB'),  f, 'VCB-0601-7788',  'Vietcombank', '2026-06-01', 6, 4.700, 1, '2026-09-01 08:00+07'),
    (pg_temp.acc('Sổ TK 3 tháng BIDV'), f, 'BIDV-0820-1122', 'BIDV',        '2026-08-20', 3, 3.900, 1, '2026-09-01 08:00+07');

    INSERT INTO funds (id, family_id, name, type, locked, account_id, liability_id, target_amount, note, closed_at, version) VALUES
    (gen_random_uuid(), f, 'Quỹ khẩn cấp',     'GENERAL', false, pg_temp.acc('Quỹ gia đình'), NULL, 60000000, 'Dự phòng 6 tháng chi tiêu', NULL, 1),
    (gen_random_uuid(), f, 'Quỹ du lịch Tết',  'YEARLY',  false, pg_temp.acc('Quỹ gia đình'), NULL, 20000000, 'Về quê ăn Tết 2027',      NULL, 1),
    (gen_random_uuid(), f, 'Quỹ trả nợ bố mẹ', 'DEBT',    false, pg_temp.acc('Quỹ gia đình'), NULL, NULL,     'Trích trả nợ bố mẹ hằng tháng', NULL, 1),
    (gen_random_uuid(), f, 'Quỹ biếu bố mẹ',   'PARENTS', false, pg_temp.acc('Quỹ gia đình'), NULL, NULL,     NULL,                      NULL, 1),
    (gen_random_uuid(), f, 'Quỹ mua laptop',   'GENERAL', false, pg_temp.acc('Quỹ gia đình'), NULL, 25000000, 'Bỏ kế hoạch',             '2026-10-05 21:00+07', 1);

    -- Khoản nợ
    CALL sp_create_liability(gen_random_uuid(), f, 'Vay mua nhà VCB', 'BANK', 1318750000, '2024-03-15',
                             'Hợp đồng HD-VCB-2024-0315', c);
    CALL sp_create_loan_terms(f, pg_temp.liab('Vay mua nhà VCB'), 'HD-VCB-2024-0315', 'Vietcombank', 1500000000,
                              '2024-03-15', '2044-03-15', 15, 8.5, 6250000, 1318750000, '2026-08-15', c);
    CALL sp_create_liability(gen_random_uuid(), f, 'Nợ bố mẹ (mua xe)', 'PARENTS', 60000000, '2025-06-01',
                             'Bố mẹ cho vay mua xe, trả dần 5tr/tháng', c);
    CALL sp_create_liability(gen_random_uuid(), f, 'Vay bạn Nam', 'PERSON', 10000000, '2026-09-05',
                             'Mượn tạm, hẹn trả trong 2 tháng', c);

    -- Định kỳ
    INSERT INTO recurring_items (id, family_id, name, type, owner_type, account_from, account_to, pattern_type,
                                 cycle_length, start_month, active, liability_id, fixed_amount, fund_id,
                                 suggestion_day, first_suggestion_month, note, archived_at, version, created_at, updated_at) VALUES
    (gen_random_uuid(), f, 'Lương Chồng', 'INCOME', 'HUSBAND', NULL, pg_temp.acc('Lương Chồng'), 'FIXED', NULL, '2026-09', true,
     NULL, 50000000, NULL, 5, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Lương Vợ', 'INCOME', 'WIFE', NULL, pg_temp.acc('Lương Vợ'), 'FIXED', NULL, '2026-09', true,
     NULL, 30000000, NULL, 10, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Internet + truyền hình', 'EXPENSE', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'FIXED', NULL, '2026-09', true,
     NULL, 330000, NULL, 12, '2026-09', 'Cước FPT hằng tháng', NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Học phí con', 'EXPENSE', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'CYCLIC', 3, '2026-09', true,
     NULL, NULL, NULL, 8, '2026-09', 'Đầu quý đóng học phí, 2 tháng sau đóng bán trú', NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Trích quỹ du lịch Tết', 'TRANSFER', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), pg_temp.acc('Quỹ gia đình'), 'FIXED', NULL, '2026-09', true,
     NULL, 3000000, pg_temp.fund('Quỹ du lịch Tết'), 6, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Nộp quỹ khẩn cấp', 'TRANSFER', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), pg_temp.acc('Quỹ gia đình'), 'FIXED', NULL, '2026-09', true,
     NULL, 5000000, pg_temp.fund('Quỹ khẩn cấp'), 6, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Nộp quỹ trả nợ bố mẹ', 'TRANSFER', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), pg_temp.acc('Quỹ gia đình'), 'FIXED', NULL, '2026-09', true,
     NULL, 5000000, pg_temp.fund('Quỹ trả nợ bố mẹ'), 6, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Nộp quỹ biếu bố mẹ', 'TRANSFER', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), pg_temp.acc('Quỹ gia đình'), 'FIXED', NULL, '2026-09', true,
     NULL, 2000000, pg_temp.fund('Quỹ biếu bố mẹ'), 6, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Trả nợ bố mẹ', 'EXPENSE', 'FAMILY', pg_temp.acc('Quỹ gia đình'), NULL, 'FIXED', NULL, '2026-09', true,
     pg_temp.liab('Nợ bố mẹ (mua xe)'), 5000000, pg_temp.fund('Quỹ trả nợ bố mẹ'), 25, '2026-09', NULL, NULL, 1, '2026-09-01 08:00+07', '2026-09-01 08:00+07'),
    (gen_random_uuid(), f, 'Gửi tiết kiệm hằng tháng', 'TRANSFER', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'FIXED', NULL, '2026-10', true,
     NULL, 5000000, NULL, 15, '2026-10', NULL, NULL, 1, '2026-10-01 08:00+07', '2026-10-01 08:00+07'),
    (gen_random_uuid(), f, 'Phòng gym', 'EXPENSE', 'HUSBAND', pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'FIXED', NULL, '2026-09', false,
     NULL, 500000, NULL, 1, '2026-09', 'Đã hủy thẻ tập', '2026-10-20 21:00+07', 2, '2026-09-01 08:00+07', '2026-10-20 21:00+07'),
    (gen_random_uuid(), f, 'Bảo hiểm xe máy', 'EXPENSE', 'FAMILY', pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'FIXED', NULL, '2026-09', false,
     NULL, 66000, NULL, 20, '2026-09', 'Tạm dừng', NULL, 2, '2026-09-01 08:00+07', '2026-09-15 08:00+07');

    INSERT INTO recurring_amount_patterns (id, recurring_item_id, cycle_index, amount) VALUES
    (gen_random_uuid(), pg_temp.ri('Học phí con'), 1, 4500000),
    (gen_random_uuid(), pg_temp.ri('Học phí con'), 2, 1200000),
    (gen_random_uuid(), pg_temp.ri('Học phí con'), 3, 1200000);
END $$;

/* ---------------------------------------------------------------- 4. Dashboard: SAVE → SAVE → RESET_DEFAULT → RESTORE */
DO $$
DECLARE
    f   uuid := pg_temp.fam();
    ov  jsonb := '[
      {"id":"w_ov_inc","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"income","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ov_exp","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"expense","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ov_rem","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"remaining","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ov_nw","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"net_worth","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ov_cf","chart":{"kind":"catalog","key":"cashflow_monthly"},"w":12,"h":"L","collapsed":false,"settings":{}},
      {"id":"w_ov_rm","chart":{"kind":"catalog","key":"remaining_monthly"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ov_mix","chart":{"kind":"catalog","key":"expense_mix"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ov_bal","chart":{"kind":"catalog","key":"balance_by_account"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ov_sav","chart":{"kind":"catalog","key":"savings_books"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ov_fund","chart":{"kind":"catalog","key":"fund_balances"},"w":12,"h":"M","collapsed":false,"settings":{}}]';
    loans jsonb := '[
      {"id":"w_ln_debt","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"debt_remaining","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ln_nw","chart":{"kind":"catalog","key":"kpi"},"w":3,"h":"S","collapsed":false,"settings":{"kpi":{"metric":"net_worth","period":"this-month","compareTo":"previous","sparkline":true}}},
      {"id":"w_ln_by","chart":{"kind":"catalog","key":"debt_by_liability"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ln_up","chart":{"kind":"catalog","key":"repayment_upcoming"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ln_tr","chart":{"kind":"catalog","key":"debt_trend"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ln_int","chart":{"kind":"catalog","key":"interest_paid"},"w":6,"h":"M","collapsed":false,"settings":{}},
      {"id":"w_ln_nwt","chart":{"kind":"catalog","key":"net_worth_trend"},"w":12,"h":"M","collapsed":false,"settings":{}}]';
    v1 jsonb;
    v2 jsonb;
BEGIN
    v1 := jsonb_build_object('schemaVersion', 1, 'palette', 'default', 'defaultPageId', 'p_overview',
            'customCharts', '[]'::jsonb,
            'pages', jsonb_build_array(jsonb_build_object('id', 'p_overview', 'name', 'Tổng quan', 'widgets', ov)));
    v2 := jsonb_set(v1, '{pages}', (v1 -> 'pages') ||
            jsonb_build_array(jsonb_build_object('id', 'p_loans', 'name', 'Khoản vay', 'widgets', loans)));

    INSERT INTO dashboard_config_revisions (family_id, version, content, summary, action, restored_from_version, created_by, created_at) VALUES
    (f, 1, v1, 'Lưu bố cục Tổng quan',        'SAVE',          NULL, pg_temp.u('chong'), '2026-09-02 21:00+07'),
    (f, 2, v2, 'Thêm trang Khoản vay',        'SAVE',          NULL, pg_temp.u('vo'),    '2026-10-10 21:00+07'),
    (f, 3, v1, 'Khôi phục bố cục mặc định',   'RESET_DEFAULT', NULL, pg_temp.u('con'),   '2026-11-05 20:00+07'),
    (f, 4, v2, 'Khôi phục phiên bản 2',       'RESTORE',       2,    pg_temp.u('chong'), '2026-11-05 21:00+07');
    INSERT INTO dashboard_configs (family_id, content, version, updated_by, updated_at)
    VALUES (f, v2, 4, pg_temp.u('chong'), '2026-11-05 21:00+07');
END $$;

/* ================================================================ 5. THÁNG 09/2026 (sẽ chốt) */
DO $$
DECLARE v uuid;
BEGIN
    PERFORM pg_temp.tx('2026-09-02', 'TRANSFER', 500000, 'Ví cũ', 'Tiền mặt', 'Gom tiền ví cũ', 'chong');
    UPDATE accounts SET closed_at = '2026-09-02 20:00+07' WHERE id = pg_temp.acc('Ví cũ');

    PERFORM pg_temp.fund_move('2026-09-02',
        '[{"from":null,"to":"Quỹ khẩn cấp","amount":25000000},{"from":null,"to":"Quỹ du lịch Tết","amount":10000000},
          {"from":null,"to":"Quỹ trả nợ bố mẹ","amount":8000000},{"from":null,"to":"Quỹ biếu bố mẹ","amount":5000000}]',
        'Phân bổ ban đầu', 'chong');

    PERFORM pg_temp.rec_accept('Phòng gym', '2026-09', 'chong');
    PERFORM pg_temp.tx('2026-09-03', 'EXPENSE', 1250000, 'Tiền mặt', NULL, 'Đi chợ tuần 1', 'vo', owner => 'WIFE');
    PERFORM pg_temp.rec_accept('Lương Chồng', '2026-09', 'chong');
    PERFORM pg_temp.tx('2026-09-05', 'TRANSFER', 50000000, 'Lương Chồng', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'chong');
    PERFORM pg_temp.tx('2026-09-05', 'INCOME', 10000000, NULL, 'Tài khoản chi tiêu chung', 'Nhận tiền vay bạn Nam', 'chong', owner => 'HUSBAND');
    PERFORM pg_temp.rec_accept('Trích quỹ du lịch Tết', '2026-09', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ khẩn cấp', '2026-09', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ trả nợ bố mẹ', '2026-09', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ biếu bố mẹ', '2026-09', 'chong');
    PERFORM pg_temp.tx('2026-09-07', 'EXPENSE', 300000, 'Tài khoản chi tiêu chung', NULL, 'Đổ xăng', 'chong', owner => 'HUSBAND');
    PERFORM pg_temp.rec_accept('Học phí con', '2026-09', 'vo');
    PERFORM pg_temp.rec_accept('Lương Vợ', '2026-09', 'vo');
    PERFORM pg_temp.tx('2026-09-10', 'TRANSFER', 26000000, 'Lương Vợ', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'vo');
    PERFORM pg_temp.tx('2026-09-10', 'TRANSFER', 4000000, 'Lương Vợ', 'Tiền mặt', 'Nộp lương về quỹ (tiền mặt đi chợ)', 'vo');
    PERFORM pg_temp.tx('2026-09-10', 'EXPENSE', 1100000, 'Tiền mặt', NULL, 'Đi chợ tuần 2', 'vo', owner => 'WIFE');
    PERFORM pg_temp.rec_accept('Internet + truyền hình', '2026-09', 'chong');
    PERFORM pg_temp.tx('2026-09-14', 'EXPENSE', 1200000, 'Tạm ứng Vợ', NULL, 'Vợ trả hộ: khám bệnh cho con', 'vo', ref => 'adv_vo_1');
    PERFORM pg_temp.loan_pay('2026-09-15', 30, 6250000, 9520291, 'Tài khoản chi tiêu chung', 'chong');
    PERFORM pg_temp.tx('2026-09-17', 'EXPENSE', 1350000, 'Tiền mặt', NULL, 'Đi chợ tuần 3', 'vo', owner => 'WIFE');
    PERFORM pg_temp.tx('2026-09-18', 'EXPENSE', 200000, 'Tài khoản chi tiêu chung', NULL, 'Tiền gửi xe tháng 9', 'chong', ref => 'gui_xe_t9');
    PERFORM pg_temp.tx('2026-09-20', 'EXPENSE', 650000, 'Tài khoản chi tiêu chung', NULL, 'Ăn tối cuối tuần', 'vo');
    PERFORM pg_temp.tx('2026-09-22', 'EXPENSE', 850000, 'Tạm ứng Vợ', NULL, 'Vợ trả hộ: đồ dùng học tập', 'vo', ref => 'adv_vo_2');
    PERFORM pg_temp.tx('2026-09-24', 'EXPENSE', 1200000, 'Tiền mặt', NULL, 'Đi chợ tuần 4', 'vo', owner => 'WIFE');
    PERFORM pg_temp.rec_accept('Trả nợ bố mẹ', '2026-09', 'chong');
    PERFORM pg_temp.tx('2026-09-26', 'EXPENSE', 980000, 'Tài khoản chi tiêu chung', NULL, 'Tiền điện tháng 9', 'vo');
    PERFORM pg_temp.tx('2026-09-26', 'EXPENSE', 160000, 'Tài khoản chi tiêu chung', NULL, 'Tiền nước tháng 9', 'vo');
    v := pg_temp.tx('2026-09-28', 'EXPENSE', 1500000, 'Tài khoản chi tiêu chung', NULL, 'Mua quần áo', 'vo', owner => 'WIFE');
    CALL sp_delete_transaction(v, pg_temp.u('vo'), NULL, 'Trả lại hàng, shop đã hoàn tiền', pg_temp.fam());
    PERFORM pg_temp.tx('2026-09-30', 'EXPENSE', 500000, 'Tài khoản chi tiêu chung', NULL, 'Quà sinh nhật bạn', 'chong', owner => 'HUSBAND');

    CALL sp_close_month(pg_temp.fam(), '2026-09', pg_temp.u('chong'));
END $$;

/* ================================================================ 6. THÁNG 10/2026 (chốt → mở lại → chốt lại) */
DO $$
BEGIN
    CALL sp_create_account(gen_random_uuid(), pg_temp.fam(), 'Sổ TK 12 tháng TCB', 'SAVINGS', 'Gửi góp hằng tháng',
                           0, '2026-10-01', pg_temp.u('chong'), 'account-opening:' || gen_random_uuid());
    INSERT INTO savings_details (account_id, family_id, deposit_no, bank, deposit_date, term_months, annual_rate, version, updated_at)
    VALUES (pg_temp.acc('Sổ TK 12 tháng TCB'), pg_temp.fam(), 'TCB-1015-5566', 'Techcombank', '2026-10-15', 12, 5.200, 1, '2026-10-01 08:00+07');
    UPDATE recurring_items SET account_to = pg_temp.acc('Sổ TK 12 tháng TCB') WHERE id = pg_temp.ri('Gửi tiết kiệm hằng tháng');

    PERFORM pg_temp.rec_accept('Phòng gym', '2026-10', 'chong');
    PERFORM pg_temp.tx('2026-10-01', 'EXPENSE', 2000000, 'Quỹ gia đình', NULL, 'Biếu bố mẹ đi khám sức khỏe', 'vo', fund => 'Quỹ biếu bố mẹ');
    PERFORM pg_temp.tx('2026-10-03', 'EXPENSE', 3500000, 'Tạm ứng Chồng', NULL, 'Chồng trả hộ: sửa xe máy', 'chong', ref => 'adv_chong_1');
    PERFORM pg_temp.tx('2026-10-04', 'EXPENSE', 1300000, 'Tiền mặt', NULL, 'Đi chợ tuần 1', 'vo', owner => 'WIFE');
    PERFORM pg_temp.rec_accept('Lương Chồng', '2026-10', 'chong');
    PERFORM pg_temp.tx('2026-10-05', 'TRANSFER', 50000000, 'Lương Chồng', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'chong');
    PERFORM pg_temp.rec_accept('Trích quỹ du lịch Tết', '2026-10', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ khẩn cấp', '2026-10', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ trả nợ bố mẹ', '2026-10', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ biếu bố mẹ', '2026-10', 'vo');
    PERFORM pg_temp.tx('2026-10-07', 'EXPENSE', 320000, 'Tài khoản chi tiêu chung', NULL, 'Đổ xăng', 'chong', owner => 'HUSBAND');
    PERFORM pg_temp.rec_accept('Học phí con', '2026-10', 'vo');
    PERFORM pg_temp.tx('2026-10-09', 'TRANSFER', 10000000, 'Tài khoản chi tiêu chung', 'Quỹ gia đình', 'Nạp thêm vào quỹ', 'chong');
    PERFORM pg_temp.fund_move('2026-10-09',
        '[{"from":null,"to":"Quỹ trả nợ bố mẹ","amount":7000000},{"from":null,"to":"Quỹ khẩn cấp","amount":3000000}]',
        'Phân bổ tiền nạp quỹ tháng 10', 'chong');
    PERFORM pg_temp.rec_accept('Lương Vợ', '2026-10', 'vo');
    PERFORM pg_temp.tx('2026-10-10', 'TRANSFER', 26000000, 'Lương Vợ', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'vo');
    PERFORM pg_temp.tx('2026-10-10', 'TRANSFER', 4000000, 'Lương Vợ', 'Tiền mặt', 'Nộp lương về quỹ (tiền mặt đi chợ)', 'vo');
    PERFORM pg_temp.tx('2026-10-11', 'EXPENSE', 1150000, 'Tiền mặt', NULL, 'Đi chợ tuần 2', 'vo', owner => 'WIFE');
    PERFORM pg_temp.rec_skip('Internet + truyền hình', '2026-10', 'chong', '2026-10-12 20:00+07');
    PERFORM pg_temp.adv_repay('2026-10-12', 'Tài khoản chi tiêu chung', 'Tạm ứng Vợ',
        jsonb_build_array(jsonb_build_object('itemType', 'TRANSACTION', 'itemId', pg_temp.ref('adv_vo_1'), 'amount', 1200000)), 'chong');
    PERFORM pg_temp.rec_accept('Gửi tiết kiệm hằng tháng', '2026-10', 'chong');
    CALL sp_record_loan_term_change(pg_temp.fam(), pg_temp.liab('Vay mua nhà VCB'), 'RATE', 9.2, '2026-10-15', 'USER',
                                    'Ngân hàng điều chỉnh lãi suất thả nổi', pg_temp.u('chong'));
    PERFORM pg_temp.loan_pay('2026-10-18', 31, 6250000, 9169521, 'Tài khoản chi tiêu chung', 'chong');   -- trả trễ 3 ngày
    PERFORM pg_temp.tx('2026-10-18', 'EXPENSE', 1250000, 'Tiền mặt', NULL, 'Đi chợ tuần 3', 'vo', owner => 'WIFE');
    PERFORM pg_temp.tx('2026-10-20', 'EXPENSE', 6000000, 'Tài khoản chi tiêu chung', NULL, 'Trả bạn Nam đợt 1', 'chong', liab => 'Vay bạn Nam');
    PERFORM pg_temp.tx('2026-10-20', 'INCOME', 5000000, NULL, 'Ngân hàng VCB', 'Thưởng dự án quý 3', 'chong', owner => 'HUSBAND');
    PERFORM pg_temp.tx('2026-10-25', 'EXPENSE', 600000, 'Tiền mặt', NULL, 'Đi chợ tuần 4', 'vo', owner => 'WIFE');
    PERFORM pg_temp.tx('2026-10-25', 'EXPENSE', 600000, 'Tiền mặt', NULL, 'Đi chợ tuần 4', 'vo', owner => 'WIFE', ref => 'cho_trung');
    PERFORM pg_temp.rec_accept('Trả nợ bố mẹ', '2026-10', 'chong');
    PERFORM pg_temp.tx('2026-10-26', 'EXPENSE', 170000, 'Tài khoản chi tiêu chung', NULL, 'Tiền nước tháng 10', 'vo');
    PERFORM pg_temp.tx('2026-10-28', 'EXPENSE', 1800000, 'Tài khoản chi tiêu chung', NULL, 'Sinh nhật con', 'vo');

    CALL sp_close_month(pg_temp.fam(), '2026-10', pg_temp.u('chong'));
    CALL sp_reopen_month(pg_temp.fam(), '2026-10', pg_temp.u('vo'), 'Bổ sung hóa đơn điện tháng 10 bị sót');
    PERFORM pg_temp.tx('2026-10-31', 'EXPENSE', 1150000, 'Tài khoản chi tiêu chung', NULL, 'Tiền điện tháng 10', 'vo');
    CALL sp_close_month(pg_temp.fam(), '2026-10', pg_temp.u('vo'));
END $$;

/* ================================================================ 7. THÁNG 11/2026 (đang mở) */
DO $$
DECLARE
    v       uuid;
    v_batch uuid;
    v_open  uuid;
BEGIN
    PERFORM pg_temp.tx('2026-11-02', 'EXPENSE', 1300000, 'Tiền mặt', NULL, 'Đi chợ tuần 1', 'vo', owner => 'WIFE');
    PERFORM pg_temp.fund_move('2026-11-03', '[{"from":"Quỹ du lịch Tết","to":"Quỹ biếu bố mẹ","amount":1000000}]',
                              'Chuyển quỹ: biếu bố mẹ dịp giỗ', 'vo');
    PERFORM pg_temp.tx('2026-11-03', 'EXPENSE', 2000000, 'Tài khoản chi tiêu chung', NULL, 'Trả nợ bố mẹ (chuyển khoản trực tiếp)',
                       'chong', liab => 'Nợ bố mẹ (mua xe)');
    v_batch := pg_temp.fund_move('2026-11-04', '[{"from":null,"to":"Quỹ khẩn cấp","amount":500000}]', 'Phân bổ nhầm', 'chong');
    CALL sp_reverse_fund_batch(pg_temp.fam(), v_batch, gen_random_uuid(), pg_temp.u('chong'), 'fund-undo:' || gen_random_uuid());

    PERFORM pg_temp.rec_accept('Lương Chồng', '2026-11', 'chong');
    PERFORM pg_temp.tx('2026-11-05', 'TRANSFER', 50000000, 'Lương Chồng', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'chong');
    PERFORM pg_temp.tx('2026-11-05', 'EXPENSE', 4000000, 'Tài khoản chi tiêu chung', NULL, 'Trả bạn Nam đợt cuối', 'chong', liab => 'Vay bạn Nam');
    PERFORM pg_temp.rec_accept('Trích quỹ du lịch Tết', '2026-11', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ khẩn cấp', '2026-11', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ trả nợ bố mẹ', '2026-11', 'chong');
    PERFORM pg_temp.rec_accept('Nộp quỹ biếu bố mẹ', '2026-11', 'vo');

    SELECT id INTO STRICT v_open FROM ledger_entries WHERE kind = 'OPENING' AND account_from = pg_temp.acc('Tạm ứng Chồng');
    PERFORM pg_temp.adv_repay('2026-11-06', 'Tài khoản chi tiêu chung', 'Tạm ứng Chồng',
        jsonb_build_array(jsonb_build_object('itemType', 'OPENING', 'itemId', v_open, 'amount', 2000000),
                          jsonb_build_object('itemType', 'TRANSACTION', 'itemId', pg_temp.ref('adv_chong_1'), 'amount', 1000000)),
        'vo');
    PERFORM pg_temp.tx('2026-11-07', 'EXPENSE', 310000, 'Tài khoản chi tiêu chung', NULL, 'Đổ xăng', 'chong', owner => 'HUSBAND');

    -- Sửa giao dịch (version 2) và xóa giao dịch trong tháng đang mở
    v := pg_temp.tx('2026-11-08', 'EXPENSE', 850000, 'Tài khoản chi tiêu chung', NULL, 'Ăn tối nhà hàng', 'chong');
    CALL sp_save_transaction(v, 'EXPENSE', 950000, pg_temp.acc('Tài khoản chi tiêu chung'), NULL, 'Ăn tối nhà hàng (gồm tiền tip)',
                             '2026-11-08', '2026-11', 'MANUAL', pg_temp.fam(), 'FAMILY', NULL, NULL, NULL,
                             pg_temp.u('vo'), 'seed-edit:' || v, 1, NULL, NULL);
    v := pg_temp.tx('2026-11-09', 'EXPENSE', 300000, 'Tài khoản chi tiêu chung', NULL, 'Vé xem phim', 'con');
    CALL sp_delete_transaction(v, pg_temp.u('con'), 1, 'Nhập nhầm, vé do bạn mời', pg_temp.fam());

    PERFORM pg_temp.rec_accept('Lương Vợ', '2026-11', 'vo', 31000000);   -- có thêm phụ cấp: nhận khác số mặc định
    PERFORM pg_temp.tx('2026-11-10', 'TRANSFER', 26000000, 'Lương Vợ', 'Tài khoản chi tiêu chung', 'Nộp lương về quỹ chung', 'vo');
    PERFORM pg_temp.tx('2026-11-10', 'TRANSFER', 4000000, 'Lương Vợ', 'Tiền mặt', 'Nộp lương về quỹ (tiền mặt đi chợ)', 'vo');
    PERFORM pg_temp.tx('2026-11-12', 'TRANSFER', 1000000, 'Quỹ gia đình', 'Tài khoản chi tiêu chung', 'Rút phần quỹ chưa phân bổ', 'chong');
    PERFORM pg_temp.tx('2026-11-13', 'EXPENSE', 1200000, 'Tiền mặt', NULL, 'Đi chợ tuần 2', 'vo', owner => 'WIFE');

    -- Điều chỉnh giao dịch của tháng đã chốt: có thay thế (09) và chỉ hủy (10)
    CALL sp_save_transaction(gen_random_uuid(), 'EXPENSE', 250000, pg_temp.acc('Tài khoản chi tiêu chung'), NULL,
                             'Tiền gửi xe tháng 9', '2026-11-14', '2026-11', 'ADJUSTMENT', pg_temp.fam(), 'FAMILY',
                             NULL, NULL, NULL, pg_temp.u('chong'), 'seed-adj:' || gen_random_uuid(), NULL,
                             pg_temp.ref('gui_xe_t9'), 'Nhập sai số tiền, hóa đơn là 250.000');
    CALL sp_save_transaction(gen_random_uuid(), NULL, NULL, NULL, NULL, NULL, '2026-11-14', '2026-11', 'ADJUSTMENT',
                             pg_temp.fam(), NULL, NULL, NULL, NULL, pg_temp.u('vo'), 'seed-adj:' || gen_random_uuid(), NULL,
                             pg_temp.ref('cho_trung'), 'Nhập trùng giao dịch đi chợ tuần 4');

    PERFORM pg_temp.loan_pay('2026-11-15', 32, 6250000, 10206644, 'Tài khoản chi tiêu chung', 'chong');
    PERFORM pg_temp.rec_accept('Gửi tiết kiệm hằng tháng', '2026-11', 'chong');
    PERFORM pg_temp.tx('2026-11-18', 'EXPENSE', 450000, 'Tạm ứng Vợ', NULL, 'Vợ trả hộ: tiền điện nước nhà ông bà', 'vo');

    -- Tất toán sổ 3 tháng BIDV: lãi vào sổ, chuyển toàn bộ về TK chung, đóng sổ
    PERFORM pg_temp.tx('2026-11-20', 'INCOME', 195000, NULL, 'Sổ TK 3 tháng BIDV', 'Lãi tất toán sổ Sổ TK 3 tháng BIDV', 'chong');
    PERFORM pg_temp.tx('2026-11-20', 'TRANSFER', 20195000, 'Sổ TK 3 tháng BIDV', 'Ngân hàng VCB', 'Tất toán sổ Sổ TK 3 tháng BIDV', 'chong');
    UPDATE accounts SET closed_at = '2026-11-20 10:00+07' WHERE id = pg_temp.acc('Sổ TK 3 tháng BIDV');

    -- Trả trước 50tr khoản vay, giảm số trả mỗi kỳ (208 kỳ còn lại: ceil(1.250.000.000 / 208 / 1000) * 1000)
    v := pg_temp.tx('2026-11-20', 'EXPENSE', 50000000, 'Tài khoản chi tiêu chung', NULL, 'Trả trước gốc vay HD-VCB-2024-0315',
                    'chong', liab => 'Vay mua nhà VCB');
    CALL sp_record_loan_payment(v, pg_temp.liab('Vay mua nhà VCB'), pg_temp.fam(), gen_random_uuid(), 'PREPAYMENT', NULL, 'REDUCE_INSTALLMENT');
    CALL sp_record_loan_term_change(pg_temp.fam(), pg_temp.liab('Vay mua nhà VCB'), 'INSTALLMENT_PRINCIPAL', 6010000,
                                    '2026-11-20', 'PREPAYMENT', 'Trả trước 50.000.000: giảm số trả mỗi kỳ', pg_temp.u('chong'));

    PERFORM pg_temp.tx('2026-11-21', 'EXPENSE', 1150000, 'Tiền mặt', NULL, 'Đi chợ tuần 3', 'vo', owner => 'WIFE');
    PERFORM pg_temp.tx('2026-11-22', 'EXPENSE', 230000, 'Tài khoản chi tiêu chung', NULL, 'Mua thuốc cảm', 'vo', owner => 'WIFE');
    PERFORM pg_temp.tx('2026-11-23', 'EXPENSE', 180000, 'Tài khoản chi tiêu chung', NULL, 'Cà phê cuối tuần', 'chong', owner => 'HUSBAND');
    -- Chưa nhận: "Internet + truyền hình", "Học phí con" (đang chờ); "Trả nợ bố mẹ" (ngày 25, chưa tới)

    -- Điều chỉnh tay dư nợ (có lý do): bố mẹ cho mượn thêm tiền sửa xe
    CALL sp_record_liability_movement(pg_temp.fam(), pg_temp.liab('Nợ bố mẹ (mua xe)'), 'MANUAL_ADJUST', 1000000, '2026-11',
                                      NULL, NULL, 'MANUAL', 'Bố mẹ cho mượn thêm tiền sửa xe', pg_temp.u('chong'));
END $$;

/* Khóa quỹ khẩn cấp (chặn chi từ quỹ này) */
UPDATE funds SET locked = true, version = version + 1 WHERE id = pg_temp.fund('Quỹ khẩn cấp');

COMMIT;
