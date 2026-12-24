import { useCallback, useEffect, useState } from "react";
import { AlertTriangle, Landmark, Zap } from "lucide-react";
import { autoConfigApi, loanApi } from "@/api/api";
import { ErrorState, Field, FormError, SkeletonList } from "@/components/manage";
import { describeApiError } from "@/utils/apiErrors";
import { formatFull } from "@/utils/money";
import { useToast } from "@/contexts/ToastContext";
import { useNavigation } from "@/contexts/NavigationContext";

const TYPE = "SHOPEE";

/**
 * 009 T084 (US4): quy tắc tự gắn đơn mới nhập từ email vào khoản nợ (FR-029–FR-031).
 * Đọc / ghi cùng cấu hình SHOPEE mà nút "Tự động" ở trang Đơn hàng dùng (FR-030).
 */
export default function AutomationSection() {
  const toast = useToast();
  const { navigate, setLeaveGuard } = useNavigation();
  const [config, setConfig] = useState(null);       // cấu hình đã lưu (hoặc null nếu chưa có)
  const [liabilities, setLiabilities] = useState([]); // khoản nợ ACTIVE
  const [form, setForm] = useState({ enabled: false, liabilityId: "" });
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [saveError, setSaveError] = useState(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const [configs, overview] = await Promise.all([autoConfigApi.list(), loanApi.overview()]);
      const c = (Array.isArray(configs) ? configs : []).find((x) => (x.type || "").toUpperCase() === TYPE) || null;
      const active = (overview?.items || []).filter((i) => i.status === "ACTIVE");
      setConfig(c);
      setLiabilities(active);
      setForm({ enabled: Boolean(c?.enabled), liabilityId: c?.liabilityId || "" });
    } catch (e) {
      setLoadError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const dirty = !loading && (Boolean(form.enabled) !== Boolean(config?.enabled)
    || String(form.liabilityId || "") !== String(config?.liabilityId || ""));

  useEffect(() => {
    setLeaveGuard(dirty ? { message: "Thiết lập tự động hóa chưa được lưu." } : null);
    return () => setLeaveGuard(null);
  }, [dirty, setLeaveGuard]);

  const targetInactive = Boolean(config?.liabilityId) && config?.liabilityStatus && config.liabilityStatus !== "ACTIVE";
  const noActive = liabilities.length === 0;

  const submit = async (e) => {
    e.preventDefault();
    if (form.enabled && !form.liabilityId) {
      setSaveError("Hãy chọn khoản nợ đích trước khi bật.");
      return;
    }
    setBusy(true);
    setSaveError(null);
    try {
      const saved = await autoConfigApi.upsert({ type: TYPE, liabilityId: form.liabilityId || config?.liabilityId, enabled: form.enabled });
      setConfig(saved);
      setForm({ enabled: Boolean(saved?.enabled), liabilityId: saved?.liabilityId || "" });
      toast.success(saved?.enabled ? "Đã bật tự gắn đơn mới vào khoản nợ." : "Đã tắt tự gắn đơn mới.");
    } catch (err) {
      setSaveError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  if (loading) return <SkeletonList rows={3} />;
  if (loadError) return <ErrorState message={loadError} onRetry={load} />;

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <Zap className="h-4 w-4 text-orange-500" aria-hidden="true" />
        <h3 className="font-semibold text-slate-800">Tự động hóa đơn hàng</h3>
      </header>

      <form onSubmit={submit} className="space-y-4 p-4">
        {targetInactive && (
          <p role="alert" className="flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            Khoản nợ đích "{config.liabilityName || "đã chọn"}" không còn hoạt động. Đơn mới sẽ không được tự gắn cho tới khi bạn chọn khoản khác.
          </p>
        )}

        {noActive ? (
          <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 px-4 py-5 text-center">
            <Landmark className="mx-auto h-8 w-8 text-slate-300" aria-hidden="true" />
            <p className="mt-2 text-sm text-slate-600">Gia đình chưa có khoản nợ nào đang hoạt động, nên chưa bật được quy tắc này.</p>
            <button type="button" onClick={() => navigate("loans")} className="btn btn-sm btn-primary mt-3">Tạo khoản nợ</button>
          </div>
        ) : (
          <>
            <label className="flex items-center justify-between gap-4">
              <span>
                <span className="block text-sm font-medium text-slate-800">Tự gắn đơn mới nhập từ email vào khoản nợ</span>
                <span className="block text-xs text-slate-500">
                  Chỉ áp dụng cho đơn nhập từ thời điểm bật. Đơn cũ không bị gắn lại.
                </span>
              </span>
              <button type="button" role="switch" aria-checked={form.enabled}
                onClick={() => setForm((f) => ({ ...f, enabled: !f.enabled }))}
                className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition ${form.enabled ? "bg-orange-500" : "bg-slate-300"}`}>
                <span className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition ${form.enabled ? "translate-x-5" : "translate-x-0.5"}`} />
              </button>
            </label>

            <Field label="Khoản nợ đích" required={form.enabled}>
              <select className="select" value={form.liabilityId}
                onChange={(e) => setForm((f) => ({ ...f, liabilityId: e.target.value }))}>
                <option value="">-- Chọn khoản nợ --</option>
                {liabilities.map((l) => (
                  <option key={l.liabilityId} value={l.liabilityId}>
                    {l.name} · còn {formatFull(l.remaining)}
                  </option>
                ))}
              </select>
            </Field>
          </>
        )}

        <FormError message={saveError} />
        {!noActive && (
          <div className="flex justify-end gap-2">
            {dirty && (
              <button type="button" disabled={busy}
                onClick={() => setForm({ enabled: Boolean(config?.enabled), liabilityId: config?.liabilityId || "" })}
                className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hoàn tác</button>
            )}
            <button type="submit" disabled={!dirty || busy} className="btn btn-sm btn-primary disabled:opacity-50">
              {busy ? "Đang lưu…" : "Lưu"}
            </button>
          </div>
        )}
      </form>
    </section>
  );
}
