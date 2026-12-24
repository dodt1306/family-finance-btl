import { useEffect, useState } from "react";
import { Ban } from "lucide-react";
import { authApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import { describeApiError } from "@/utils/apiErrors";
import { evaluate } from "@/utils/passwordStrength";
import PasswordInput from "./PasswordInput";
import PasswordStrengthMeter from "./PasswordStrengthMeter";

const INVALID_TEXT = {
  EXPIRED: "Liên kết đã hết hạn.",
  USED: "Liên kết đã được dùng.",
  SUPERSEDED: "Đã có liên kết mới hơn: hãy dùng liên kết trong thư gần nhất.",
  NOT_FOUND: "Liên kết không hợp lệ.",
};

const CODE_TO_STATUS = {
  RESET_TOKEN_EXPIRED: "EXPIRED",
  RESET_TOKEN_USED: "USED",
  RESET_TOKEN_SUPERSEDED: "SUPERSEDED",
  RESET_TOKEN_NOT_FOUND: "NOT_FOUND",
};

/**
 * 010 contracts/ui-flows.md §2 (US5, FR-036, FR-037): đặt mật khẩu mới từ liên kết trong thư. Liên kết không còn
 * hiệu lực → nêu lý do + "Gửi liên kết mới". Thành công → về đăng nhập (đăng xuất phiên hiện tại nếu có).
 */
export default function ResetPasswordForm({ go }) {
  const { pendingReset, clearPendingReset, status: authStatus, logout, setAuthNotice } = useAuth();
  const [check, setCheck] = useState(null);
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [errors, setErrors] = useState({});
  const [serverRules, setServerRules] = useState(null);
  const [formError, setFormError] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    if (!pendingReset) {
      setCheck({ status: "NOT_FOUND" });
      return undefined;
    }
    authApi.getResetToken(pendingReset)
      .then((r) => alive && setCheck(r))
      .catch((e) => alive && setCheck({ status: "ERROR", error: describeApiError(e) }));
    return () => {
      alive = false;
    };
  }, [pendingReset]);

  const requestNew = () => {
    clearPendingReset();
    go("forgot");
  };

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!evaluate(password, check?.username).ok) next.password = "Mật khẩu chưa đủ mạnh.";
    if (confirm !== password) next.confirm = "Mật khẩu xác nhận không khớp.";
    setErrors(next);
    setFormError(null);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      await authApi.resetPassword(pendingReset, password);
      clearPendingReset();
      if (authStatus === "member" || authStatus === "no-family") await logout();
      setAuthNotice({ type: "success", message: "Đã đặt mật khẩu mới, hãy đăng nhập." });
      go("login");
    } catch (err) {
      if (err.code === "PASSWORD_TOO_WEAK") {
        setServerRules(err.data?.rules || []);
        setErrors({ password: "Mật khẩu chưa đủ mạnh." });
      } else if (CODE_TO_STATUS[err.code]) {
        setCheck({ status: CODE_TO_STATUS[err.code] });
      } else {
        setFormError(describeApiError(err));
      }
      setBusy(false);
    }
  };

  if (!check) {
    return (
      <div className="space-y-3" aria-busy="true">
        <div className="h-6 w-1/2 animate-pulse rounded bg-slate-200" />
        <div className="h-10 w-full animate-pulse rounded-lg bg-slate-200" />
        <div className="h-10 w-full animate-pulse rounded-lg bg-slate-200" />
      </div>
    );
  }

  if (check.status !== "VALID") {
    return (
      <div>
        <div className="flex items-center gap-2 text-rose-600">
          <Ban className="h-5 w-5" aria-hidden="true" />
          <h1 className="text-lg font-bold">Không đặt lại được mật khẩu</h1>
        </div>
        <p role="alert" className="mt-2 text-sm text-slate-600">{check.error || INVALID_TEXT[check.status] || INVALID_TEXT.NOT_FOUND}</p>
        <div className="mt-5 space-y-2">
          <button type="button" onClick={requestNew} className="btn btn-primary w-full">Gửi liên kết mới</button>
          <button type="button" onClick={() => { clearPendingReset(); go("login"); }}
            className="btn w-full border border-slate-300 bg-white text-slate-700 hover:bg-slate-50">Quay lại đăng nhập</button>
        </div>
      </div>
    );
  }

  return (
    <div>
      <h1 className="text-xl font-bold text-slate-800">Đặt mật khẩu mới</h1>
      <p className="mt-1 text-sm text-slate-600">Cho tài khoản <strong>{check.username}</strong>.</p>
      <form onSubmit={submit} className="mt-5 space-y-4" noValidate>
        {/* Cho trình quản lý mật khẩu biết tài khoản nào đang đổi mật khẩu. */}
        <input type="text" name="username" autoComplete="username" value={check.username || ""} readOnly hidden />
        {formError && <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{formError}</p>}
        <div>
          <label htmlFor="reset-password" className="mb-1 block text-sm font-medium text-slate-700">Mật khẩu mới</label>
          <PasswordInput id="reset-password" name="new-password" autoComplete="new-password" value={password}
            onChange={(v) => { setPassword(v); setServerRules(null); setErrors((x) => ({ ...x, password: null })); }}
            invalid={Boolean(errors.password)} ariaDescribedBy="reset-password-msg reset-password-meter" disabled={busy} />
          {errors.password && <span id="reset-password-msg" role="alert" className="mt-1 block text-xs text-rose-600">{errors.password}</span>}
          <PasswordStrengthMeter id="reset-password-meter" password={password} username={check.username} rulesFromServer={serverRules} />
        </div>
        <div>
          <label htmlFor="reset-confirm" className="mb-1 block text-sm font-medium text-slate-700">Xác nhận mật khẩu</label>
          <PasswordInput id="reset-confirm" name="confirm-password" autoComplete="new-password" value={confirm}
            onChange={(v) => { setConfirm(v); setErrors((x) => ({ ...x, confirm: null })); }}
            invalid={Boolean(errors.confirm)} ariaDescribedBy="reset-confirm-msg" disabled={busy} />
          {errors.confirm && <span id="reset-confirm-msg" role="alert" className="mt-1 block text-xs text-rose-600">{errors.confirm}</span>}
        </div>
        <p className="text-xs text-slate-500">Sau khi đặt mật khẩu mới, mọi thiết bị đang đăng nhập sẽ phải đăng nhập lại.</p>
        <button type="submit" disabled={busy} className="btn btn-primary w-full disabled:opacity-60">
          {busy ? "Đang lưu…" : "Đặt mật khẩu mới"}
        </button>
      </form>
    </div>
  );
}
