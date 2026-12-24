import { useState } from "react";
import { CheckCircle2, Landmark, Users, Wallet, X } from "lucide-react";
import { useAuth } from "@/contexts/AuthContext";
import LoginForm from "./LoginForm";
import RegisterForm from "./RegisterForm";
import ForgotPasswordForm from "./ForgotPasswordForm";
import ResetPasswordForm from "./ResetPasswordForm";

const BENEFITS = [
  { icon: Wallet, text: "Sổ thu chi chung cả nhà" },
  { icon: Landmark, text: "Theo dõi khoản vay, quỹ" },
  { icon: Users, text: "Mời người thân bằng một liên kết" },
];

const NOTICE_STYLE = {
  success: "border-emerald-200 bg-emerald-50 text-emerald-800",
  warning: "border-amber-200 bg-amber-50 text-amber-800",
  info: "border-sky-200 bg-sky-50 text-sky-800",
};

/**
 * 010 contracts/ui-flows.md §2: khung các màn hình xác thực (đăng nhập, đăng ký, quên / đặt lại mật khẩu).
 * Từ lg: hai cột (nhận diện + form); dưới lg: một cột. Rộng tối thiểu 360px.
 */
export default function AuthFlow({ initialView = "login" }) {
  const { authNotice, clearNotice } = useAuth();
  const [view, setView] = useState(initialView);

  const go = (next) => {
    setView(next);
    if (next !== "login") clearNotice();
  };

  let form;
  if (view === "register") form = <RegisterForm go={go} />;
  else if (view === "forgot") form = <ForgotPasswordForm go={go} />;
  else if (view === "reset") form = <ResetPasswordForm go={go} />;
  else form = <LoginForm go={go} />;

  return (
    <div className="min-h-screen bg-slate-100 lg:grid lg:grid-cols-2">
      <aside className="hidden flex-col justify-between bg-gradient-to-br from-indigo-700 to-indigo-900 p-10 text-white lg:flex">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-white/15">
            <Wallet className="h-6 w-6" aria-hidden="true" />
          </div>
          <span className="text-xl font-bold">Family Finance</span>
        </div>
        <div>
          <h2 className="text-3xl font-bold leading-tight">Quản lý tài chính gia đình, cùng nhau.</h2>
          <ul className="mt-8 space-y-4">
            {BENEFITS.map(({ icon: Icon, text }) => (
              <li key={text} className="flex items-center gap-3 text-indigo-100">
                <Icon className="h-5 w-5 shrink-0 text-indigo-300" aria-hidden="true" />
                {text}
              </li>
            ))}
          </ul>
        </div>
        <p className="text-xs text-indigo-300">© {new Date().getFullYear()} Family Finance</p>
      </aside>

      <main className="flex min-h-screen items-center justify-center px-4 py-8 sm:px-6">
        <div className="w-full max-w-[420px]">
          <div className="mb-6 flex items-center justify-center gap-2 lg:hidden">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600 text-white">
              <Wallet className="h-5 w-5" aria-hidden="true" />
            </div>
            <span className="text-lg font-bold text-slate-800">Family Finance</span>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
            <div aria-live="polite">
              {authNotice && (
                <div className={`mb-4 flex items-start gap-2 rounded-lg border px-3 py-2 text-sm ${NOTICE_STYLE[authNotice.type] || NOTICE_STYLE.info}`}>
                  {authNotice.type === "success" && <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />}
                  <span className="flex-1">{authNotice.message}</span>
                  <button type="button" onClick={clearNotice} aria-label="Đóng thông báo" className="text-current opacity-60 hover:opacity-100">
                    <X className="h-4 w-4" />
                  </button>
                </div>
              )}
            </div>
            {form}
          </div>
        </div>
      </main>
    </div>
  );
}
