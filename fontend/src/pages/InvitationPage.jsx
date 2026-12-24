import { useCallback, useEffect, useState } from "react";
import { Ban, Clock, Home, Users, Wallet } from "lucide-react";
import { invitationApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import LockCountdown from "@/components/auth/LockCountdown";
import { describeApiError } from "@/utils/apiErrors";
import { formatDate } from "@/utils/text";

const ROLE_LABEL = { ADMIN: "Quản trị", MEMBER: "Thành viên" };

const INVALID_TEXT = {
  USED: "Lời mời này đã được dùng.",
  REVOKED: "Lời mời này đã bị thu hồi.",
  EXPIRED: "Lời mời này đã hết hạn.",
  NOT_FOUND: "Không tìm thấy lời mời.",
  INVALID_FORMAT: "Mã mời không hợp lệ.",
};

/** Khung trang lời mời. */
function Shell({ children }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-100 px-4 py-8">
      <div className="w-full max-w-md">
        <div className="mb-6 flex items-center justify-center gap-2">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600 text-white">
            <Wallet className="h-5 w-5" aria-hidden="true" />
          </div>
          <span className="text-lg font-bold text-slate-800">Family Finance</span>
        </div>
        <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">{children}</div>
      </div>
    </div>
  );
}

/**
 * 010 contracts/ui-flows.md §3 (US3): trang lời mời. Hiển thị theo trạng thái lời mời và người đang xem
 * (chưa đăng nhập / chưa có gia đình / cùng gia đình / gia đình khác). Mọi lối thoát xóa lời mời đang mở.
 */
export default function InvitationPage({ code }) {
  const { status, user, logout, refresh, setPendingInvite, setInviteAuthView, requestRestoreNav } = useAuth();
  const toast = useToast();
  const [preview, setPreview] = useState(null);
  const [error, setError] = useState(null);
  const [lockSeconds, setLockSeconds] = useState(0);
  const [busy, setBusy] = useState(false);
  const [acceptError, setAcceptError] = useState(null);

  const load = useCallback(async () => {
    setError(null);
    setPreview(null);
    try {
      setPreview(await invitationApi.preview(code));
    } catch (e) {
      if (e.code === "INVITATION_ATTEMPTS_LOCKED") setLockSeconds(Number(e.data?.retryAfterSeconds) || 900);
      setError(e);
    }
  }, [code]);

  useEffect(() => {
    load();
  }, [load, status]);

  const leave = () => setPendingInvite(null);

  const goAuth = (view) => setInviteAuthView(view);

  const accept = async () => {
    setBusy(true);
    setAcceptError(null);
    try {
      await invitationApi.accept(code);
      const familyName = preview?.familyName;
      setPendingInvite(null);
      await refresh();
      toast.success(familyName ? `Chào mừng đến ${familyName}!` : "Đã tham gia gia đình.");
    } catch (e) {
      setAcceptError(describeApiError(e));
      setBusy(false);
    }
  };

  const logoutAndSwitch = async () => {
    await logout();
    setInviteAuthView(null);
  };

  const openFamilySettings = () => {
    try {
      sessionStorage.setItem("ff.nav", JSON.stringify({ page: "settings", params: { section: "family" } }));
    } catch {
      // bỏ qua
    }
    requestRestoreNav();
    setPendingInvite(null);
  };

  if (lockSeconds > 0) {
    return (
      <Shell>
        <h1 className="text-lg font-bold text-slate-800">Lời mời</h1>
        <div className="mt-4">
          <LockCountdown seconds={lockSeconds} text="Nhập sai mã quá nhiều lần, thử lại sau" onDone={() => { setLockSeconds(0); load(); }} />
        </div>
        <button type="button" onClick={leave} className="btn btn-sm mt-4 w-full border border-slate-300 bg-white hover:bg-slate-50">Quay lại</button>
      </Shell>
    );
  }

  if (!preview && !error) {
    return (
      <Shell>
        <div className="space-y-3" aria-busy="true" aria-live="polite">
          <div className="h-5 w-2/3 animate-pulse rounded bg-slate-200" />
          <div className="h-4 w-full animate-pulse rounded bg-slate-200" />
          <div className="h-10 w-full animate-pulse rounded-lg bg-slate-200" />
        </div>
      </Shell>
    );
  }

  const invalidStatus = error
    ? error.code === "INVITATION_NOT_FOUND" ? "NOT_FOUND" : error.code === "INVITATION_INVALID_FORMAT" ? "INVALID_FORMAT" : null
    : preview.status !== "PENDING" ? preview.status : null;

  if (error && !invalidStatus) {
    return (
      <Shell>
        <h1 className="text-lg font-bold text-slate-800">Không mở được lời mời</h1>
        <p role="alert" className="mt-2 text-sm text-slate-600">{describeApiError(error)}</p>
        <div className="mt-5 flex gap-2">
          <button type="button" onClick={load} className="btn btn-sm btn-primary flex-1">Thử lại</button>
          <button type="button" onClick={leave} className="btn btn-sm flex-1 border border-slate-300 bg-white hover:bg-slate-50">Bỏ qua</button>
        </div>
      </Shell>
    );
  }

  if (invalidStatus) {
    return (
      <Shell>
        <div className="flex items-center gap-2 text-rose-600">
          <Ban className="h-5 w-5" aria-hidden="true" />
          <h1 className="text-lg font-bold">{INVALID_TEXT[invalidStatus] || "Lời mời không còn hiệu lực."}</h1>
        </div>
        <p className="mt-2 text-sm text-slate-600">Hãy xin Quản trị gia đình gửi lời mời mới.</p>
        <button type="button" onClick={leave} className="btn btn-primary mt-5 w-full">
          {status === "anonymous" ? "Đến trang đăng nhập" : "Về trang chính"}
        </button>
      </Shell>
    );
  }

  const viewer = preview.viewer?.status;
  const header = (
    <>
      <div className="flex h-12 w-12 items-center justify-center rounded-full bg-indigo-50 text-indigo-600">
        <Users className="h-6 w-6" aria-hidden="true" />
      </div>
      <h1 className="mt-4 text-lg font-bold text-slate-800">
        {preview.inviterName ? <><span>{preview.inviterName}</span> mời bạn tham gia gia đình </> : "Bạn được mời tham gia gia đình "}
        <span className="text-indigo-700">{preview.familyName}</span>
      </h1>
      <dl className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-sm text-slate-600">
        <div className="flex items-center gap-1"><dt className="sr-only">Vai trò</dt><dd>Vai trò: <strong>{ROLE_LABEL[preview.role] || preview.role}</strong></dd></div>
        <div className="flex items-center gap-1"><Clock className="h-4 w-4" aria-hidden="true" /><dt className="sr-only">Hạn</dt><dd>Hết hạn {formatDate(preview.expiresAt)}</dd></div>
      </dl>
    </>
  );

  if (status === "anonymous") {
    return (
      <Shell>
        {header}
        <div className="mt-6 space-y-2">
          <button type="button" onClick={() => goAuth("register")} className="btn btn-primary w-full">Tạo tài khoản và tham gia</button>
          <button type="button" onClick={() => goAuth("login")} className="btn w-full border border-slate-300 bg-white text-slate-700 hover:bg-slate-50">Tôi đã có tài khoản</button>
          <button type="button" onClick={leave} className="w-full py-2 text-sm text-slate-500 hover:text-slate-700">Bỏ qua lời mời</button>
        </div>
      </Shell>
    );
  }

  if (viewer === "SAME_FAMILY") {
    return (
      <Shell>
        <div className="flex items-center gap-2 text-emerald-700">
          <Home className="h-5 w-5" aria-hidden="true" />
          <h1 className="text-lg font-bold">Bạn đã là thành viên của {preview.familyName}</h1>
        </div>
        <p className="mt-2 text-sm text-slate-600">Lời mời vẫn còn dùng được cho người khác.</p>
        <button type="button" onClick={leave} className="btn btn-primary mt-5 w-full">Mở ứng dụng</button>
      </Shell>
    );
  }

  if (viewer === "OTHER_FAMILY") {
    return (
      <Shell>
        {header}
        <p className="mt-4 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          Bạn đang thuộc gia đình <strong>{preview.viewer.familyName}</strong>. Để tham gia <strong>{preview.familyName}</strong>,
          hãy rời gia đình hiện tại trong Cài đặt → Gia đình.
        </p>
        <div className="mt-5 space-y-2">
          <button type="button" onClick={openFamilySettings} className="btn btn-primary w-full">Mở Cài đặt → Gia đình</button>
          <button type="button" onClick={logoutAndSwitch} className="btn w-full border border-slate-300 bg-white text-slate-700 hover:bg-slate-50">Đăng xuất và dùng tài khoản khác</button>
          <button type="button" onClick={leave} className="w-full py-2 text-sm text-slate-500 hover:text-slate-700">Bỏ qua lời mời</button>
        </div>
      </Shell>
    );
  }

  // Đã đăng nhập, chưa có gia đình.
  return (
    <Shell>
      {header}
      <p className="mt-4 text-sm text-slate-600">Bạn đang đăng nhập với <strong>{user?.username}</strong>.</p>
      {acceptError && <p role="alert" className="mt-3 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{acceptError}</p>}
      <div className="mt-5 space-y-2">
        <button type="button" onClick={accept} disabled={busy} className="btn btn-primary w-full disabled:opacity-60">
          {busy ? "Đang tham gia…" : "Tham gia"}
        </button>
        <button type="button" onClick={logoutAndSwitch} disabled={busy} className="btn w-full border border-slate-300 bg-white text-slate-700 hover:bg-slate-50">
          Đăng xuất và dùng tài khoản khác
        </button>
        <button type="button" onClick={leave} disabled={busy} className="w-full py-2 text-sm text-slate-500 hover:text-slate-700">Bỏ qua lời mời</button>
      </div>
    </Shell>
  );
}
