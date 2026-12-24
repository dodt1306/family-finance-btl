import { useCallback, useEffect, useState } from "react";
import { AlertTriangle, Loader2 } from "lucide-react";
import { gmailApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { formatDateTime } from "@/utils/text";

/**
 * 009 T067: "Email lỗi" — mọi email FAILED; "Cần bạn xử lý" khi đã tự xử lý đủ số lần (research R9).
 * Thử lại / Bỏ qua từng email. Chỉ hiện khi có email lỗi. reloadKey đổi → tải lại.
 */
export default function FailedEmailsPanel({ reloadKey, onChanged }) {
  const toast = useToast();
  const [items, setItems] = useState([]);
  const [busy, setBusy] = useState({}); // id → "retry" | "ignore"

  const load = useCallback(async () => {
    try {
      const list = await gmailApi.listFailedMessages();
      setItems(Array.isArray(list) ? list : []);
    } catch {
      /* lỗi tải phụ: giữ danh sách cũ */
    }
  }, []);

  useEffect(() => {
    load();
  }, [load, reloadKey]);

  const run = async (m, action) => {
    setBusy((b) => ({ ...b, [m.id]: action }));
    try {
      if (action === "retry") {
        const res = await gmailApi.retryMessage(m.id);
        if (res?.outcome === "ORDER_CREATED") toast.success(res.orderCode ? `Đã tạo đơn ${res.orderCode} từ email.` : "Đã tạo đơn từ email.");
        else if (res?.outcome === "DUPLICATE") toast.info("Đơn của email này đã có, không tạo thêm.");
        else toast.error(res?.message?.reason?.message || "Vẫn chưa đọc được email này.");
      } else {
        await gmailApi.ignoreMessage(m.id);
        toast.success("Đã bỏ qua email.");
      }
      await load();
      onChanged?.();
    } catch (e) {
      toast.error(describeApiError(e));
      if (e?.code === "GMAIL_MESSAGE_NOT_FAILED") load();
    } finally {
      setBusy((b) => {
        const next = { ...b };
        delete next[m.id];
        return next;
      });
    }
  };

  if (items.length === 0) return null;

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <AlertTriangle className="h-4 w-4 text-amber-500" aria-hidden="true" />
        <h3 className="font-semibold text-slate-800">Email lỗi</h3>
        <span className="text-sm text-slate-500">({items.length})</span>
      </header>
      <ul className="divide-y divide-slate-100">
        {items.map((m) => (
          <li key={m.id} className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center">
            <div className="min-w-0 flex-1">
              <p className="truncate text-sm font-medium text-slate-800" title={m.subject || undefined}>
                {m.subject || "(Chưa đọc được tiêu đề)"}
              </p>
              <p className="text-xs text-slate-500">
                {m.mailboxEmail}{m.receivedAt ? ` · ${formatDateTime(m.receivedAt)}` : ""}
              </p>
              <p className="mt-0.5 text-xs text-rose-700">{m.reason?.message || "Không đọc được email"}</p>
              {m.needsUser ? (
                <span className="mt-1 inline-flex rounded-full bg-rose-50 px-2 py-0.5 text-[11px] font-semibold text-rose-700">
                  Cần bạn xử lý
                </span>
              ) : m.autoRetryPending ? (
                <span className="mt-1 inline-flex rounded-full bg-amber-50 px-2 py-0.5 text-[11px] font-medium text-amber-700">
                  Đã xử lý {m.attempts}/{m.maxAutoAttempts} lần · sẽ tự thử lại
                </span>
              ) : null}
            </div>
            <div className="flex shrink-0 gap-2">
              {m.linkId != null && (
                <button type="button" onClick={() => run(m, "retry")} disabled={Boolean(busy[m.id])}
                  className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 disabled:opacity-60">
                  {busy[m.id] === "retry" && <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />} Thử lại
                </button>
              )}
              <button type="button" onClick={() => run(m, "ignore")} disabled={Boolean(busy[m.id])}
                className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white text-slate-500 hover:bg-slate-50 disabled:opacity-60">
                {busy[m.id] === "ignore" && <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />} Bỏ qua
              </button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
