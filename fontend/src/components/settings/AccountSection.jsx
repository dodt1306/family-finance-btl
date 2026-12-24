import { useCallback, useEffect, useState } from "react";
import { KeyRound } from "lucide-react";
import { authApi } from "@/api/api";
import { ErrorState, Field, FormError, SkeletonList } from "@/components/manage";
import PasswordInput from "@/components/auth/PasswordInput";
import PasswordStrengthMeter from "@/components/auth/PasswordStrengthMeter";
import ProfileCard from "./ProfileCard";
import SessionsCard from "./SessionsCard";
import { describeApiError } from "@/utils/apiErrors";
import { evaluate } from "@/utils/passwordStrength";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { useNavigation } from "@/contexts/NavigationContext";

const EMPTY = { oldPassword: "", newPassword: "", confirm: "" };

/** Dòng lỗi dưới ô nhập. */
const FieldError = ({ message }) => (message ? <span role="alert" className="mt-1 block text-xs text-rose-600">{message}</span> : null);

/**
 * 009 T087 / 010 US6: Tài khoản của tôi — hồ sơ (tên hiển thị, email), đổi mật khẩu, phiên đăng nhập.
 * Lỗi server theo mã: AUTH_007 → ô mật khẩu hiện tại; PASSWORD_TOO_WEAK / VALIDATION_ERROR → ô mật khẩu mới.
 */
export default function AccountSection() {
  const { changePassword } = useAuth();
  const toast = useToast();
  const { setLeaveGuard } = useNavigation();
  const [me, setMe] = useState(null);
  const [meError, setMeError] = useState(null);
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [serverRules, setServerRules] = useState(null);
  const [busy, setBusy] = useState(false);

  const loadMe = useCallback(async () => {
    setMeError(null);
    try {
      setMe(await authApi.me());
    } catch (e) {
      setMeError(describeApiError(e));
    }
  }, []);

  useEffect(() => {
    loadMe();
  }, [loadMe]);

  const dirty = Boolean(form.oldPassword || form.newPassword || form.confirm);
  const [profileDirty, setProfileDirty] = useState(false);
  useEffect(() => {
    const message = profileDirty && dirty
      ? "Thay đổi hồ sơ và mật khẩu đang nhập sẽ bị bỏ."
      : profileDirty ? "Thay đổi hồ sơ chưa được lưu." : dirty ? "Mật khẩu đang nhập sẽ bị xóa." : null;
    setLeaveGuard(message ? { message } : null);
    return () => setLeaveGuard(null);
  }, [dirty, profileDirty, setLeaveGuard]);

  const set = (k) => (v) => {
    setForm((f) => ({ ...f, [k]: v }));
    setErrors((e) => ({ ...e, [k]: undefined, form: undefined }));
  };

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!form.oldPassword) next.oldPassword = "Nhập mật khẩu hiện tại.";
    if (!evaluate(form.newPassword, me?.username).ok) next.newPassword = "Mật khẩu mới chưa đủ mạnh.";
    if (form.confirm !== form.newPassword) next.confirm = "Mật khẩu nhập lại không khớp.";
    setErrors(next);
    setServerRules(null);
    if (Object.keys(next).length) return;

    setBusy(true);
    const res = await changePassword(form.oldPassword, form.newPassword);
    setBusy(false);
    if (res.success) {
      setForm(EMPTY);
      setErrors({});
      toast.success("Đã đổi mật khẩu. Các thiết bị khác sẽ phải đăng nhập lại.");
      return;
    }
    if (res.code === "AUTH_007") setErrors({ oldPassword: "Mật khẩu hiện tại không đúng." });
    else if (res.code === "PASSWORD_TOO_WEAK") {
      setServerRules(res.data?.rules || []);
      setErrors({ newPassword: "Mật khẩu mới chưa đủ mạnh." });
    } else if (res.code === "VALIDATION_ERROR") setErrors({ newPassword: res.error || "Mật khẩu mới không hợp lệ." });
    else setErrors({ form: describeApiError({ code: res.code, message: res.error, data: res.data }) });
  };

  return (
    <div className="space-y-4">
      {meError && <ErrorState message={meError} onRetry={loadMe} />}
      {!me && !meError && <SkeletonList rows={2} />}
      {me && <ProfileCard key={`${me.displayName}|${me.email}`} me={me} onSaved={setMe} onDirtyChange={setProfileDirty} />}

      <section className="rounded-2xl border border-slate-200 bg-white shadow-sm">
        <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
          <KeyRound className="h-4 w-4 text-slate-400" aria-hidden="true" />
          <h3 className="font-semibold text-slate-800">Đổi mật khẩu</h3>
        </header>
        <form onSubmit={submit} className="max-w-md space-y-4 p-4" noValidate>
          <Field label="Mật khẩu hiện tại" required>
            <PasswordInput value={form.oldPassword} onChange={set("oldPassword")} autoComplete="current-password" invalid={Boolean(errors.oldPassword)} />
            <FieldError message={errors.oldPassword} />
          </Field>
          <Field label="Mật khẩu mới" required>
            <PasswordInput value={form.newPassword} onChange={(v) => { set("newPassword")(v); setServerRules(null); }}
              autoComplete="new-password" invalid={Boolean(errors.newPassword)} />
            <FieldError message={errors.newPassword} />
            <PasswordStrengthMeter password={form.newPassword} username={me?.username} rulesFromServer={serverRules} />
          </Field>
          <Field label="Nhập lại mật khẩu mới" required>
            <PasswordInput value={form.confirm} onChange={set("confirm")} autoComplete="new-password" invalid={Boolean(errors.confirm)} />
            <FieldError message={errors.confirm} />
          </Field>
          <FormError message={errors.form} />
          <p className="text-xs text-slate-500">Các thiết bị khác sẽ phải đăng nhập lại sau khi đổi mật khẩu.</p>
          <div className="flex justify-end gap-2">
            {dirty && (
              <button type="button" disabled={busy} onClick={() => { setForm(EMPTY); setErrors({}); }}
                className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Xóa</button>
            )}
            <button type="submit" disabled={busy || !dirty} className="btn btn-sm btn-primary disabled:opacity-50">
              {busy ? "Đang lưu…" : "Đổi mật khẩu"}
            </button>
          </div>
        </form>
      </section>

      <SessionsCard />
    </div>
  );
}
