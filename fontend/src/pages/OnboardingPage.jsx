import { useState } from "react";
import { Home, LogOut, MailWarning, Ticket, Wallet, X } from "lucide-react";
import { familyApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { isValid, normalize } from "@/utils/invitationCode";
import { uuid } from "@/utils/uuid";

const NOTICE_STYLE = {
  success: "border-emerald-200 bg-emerald-50 text-emerald-800",
  warning: "border-amber-200 bg-amber-50 text-amber-800",
  info: "border-sky-200 bg-sky-50 text-sky-800",
};

/**
 * 010 contracts/ui-flows.md §4: màn hình "Bắt đầu" cho tài khoản chưa có gia đình (FR-006):
 * tạo gia đình mới (FR-007) hoặc tham gia bằng mã mời (FR-023). Không có menu tài chính.
 */
export default function OnboardingPage() {
  const { user, logout, refresh, setPendingInvite, authNotice, clearNotice } = useAuth();
  const toast = useToast();

  const [name, setName] = useState("");
  const [nameError, setNameError] = useState(null);
  const [createError, setCreateError] = useState(null);
  const [creating, setCreating] = useState(false);
  const [requestId] = useState(uuid);

  const [code, setCode] = useState("");
  const [codeError, setCodeError] = useState(null);

  const validateName = (v) => {
    const t = v.trim();
    if (!t) return "Vui lòng nhập tên gia đình.";
    if (t.length < 2 || t.length > 60) return "Tên gia đình gồm 2–60 ký tự.";
    return null;
  };

  const createFamily = async (e) => {
    e.preventDefault();
    const err = validateName(name);
    setNameError(err);
    setCreateError(null);
    if (err) return;
    setCreating(true);
    try {
      const family = await familyApi.create({ name: name.trim(), requestId });
      clearNotice();
      await refresh();
      toast.success(`Đã tạo ${family?.name || name.trim()}. Bắt đầu bằng việc thêm tài khoản đầu tiên hoặc mời thành viên.`);
    } catch (e2) {
      setCreateError(describeApiError(e2));
      setCreating(false);
    }
  };

  const openInvitation = (e) => {
    e.preventDefault();
    const c = normalize(code);
    if (!isValid(c)) {
      setCodeError("Mã mời gồm 8 ký tự (chữ và số).");
      return;
    }
    setCodeError(null);
    clearNotice();
    setPendingInvite(c);
  };

  const displayName = user?.displayName || user?.username;

  return (
    <div className="min-h-screen bg-slate-100">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-4xl items-center justify-between gap-3 px-4 py-3">
          <div className="flex min-w-0 items-center gap-2">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-indigo-600 text-white">
              <Wallet className="h-5 w-5" aria-hidden="true" />
            </div>
            <span className="truncate font-bold text-slate-800">Family Finance</span>
          </div>
          <button type="button" onClick={logout} className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white text-slate-700 hover:bg-slate-50">
            <LogOut className="h-4 w-4" aria-hidden="true" /> Đăng xuất
          </button>
        </div>
      </header>

      <main className="mx-auto max-w-4xl px-4 py-8">
        <h1 className="text-2xl font-bold text-slate-800">Xin chào, {displayName}</h1>
        <p className="mt-1 text-sm text-slate-600">Tạo gia đình mới, hoặc tham gia gia đình của người thân bằng mã mời.</p>

        <div aria-live="polite">
          {authNotice && (
            <div className={`mt-4 flex items-start gap-2 rounded-lg border px-3 py-2 text-sm ${NOTICE_STYLE[authNotice.type] || NOTICE_STYLE.info}`}>
              <span className="flex-1">{authNotice.message}</span>
              <button type="button" onClick={clearNotice} aria-label="Đóng thông báo" className="opacity-60 hover:opacity-100">
                <X className="h-4 w-4" />
              </button>
            </div>
          )}
        </div>

        {user?.needsEmail && (
          <div className="mt-4 flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
            <MailWarning className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <span>Tài khoản chưa có email: bạn sẽ không tự lấy lại được mật khẩu khi quên. Thêm email trong Cài đặt → Tài khoản của tôi sau khi vào gia đình.</span>
          </div>
        )}

        <div className="mt-6 grid gap-4 md:grid-cols-2">
          <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm" aria-labelledby="create-family-title">
            <div className="flex items-center gap-2">
              <Home className="h-5 w-5 text-indigo-600" aria-hidden="true" />
              <h2 id="create-family-title" className="font-semibold text-slate-800">Tạo gia đình mới</h2>
            </div>
            <p className="mt-1 text-sm text-slate-500">Bạn sẽ là Quản trị và có thể mời người thân sau.</p>
            <form onSubmit={createFamily} className="mt-4 space-y-3" noValidate>
              <div>
                <label htmlFor="family-name" className="mb-1 block text-sm font-medium text-slate-700">Tên gia đình</label>
                <input
                  id="family-name"
                  className={`input ${nameError ? "!border-rose-400" : ""}`}
                  value={name}
                  maxLength={60}
                  placeholder="Ví dụ: Nhà Đỗ"
                  onChange={(e) => { setName(e.target.value); setNameError(null); }}
                  onBlur={() => name && setNameError(validateName(name))}
                  aria-invalid={Boolean(nameError) || undefined}
                  aria-describedby="family-name-msg"
                  disabled={creating}
                />
                <span id="family-name-msg" className={`mt-1 block text-xs ${nameError ? "text-rose-600" : "text-slate-500"}`} role={nameError ? "alert" : undefined}>
                  {nameError || "2–60 ký tự."}
                </span>
              </div>
              {createError && <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{createError}</p>}
              <button type="submit" disabled={creating} className="btn btn-primary w-full disabled:opacity-60">
                {creating ? "Đang tạo…" : "Tạo gia đình"}
              </button>
            </form>
          </section>

          <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm" aria-labelledby="join-family-title">
            <div className="flex items-center gap-2">
              <Ticket className="h-5 w-5 text-indigo-600" aria-hidden="true" />
              <h2 id="join-family-title" className="font-semibold text-slate-800">Tham gia bằng mã mời</h2>
            </div>
            <p className="mt-1 text-sm text-slate-500">Xin Quản trị gia đình gửi cho bạn liên kết hoặc mã mời.</p>
            <form onSubmit={openInvitation} className="mt-4 space-y-3" noValidate>
              <div>
                <label htmlFor="invite-code" className="mb-1 block text-sm font-medium text-slate-700">Mã mời</label>
                <input
                  id="invite-code"
                  className={`input font-mono uppercase tracking-wider ${codeError ? "!border-rose-400" : ""}`}
                  value={code}
                  maxLength={20}
                  placeholder="ABCD-EFGH"
                  autoComplete="off"
                  onChange={(e) => { setCode(e.target.value); setCodeError(null); }}
                  aria-invalid={Boolean(codeError) || undefined}
                  aria-describedby="invite-code-msg"
                />
                <span id="invite-code-msg" className={`mt-1 block text-xs ${codeError ? "text-rose-600" : "text-slate-500"}`} role={codeError ? "alert" : undefined}>
                  {codeError || "Nhận chữ thường, khoảng trắng, gạch nối."}
                </span>
              </div>
              <button type="submit" className="btn w-full border border-indigo-200 bg-indigo-50 text-indigo-700 hover:bg-indigo-100">
                Xem lời mời
              </button>
            </form>
          </section>
        </div>
      </main>
    </div>
  );
}
