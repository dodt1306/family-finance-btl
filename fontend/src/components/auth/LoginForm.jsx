import { useEffect, useRef, useState } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { describeApiError } from "@/utils/apiErrors";
import PasswordInput from "./PasswordInput";
import LockCountdown from "./LockCountdown";

/**
 * 010 contracts/ui-flows.md §2 (US2): đăng nhập bằng tên đăng nhập hoặc email.
 * AUTH_001: xóa ô mật khẩu, giữ ô tên, focus mật khẩu (FR-012). AUTH_LOCKED: đếm ngược (FR-013).
 */
export default function LoginForm({ go }) {
  const { login } = useAuth();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [rememberMe, setRememberMe] = useState(false);
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [lockSeconds, setLockSeconds] = useState(0);
  const [busy, setBusy] = useState(false);
  const userRef = useRef(null);
  const passRef = useRef(null);

  useEffect(() => {
    userRef.current?.focus();
  }, []);

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!username.trim()) next.username = "Vui lòng nhập tên đăng nhập hoặc email.";
    if (!password) next.password = "Vui lòng nhập mật khẩu.";
    setErrors(next);
    setFormError(null);
    if (next.username) {
      userRef.current?.focus();
      return;
    }
    if (next.password) {
      passRef.current?.focus();
      return;
    }
    setBusy(true);
    const res = await login({ username: username.trim(), password, rememberMe });
    setBusy(false);
    if (res.success) return;
    if (res.code === "AUTH_LOCKED") {
      setLockSeconds(Number(res.data?.retryAfterSeconds) || 900);
      setPassword("");
      return;
    }
    if (res.code === "AUTH_001") {
      setFormError("Tên đăng nhập/email hoặc mật khẩu không đúng.");
      setPassword("");
      setTimeout(() => passRef.current?.focus(), 0);
      return;
    }
    if (res.code === "NETWORK_ERROR") setPassword("");
    setFormError(describeApiError({ code: res.code, message: res.error, data: res.data }));
  };

  const locked = lockSeconds > 0;

  return (
    <div>
      <h1 className="text-xl font-bold text-slate-800">Đăng nhập</h1>
      <p className="mt-1 text-sm text-slate-500">Chào mừng trở lại Family Finance.</p>

      <form onSubmit={submit} className="mt-5 space-y-4" noValidate>
        {locked && (
          <div className="space-y-2">
            <LockCountdown seconds={lockSeconds} onDone={() => setLockSeconds(0)} />
            <p className="text-xs text-slate-600">
              Quên mật khẩu?{" "}
              <button type="button" onClick={() => go("forgot")} className="font-medium text-indigo-600 hover:text-indigo-700">
                Đặt lại qua email
              </button>{" "}
              để mở khóa ngay.
            </p>
          </div>
        )}
        {formError && !locked && (
          <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{formError}</p>
        )}

        <div>
          <label htmlFor="login-username" className="mb-1 block text-sm font-medium text-slate-700">Tên đăng nhập hoặc email</label>
          <input
            ref={userRef}
            id="login-username"
            name="username"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            className={`input ${errors.username ? "!border-rose-400" : ""}`}
            value={username}
            onChange={(e) => { setUsername(e.target.value); setErrors((x) => ({ ...x, username: null })); }}
            aria-invalid={Boolean(errors.username) || undefined}
            aria-describedby={errors.username ? "login-username-msg" : undefined}
            disabled={busy}
          />
          {errors.username && <span id="login-username-msg" role="alert" className="mt-1 block text-xs text-rose-600">{errors.username}</span>}
        </div>

        <div>
          <div className="mb-1 flex items-center justify-between">
            <label htmlFor="login-password" className="block text-sm font-medium text-slate-700">Mật khẩu</label>
            <button type="button" onClick={() => go("forgot")} className="text-sm font-medium text-indigo-600 hover:text-indigo-700">
              Quên mật khẩu?
            </button>
          </div>
          <PasswordInput
            inputRef={passRef}
            id="login-password"
            name="password"
            autoComplete="current-password"
            value={password}
            onChange={(v) => { setPassword(v); setErrors((x) => ({ ...x, password: null })); }}
            invalid={Boolean(errors.password)}
            ariaDescribedBy={errors.password ? "login-password-msg" : undefined}
            disabled={busy}
          />
          {errors.password && <span id="login-password-msg" role="alert" className="mt-1 block text-xs text-rose-600">{errors.password}</span>}
        </div>

        <div>
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input type="checkbox" className="h-4 w-4 rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
              checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} disabled={busy} />
            Ghi nhớ đăng nhập
          </label>
          <p className="ml-6 mt-0.5 text-xs text-slate-500">Không chọn: đăng xuất khi đóng trình duyệt.</p>
        </div>

        <button type="submit" disabled={busy || locked} className="btn btn-primary w-full disabled:opacity-60">
          {busy ? "Đang đăng nhập…" : "Đăng nhập"}
        </button>
      </form>

      <p className="mt-6 text-center text-sm text-slate-600">
        Chưa có tài khoản?{" "}
        <button type="button" onClick={() => go("register")} className="font-medium text-indigo-600 hover:text-indigo-700">
          Tạo tài khoản
        </button>
      </p>
    </div>
  );
}
