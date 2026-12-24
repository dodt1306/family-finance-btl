import { useEffect, useRef, useState } from "react";
import { Users } from "lucide-react";
import { invitationApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import useAvailabilityCheck from "@/hooks/useAvailabilityCheck";
import { describeApiError } from "@/utils/apiErrors";
import { evaluate } from "@/utils/passwordStrength";
import { uuid } from "@/utils/uuid";
import PasswordInput from "./PasswordInput";
import PasswordStrengthMeter from "./PasswordStrengthMeter";

const USERNAME_RE = /^[A-Za-z0-9._]{3,30}$/;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const EMPTY = { displayName: "", username: "", email: "", password: "", confirm: "" };

/** Kiểm tra một trường, trả về câu lỗi hoặc null. */
function validate(field, f) {
  switch (field) {
    case "displayName":
      if (!f.displayName.trim()) return "Vui lòng nhập tên hiển thị.";
      if (f.displayName.trim().length > 60) return "Tên hiển thị tối đa 60 ký tự.";
      return null;
    case "username":
      if (!f.username.trim()) return "Vui lòng nhập tên đăng nhập.";
      if (!USERNAME_RE.test(f.username.trim())) return "Tên đăng nhập 3–30 ký tự: chữ cái không dấu, số, dấu chấm, gạch dưới.";
      return null;
    case "email":
      if (!f.email.trim()) return "Vui lòng nhập email.";
      if (!EMAIL_RE.test(f.email.trim()) || f.email.trim().length > 254) return "Email không hợp lệ.";
      return null;
    case "password":
      if (!f.password) return "Vui lòng nhập mật khẩu.";
      if (!evaluate(f.password, f.username).ok) return "Mật khẩu chưa đủ mạnh.";
      return null;
    case "confirm":
      if (!f.confirm) return "Vui lòng nhập lại mật khẩu.";
      if (f.confirm !== f.password) return "Mật khẩu xác nhận không khớp.";
      return null;
    default:
      return null;
  }
}

const FIELDS = ["displayName", "username", "email", "password", "confirm"];

/** Dòng lỗi hoặc gợi ý dưới ô nhập. */
function Msg({ id, error, hint }) {
  if (!error && !hint) return null;
  return (
    <span id={id} role={error ? "alert" : undefined} className={`mt-1 block text-xs ${error ? "text-rose-600" : "text-slate-500"}`}>
      {error || hint}
    </span>
  );
}

/**
 * 010 contracts/ui-flows.md §2, §8 (US1): form tạo tài khoản. Lỗi dưới từng ô; kiểm tra trùng khi rời ô;
 * requestId ổn định qua các lần gửi lại (FR-005). Có lời mời đang mở thì đăng ký kèm mã (US3).
 */
export default function RegisterForm({ go }) {
  const { register, pendingInvite, setPendingInvite } = useAuth();
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [touched, setTouched] = useState({});
  const [formError, setFormError] = useState(null);
  const [inviteError, setInviteError] = useState(false);
  const [serverRules, setServerRules] = useState(null);
  const [busy, setBusy] = useState(false);
  const [rememberMe, setRememberMe] = useState(false);
  const [requestId] = useState(uuid);
  const [invite, setInvite] = useState(null);
  const usernameCheck = useAvailabilityCheck("username");
  const emailCheck = useAvailabilityCheck("email");
  const firstRef = useRef(null);

  useEffect(() => {
    firstRef.current?.focus();
  }, []);

  useEffect(() => {
    let alive = true;
    if (!pendingInvite) {
      setInvite(null);
      return undefined;
    }
    invitationApi.preview(pendingInvite)
      .then((p) => alive && setInvite(p?.status === "PENDING" ? p : null))
      .catch(() => alive && setInvite(null));
    return () => {
      alive = false;
    };
  }, [pendingInvite]);

  const set = (k) => (v) => {
    const value = typeof v === "string" ? v : v.target.value;
    setForm((f) => {
      const next = { ...f, [k]: value };
      if (touched[k]) setErrors((e) => ({ ...e, [k]: validate(k, next) }));
      if (k === "password" && touched.confirm && next.confirm) {
        setErrors((e) => ({ ...e, confirm: validate("confirm", next) }));
      }
      return next;
    });
    if (k === "username") usernameCheck.reset();
    if (k === "email") emailCheck.reset();
    if (k === "password") setServerRules(null);
    setFormError(null);
  };

  const blur = (k) => () => {
    setTouched((t) => ({ ...t, [k]: true }));
    const err = validate(k, form);
    setErrors((e) => ({ ...e, [k]: err }));
    if (!err && k === "username") usernameCheck.check(form.username);
    if (!err && k === "email") emailCheck.check(form.email);
  };

  const fieldError = (k) => {
    if (errors[k]) return errors[k];
    if (k === "username" && usernameCheck.state === "taken") return "Tên đăng nhập đã được sử dụng.";
    if (k === "email" && emailCheck.state === "taken") return "Email đã được sử dụng.";
    return null;
  };

  const submit = async (e, { withoutInvite = false } = {}) => {
    e?.preventDefault();
    const next = {};
    for (const k of FIELDS) next[k] = validate(k, form);
    setErrors(next);
    setTouched(Object.fromEntries(FIELDS.map((k) => [k, true])));
    const first = FIELDS.find((k) => next[k] || fieldError(k));
    if (first) {
      document.getElementById(`reg-${first}`)?.focus();
      return;
    }
    setBusy(true);
    setFormError(null);
    setInviteError(false);
    const useInvite = !withoutInvite && pendingInvite;
    const res = await register({
      displayName: form.displayName.trim(),
      username: form.username.trim(),
      email: form.email.trim(),
      password: form.password,
      invitationCode: useInvite ? pendingInvite : undefined,
      rememberMe,
      requestId,
    });
    setBusy(false);
    if (res.success) {
      if (useInvite || withoutInvite) setPendingInvite(null);
      return;
    }
    const err = { code: res.code, message: res.error, data: res.data };
    if (res.code === "AUTH_003") setErrors((x) => ({ ...x, username: "Tên đăng nhập đã được sử dụng." }));
    else if (res.code === "AUTH_EMAIL_TAKEN") setErrors((x) => ({ ...x, email: "Email đã được sử dụng." }));
    else if (res.code === "PASSWORD_TOO_WEAK") {
      setServerRules(res.data?.rules || []);
      setErrors((x) => ({ ...x, password: "Mật khẩu chưa đủ mạnh." }));
    } else if (res.code === "VALIDATION_ERROR" && res.data?.fieldErrors) {
      setErrors((x) => ({ ...x, ...res.data.fieldErrors }));
    } else if (res.code?.startsWith("INVITATION_")) {
      setInviteError(true);
      setFormError(describeApiError(err));
    } else {
      setFormError(describeApiError(err));
    }
    // Lỗi mạng: giữ mọi ô trừ mật khẩu (Edge Cases).
    if (res.code === "NETWORK_ERROR") setForm((f) => ({ ...f, password: "", confirm: "" }));
  };

  return (
    <div>
      <h1 className="text-xl font-bold text-slate-800">Tạo tài khoản</h1>
      <p className="mt-1 text-sm text-slate-500">Mỗi người một tài khoản, dùng chung sổ tài chính của gia đình.</p>

      {invite && (
        <div className="mt-4 flex items-start gap-2 rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-2 text-sm text-indigo-800">
          <Users className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>Bạn đang tham gia <strong>{invite.familyName}</strong>{invite.inviterName ? ` theo lời mời của ${invite.inviterName}` : ""}.</span>
        </div>
      )}

      <form onSubmit={submit} className="mt-5 space-y-4" noValidate>
        {formError && (
          <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
            <p>{formError}</p>
            {inviteError && (
              <button type="button" className="mt-2 font-medium underline" onClick={(e) => submit(e, { withoutInvite: true })}>
                Tạo tài khoản không kèm lời mời
              </button>
            )}
          </div>
        )}

        <div>
          <label htmlFor="reg-displayName" className="mb-1 block text-sm font-medium text-slate-700">Tên hiển thị</label>
          <input ref={firstRef} id="reg-displayName" name="name" autoComplete="name" className={`input ${fieldError("displayName") ? "!border-rose-400" : ""}`}
            value={form.displayName} onChange={set("displayName")} onBlur={blur("displayName")} maxLength={60} placeholder="Ví dụ: Bố Đô"
            aria-invalid={Boolean(fieldError("displayName")) || undefined} aria-describedby="reg-displayName-msg" disabled={busy} />
          <Msg id="reg-displayName-msg" error={fieldError("displayName")} />
        </div>

        <div>
          <label htmlFor="reg-username" className="mb-1 block text-sm font-medium text-slate-700">Tên đăng nhập</label>
          <input id="reg-username" name="username" autoComplete="username" autoCapitalize="none" spellCheck={false}
            className={`input ${fieldError("username") ? "!border-rose-400" : ""}`}
            value={form.username} onChange={set("username")} onBlur={blur("username")} maxLength={30}
            aria-invalid={Boolean(fieldError("username")) || undefined} aria-describedby="reg-username-msg" disabled={busy} />
          <Msg id="reg-username-msg" error={fieldError("username")}
            hint={usernameCheck.state === "checking" ? "Đang kiểm tra…" : usernameCheck.state === "available" ? "Tên đăng nhập dùng được." : "3–30 ký tự: chữ cái không dấu, số, dấu chấm, gạch dưới."} />
        </div>

        <div>
          <label htmlFor="reg-email" className="mb-1 block text-sm font-medium text-slate-700">Email</label>
          <input id="reg-email" name="email" type="email" autoComplete="email" autoCapitalize="none" spellCheck={false}
            className={`input ${fieldError("email") ? "!border-rose-400" : ""}`}
            value={form.email} onChange={set("email")} onBlur={blur("email")} maxLength={254} placeholder="email@example.com"
            aria-invalid={Boolean(fieldError("email")) || undefined} aria-describedby="reg-email-msg" disabled={busy} />
          <Msg id="reg-email-msg" error={fieldError("email")}
            hint={emailCheck.state === "checking" ? "Đang kiểm tra…" : "Dùng để lấy lại mật khẩu khi quên."} />
        </div>

        <div>
          <label htmlFor="reg-password" className="mb-1 block text-sm font-medium text-slate-700">Mật khẩu</label>
          <PasswordInput id="reg-password" name="new-password" autoComplete="new-password" value={form.password}
            onChange={set("password")} onBlur={blur("password")} invalid={Boolean(fieldError("password"))}
            ariaDescribedBy="reg-password-msg reg-password-meter" disabled={busy} />
          <Msg id="reg-password-msg" error={fieldError("password")} />
          <PasswordStrengthMeter id="reg-password-meter" password={form.password} username={form.username} rulesFromServer={serverRules} />
        </div>

        <div>
          <label htmlFor="reg-confirm" className="mb-1 block text-sm font-medium text-slate-700">Xác nhận mật khẩu</label>
          <PasswordInput id="reg-confirm" name="confirm-password" autoComplete="new-password" value={form.confirm}
            onChange={set("confirm")} onBlur={blur("confirm")} invalid={Boolean(fieldError("confirm"))}
            ariaDescribedBy="reg-confirm-msg" disabled={busy} />
          <Msg id="reg-confirm-msg" error={fieldError("confirm")} />
        </div>

        <label className="flex items-center gap-2 text-sm text-slate-700">
          <input type="checkbox" className="h-4 w-4 rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
            checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} disabled={busy} />
          Ghi nhớ đăng nhập
        </label>

        <button type="submit" disabled={busy} className="btn btn-primary w-full disabled:opacity-60">
          {busy ? "Đang xử lý…" : "Tạo tài khoản"}
        </button>
      </form>

      <p className="mt-6 text-center text-sm text-slate-600">
        Đã có tài khoản?{" "}
        <button type="button" onClick={() => go("login")} className="font-medium text-indigo-600 hover:text-indigo-700">
          Đăng nhập
        </button>
      </p>
    </div>
  );
}
