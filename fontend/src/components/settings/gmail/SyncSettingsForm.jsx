import { useCallback, useEffect, useState } from "react";
import { Settings2 } from "lucide-react";
import { gmailApi } from "@/api/api";
import { ErrorState, FormError, SkeletonList } from "@/components/manage";
import { describeApiError } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { useNavigation } from "@/contexts/NavigationContext";

const INTERVALS = [
  { value: 15, label: "15 phút" },
  { value: 30, label: "30 phút" },
  { value: 60, label: "1 giờ" },
  { value: 360, label: "6 giờ" },
];
const LOOKBACKS = [
  { value: 7, label: "7 ngày" },
  { value: 30, label: "30 ngày" },
  { value: 90, label: "90 ngày" },
];

/** Nhóm nút chọn một trong nhiều giá trị. */
function Segmented({ options, value, onChange, label }) {
  return (
    <div role="radiogroup" aria-label={label} className="inline-flex flex-wrap rounded-lg border border-slate-200 bg-slate-50 p-0.5">
      {options.map((o) => (
        <button key={o.value} type="button" role="radio" aria-checked={value === o.value} onClick={() => onChange(o.value)}
          className={`rounded-md px-3 py-1.5 text-sm font-medium transition ${
            value === o.value ? "bg-white text-indigo-700 shadow-sm" : "text-slate-600 hover:text-slate-900"}`}>
          {o.label}
        </button>
      ))}
    </div>
  );
}

/** Hai bản cài đặt có giống nhau không. */
const same = (a, b) => a && b && a.autoSyncEnabled === b.autoSyncEnabled
  && a.intervalMinutes === b.intervalMinutes && a.initialLookbackDays === b.initialLookbackDays;

/**
 * 009 T075: thiết lập đồng bộ của gia đình (FR-026, FR-028). Lưu xong gọi onSaved để thẻ hiện lại "Tiếp theo".
 * Còn thay đổi chưa lưu → hỏi bằng hộp thoại của ứng dụng khi rời trang / đổi mục (R20).
 */
export default function SyncSettingsForm({ onSaved }) {
  const toast = useToast();
  const { setLeaveGuard } = useNavigation();
  const [saved, setSaved] = useState(null);
  const [form, setForm] = useState(null);
  const [loadError, setLoadError] = useState(null);
  const [saveError, setSaveError] = useState(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoadError(null);
    try {
      const s = await gmailApi.getSettings();
      setSaved(s);
      setForm(s);
    } catch (e) {
      setLoadError(describeApiError(e));
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const dirty = Boolean(form && saved && !same(form, saved));

  useEffect(() => {
    setLeaveGuard(dirty ? { message: "Thiết lập đồng bộ chưa được lưu." } : null);
    return () => setLeaveGuard(null);
  }, [dirty, setLeaveGuard]);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setSaveError(null);
    try {
      const s = await gmailApi.saveSettings({
        autoSyncEnabled: form.autoSyncEnabled,
        intervalMinutes: form.intervalMinutes,
        initialLookbackDays: form.initialLookbackDays,
      });
      setSaved(s);
      setForm(s);
      toast.success("Đã lưu thiết lập đồng bộ.");
      onSaved?.();
    } catch (err) {
      setSaveError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <Settings2 className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 className="font-semibold text-slate-800">Thiết lập đồng bộ</h3>
      </header>
      <div className="p-4">
        {loadError && <ErrorState message={loadError} onRetry={load} />}
        {!form && !loadError && <SkeletonList rows={2} />}
        {form && (
          <form onSubmit={submit} className="space-y-4">
            <label className="flex items-center justify-between gap-4">
              <span>
                <span className="block text-sm font-medium text-slate-800">Tự động đồng bộ</span>
                <span className="block text-xs text-slate-500">Tắt thì chỉ đồng bộ khi bấm "Đồng bộ ngay".</span>
              </span>
              <button type="button" role="switch" aria-checked={form.autoSyncEnabled}
                onClick={() => setForm((f) => ({ ...f, autoSyncEnabled: !f.autoSyncEnabled }))}
                className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition ${
                  form.autoSyncEnabled ? "bg-indigo-600" : "bg-slate-300"}`}>
                <span className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition ${
                  form.autoSyncEnabled ? "translate-x-5" : "translate-x-0.5"}`} />
              </button>
            </label>

            <div className={form.autoSyncEnabled ? "" : "opacity-50"}>
              <p className="mb-1.5 text-sm font-medium text-slate-800">Chu kỳ</p>
              <Segmented label="Chu kỳ đồng bộ" options={INTERVALS} value={form.intervalMinutes}
                onChange={(v) => setForm((f) => ({ ...f, intervalMinutes: v }))} />
            </div>

            <div>
              <p className="mb-1.5 text-sm font-medium text-slate-800">Phạm vi lần đầu</p>
              <Segmented label="Phạm vi lần đầu" options={LOOKBACKS} value={form.initialLookbackDays}
                onChange={(v) => setForm((f) => ({ ...f, initialLookbackDays: v }))} />
              <p className="mt-1 text-xs text-slate-500">Áp dụng khi liên kết Gmail mới và khi bấm "Đồng bộ ngay".</p>
            </div>

            <FormError message={saveError} />
            <div className="flex justify-end gap-2">
              {dirty && (
                <button type="button" onClick={() => setForm(saved)} disabled={busy}
                  className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hoàn tác</button>
              )}
              <button type="submit" disabled={!dirty || busy} className="btn btn-sm btn-primary disabled:opacity-50">
                {busy ? "Đang lưu…" : "Lưu"}
              </button>
            </div>
          </form>
        )}
      </div>
    </section>
  );
}
