import { useState } from "react";
import { MonitorSmartphone } from "lucide-react";
import { authApi } from "@/api/api";
import { ConfirmDialog } from "@/components/manage";
import { useToast } from "@/contexts/ToastContext";

/** 010 contracts/ui-flows.md §6 (FR-016): đăng xuất khỏi mọi thiết bị khác, giữ thiết bị hiện tại. */
export default function SessionsCard() {
  const toast = useToast();
  const [open, setOpen] = useState(false);

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="sessions-title">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <MonitorSmartphone className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 id="sessions-title" className="font-semibold text-slate-800">Phiên đăng nhập</h3>
      </header>
      <div className="flex flex-wrap items-center gap-3 p-4">
        <p className="min-w-0 flex-1 text-sm text-slate-600">
          Quên đăng xuất trên máy khác hoặc nghi ngờ người lạ dùng tài khoản? Đăng xuất mọi nơi trừ thiết bị này.
        </p>
        <button type="button" onClick={() => setOpen(true)} className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">
          Đăng xuất khỏi mọi thiết bị khác
        </button>
      </div>
      <ConfirmDialog
        open={open}
        title="Đăng xuất khỏi mọi thiết bị khác?"
        description="Các thiết bị khác sẽ phải đăng nhập lại. Thiết bị này vẫn đăng nhập."
        confirmLabel="Đăng xuất thiết bị khác"
        tone="neutral"
        onCancel={() => setOpen(false)}
        onConfirm={async () => {
          const res = await authApi.logoutOthers();
          setOpen(false);
          const n = Number(res?.revoked) || 0;
          toast.success(n > 0 ? `Đã đăng xuất ${n} thiết bị khác` : "Không có thiết bị nào khác đang đăng nhập");
        }}
      />
    </section>
  );
}
