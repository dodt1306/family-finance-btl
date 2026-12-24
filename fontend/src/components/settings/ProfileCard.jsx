import { useEffect, useRef, useState } from "react";
import { MailWarning, UserRound } from "lucide-react";
import { authApi } from "@/api/api";
import { FormError } from "@/components/manage";
import PasswordInput from "@/components/auth/PasswordInput";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const ROLE_LABEL = { ADMIN: "Quản trị", MEMBER: "Thành viên" };

/**
 * 010 contracts/ui-flows.md §6 (US6, FR-038): hồ sơ — tên hiển thị, email (đổi cần mật khẩu hiện tại);
 * tên đăng nhập chỉ đọc. Nhắc bổ sung email khi chưa có (FR-043).
 */
export default function ProfileCard({ me, onSaved, onDirtyChange }) {
  const { refresh } = useAuth();
  const toast = useToast();
  const [displayName, setDisplayName] = useState(me.displayName || me.username || "");
  const [email, setEmail] = useState(me.email || "");
  const [currentPassword, setCurrentPassword] = useState("");
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const emailRef = useRef(null);

  const emailChanged = email.trim().toLowerCase() !== (me.email || "").trim().toLowerCase();
  const dirty = displayName.trim() !== (me.displayName || me.username || "") || emailChanged;

  // AccountSection gộp guard rời trang của hồ sơ và form mật khẩu (một guard cho cả mục).
  useEffect(() => {
    onDirtyChange?.(dirty);
  }, [dirty, onDirtyChange]);
  useEffect(() => () => onDirtyChange?.(false), [onDirtyChange]);

  const reset = () => {
    setDisplayName(me.displayName || me.username || "");
    setEmail(me.email || "");
    setCurrentPassword("");
    setErrors({});
  };

  const save = async (e) => {
    e.preventDefault();
    const next = {};
    const name = displayName.trim();
    if (!name || name.length > 60) next.displayName = "Tên hiển thị gồm 1–60 ký tự.";
    if (emailChanged) {
      if (!EMAIL_RE.test(email.trim())) next.email = "Email không hợp lệ.";
      if (!currentPassword) next.currentPassword = "Nhập mật khẩu hiện tại để đổi email.";
    }
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      const payload = { displayName: name };
      if (emailChanged) Object.assign(payload, { email: email.trim(), currentPassword });
      const updated = await authApi.updateProfile(payload);
      setCurrentPassword("");
      setErrors({});
      await refresh().catch(() => {});
      onSaved?.(updated);
      toast.success(emailChanged ? "Đã lưu hồ sơ. Email cũ sẽ nhận thư báo về thay đổi này." : "Đã lưu hồ sơ");
    } catch (err) {
      if (err.code === "AUTH_EMAIL_TAKEN") setErrors({ email: "Email đã được sử dụng." });
      else if (err.code === "AUTH_007") setErrors({ currentPassword: "Mật khẩu hiện tại không đúng." });
      else if (err.code === "AUTH_CURRENT_PASSWORD_REQUIRED") setErrors({ currentPassword: "Nhập mật khẩu hiện tại để đổi email." });
      else if (err.code === "VALIDATION_ERROR" && err.data?.fieldErrors) setErrors(err.data.fieldErrors);
      else setErrors({ form: describeApiError(err) });
    } finally {
      setBusy(false);
    }
  };

  const Err = ({ k }) => (errors[k] ? <span role="alert" className="mt-1 block text-xs text-rose-600">{errors[k]}</span> : null);

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="profile-title">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <UserRound className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 id="profile-title" className="font-semibold text-slate-800">Hồ sơ</h3>
      </header>

      {me.needsEmail && (
        <div className="mx-4 mt-4 flex flex-wrap items-center gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          <MailWarning className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span className="flex-1">Thêm email để có thể tự lấy lại mật khẩu khi quên.</span>
          <button type="button" onClick={() => emailRef.current?.focus()} className="font-medium underline">Thêm email</button>
        </div>
      )}

      <form onSubmit={save} className="grid max-w-2xl grid-cols-1 gap-4 p-4 sm:grid-cols-2" noValidate>
        <div>
          <label htmlFor="profile-name" className="mb-1 block text-sm font-medium text-slate-700">Tên hiển thị</label>
          <input id="profile-name" className={`input ${errors.displayName ? "!border-rose-400" : ""}`} value={displayName}
            maxLength={60} autoComplete="name" onChange={(e) => { setDisplayName(e.target.value); setErrors((x) => ({ ...x, displayName: null })); }}
            aria-invalid={Boolean(errors.displayName) || undefined} disabled={busy} />
          <Err k="displayName" />
        </div>
        <div>
          <span className="mb-1 block text-sm font-medium text-slate-700">Tên đăng nhập</span>
          <p className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2.5 text-slate-700">@{me.username}</p>
          <span className="mt-1 block text-xs text-slate-500">Không thể đổi.</span>
        </div>
        <div>
          <label htmlFor="profile-email" className="mb-1 block text-sm font-medium text-slate-700">Email</label>
          <input ref={emailRef} id="profile-email" type="email" autoComplete="email" className={`input ${errors.email ? "!border-rose-400" : ""}`}
            value={email} maxLength={254} onChange={(e) => { setEmail(e.target.value); setErrors((x) => ({ ...x, email: null })); }}
            aria-invalid={Boolean(errors.email) || undefined} disabled={busy} />
          <Err k="email" />
        </div>
        <div>
          <span className="mb-1 block text-sm font-medium text-slate-700">Gia đình</span>
          <p className="truncate rounded-lg border border-slate-200 bg-slate-50 px-3 py-2.5 text-slate-700">
            {me.familyName ? `${me.familyName} · ${ROLE_LABEL[me.role] || me.role}` : "—"}
          </p>
        </div>
        {emailChanged && (
          <div className="sm:col-span-2 sm:max-w-sm">
            <label htmlFor="profile-current-password" className="mb-1 block text-sm font-medium text-slate-700">Mật khẩu hiện tại</label>
            <PasswordInput id="profile-current-password" autoComplete="current-password" value={currentPassword}
              onChange={(v) => { setCurrentPassword(v); setErrors((x) => ({ ...x, currentPassword: null })); }}
              invalid={Boolean(errors.currentPassword)} disabled={busy} />
            <Err k="currentPassword" />
            {!errors.currentPassword && <span className="mt-1 block text-xs text-slate-500">Cần để xác nhận đổi email.</span>}
          </div>
        )}
        <div className="sm:col-span-2">
          <FormError message={errors.form} />
        </div>
        <div className="flex justify-end gap-2 sm:col-span-2">
          {dirty && (
            <button type="button" onClick={reset} disabled={busy} className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hủy</button>
          )}
          <button type="submit" disabled={busy || !dirty} className="btn btn-sm btn-primary disabled:opacity-50">
            {busy ? "Đang lưu…" : "Lưu hồ sơ"}
          </button>
        </div>
      </form>
    </section>
  );
}
