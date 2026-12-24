import { useEffect, useRef, useState } from "react";
import { MailCheck } from "lucide-react";
import { authApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const RESEND_SECONDS = 60;

/**
 * 010 contracts/ui-flows.md §2 (US5, FR-035): yêu cầu liên kết đặt lại mật khẩu. Sau khi gửi luôn hiện cùng
 * một câu, dù email có thuộc tài khoản nào hay không.
 */
export default function ForgotPasswordForm({ go }) {
  const [email, setEmail] = useState("");
  const [error, setError] = useState(null);
  const [formError, setFormError] = useState(null);
  const [sent, setSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const inputRef = useRef(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  useEffect(() => {
    if (cooldown <= 0) return undefined;
    const t = setTimeout(() => setCooldown((c) => c - 1), 1000);
    return () => clearTimeout(t);
  }, [cooldown]);

  const send = async (e) => {
    e?.preventDefault();
    const v = email.trim();
    if (!v) return setError("Vui lòng nhập email.");
    if (!EMAIL_RE.test(v)) return setError("Email không hợp lệ.");
    setError(null);
    setFormError(null);
    setBusy(true);
    try {
      await authApi.forgotPassword(v);
      setSent(true);
      setCooldown(RESEND_SECONDS);
    } catch (err) {
      if (err.code === "VALIDATION_ERROR") setError("Email không hợp lệ.");
      else if (err.code === "NETWORK_ERROR") setFormError(describeApiError(err));
      else {
        // Lỗi khác: vẫn hiện câu chung để không lộ thông tin tài khoản.
        setSent(true);
        setCooldown(RESEND_SECONDS);
      }
    } finally {
      setBusy(false);
    }
  };

  if (sent) {
    return (
      <div>
        <div className="flex h-12 w-12 items-center justify-center rounded-full bg-emerald-50 text-emerald-600">
          <MailCheck className="h-6 w-6" aria-hidden="true" />
        </div>
        <h1 className="mt-4 text-xl font-bold text-slate-800">Kiểm tra hộp thư</h1>
        <p className="mt-2 text-sm text-slate-600" role="status">
          Nếu email này thuộc một tài khoản, chúng tôi đã gửi hướng dẫn đặt lại mật khẩu tới hộp thư.
        </p>
        <p className="mt-2 text-xs text-slate-500">Liên kết dùng được một lần trong 60 phút. Hãy xem cả thư mục Spam.</p>
        <div className="mt-6 space-y-2">
          <button type="button" onClick={() => go("login")} className="btn btn-primary w-full">Quay lại đăng nhập</button>
          <button type="button" onClick={send} disabled={cooldown > 0 || busy}
            className="btn w-full border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 disabled:opacity-60">
            {cooldown > 0 ? `Gửi lại sau ${cooldown} giây` : busy ? "Đang gửi…" : "Gửi lại"}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div>
      <h1 className="text-xl font-bold text-slate-800">Quên mật khẩu</h1>
      <p className="mt-1 text-sm text-slate-500">Nhập email của tài khoản, chúng tôi sẽ gửi liên kết đặt lại mật khẩu.</p>
      <form onSubmit={send} className="mt-5 space-y-4" noValidate>
        {formError && <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{formError}</p>}
        <div>
          <label htmlFor="forgot-email" className="mb-1 block text-sm font-medium text-slate-700">Email</label>
          <input ref={inputRef} id="forgot-email" type="email" name="email" autoComplete="email" autoCapitalize="none"
            className={`input ${error ? "!border-rose-400" : ""}`} value={email}
            onChange={(e) => { setEmail(e.target.value); setError(null); }}
            aria-invalid={Boolean(error) || undefined} aria-describedby="forgot-email-msg" disabled={busy} />
          <span id="forgot-email-msg" role={error ? "alert" : undefined}
            className={`mt-1 block text-xs ${error ? "text-rose-600" : "text-slate-500"}`}>
            {error || "Chỉ khôi phục được bằng email đã lưu trong tài khoản."}
          </span>
        </div>
        <button type="submit" disabled={busy} className="btn btn-primary w-full disabled:opacity-60">
          {busy ? "Đang gửi…" : "Gửi liên kết đặt lại"}
        </button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-600">
        <button type="button" onClick={() => go("login")} className="font-medium text-indigo-600 hover:text-indigo-700">
          Quay lại đăng nhập
        </button>
      </p>
    </div>
  );
}
