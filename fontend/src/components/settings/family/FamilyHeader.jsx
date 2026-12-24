import { useEffect, useRef, useState } from "react";
import { Check, Home, Pencil, X } from "lucide-react";
import { StatusBadge } from "@/components/manage";
import { useNavigation } from "@/contexts/NavigationContext";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { formatDate } from "@/utils/text";

/** 010 contracts/ui-flows.md §5: tên gia đình, số thành viên; Quản trị đổi tên inline (FR-028). */
export default function FamilyHeader({ family, isAdmin, onRename }) {
  const toast = useToast();
  const { setLeaveGuard } = useNavigation();
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(family?.name || "");
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const inputRef = useRef(null);

  useEffect(() => {
    if (!editing) setName(family?.name || "");
  }, [family?.name, editing]);

  const dirty = editing && name.trim() !== (family?.name || "");
  useEffect(() => {
    setLeaveGuard(dirty ? { message: "Tên gia đình chưa được lưu. Rời trang?" } : null);
    return () => setLeaveGuard(null);
  }, [dirty, setLeaveGuard]);

  useEffect(() => {
    if (editing) inputRef.current?.focus();
  }, [editing]);

  const cancel = () => {
    setEditing(false);
    setError(null);
    setName(family?.name || "");
  };

  const save = async () => {
    const t = name.trim();
    if (t.length < 2 || t.length > 60) {
      setError("Tên gia đình gồm 2–60 ký tự.");
      return;
    }
    if (t === family?.name) {
      cancel();
      return;
    }
    setBusy(true);
    try {
      await onRename(t);
      setEditing(false);
      setError(null);
      toast.success("Đã đổi tên gia đình");
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
      <div className="flex items-start gap-3">
        <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600">
          <Home className="h-5 w-5" aria-hidden="true" />
        </div>
        <div className="min-w-0 flex-1">
          {editing ? (
            <div>
              <div className="flex gap-2">
                <label htmlFor="family-rename" className="sr-only">Tên gia đình</label>
                <input
                  ref={inputRef}
                  id="family-rename"
                  className={`input min-w-0 flex-1 ${error ? "!border-rose-400" : ""}`}
                  value={name}
                  maxLength={60}
                  onChange={(e) => { setName(e.target.value); setError(null); }}
                  onKeyDown={(e) => {
                    if (e.key === "Enter") { e.preventDefault(); save(); }
                    if (e.key === "Escape") { e.preventDefault(); cancel(); }
                  }}
                  aria-invalid={Boolean(error) || undefined}
                  aria-describedby={error ? "family-rename-msg" : undefined}
                  disabled={busy}
                />
                <button type="button" onClick={save} disabled={busy} aria-label="Lưu tên gia đình"
                  className="btn btn-sm btn-primary inline-flex items-center"><Check className="h-4 w-4" /></button>
                <button type="button" onClick={cancel} disabled={busy} aria-label="Hủy đổi tên"
                  className="btn btn-sm inline-flex items-center border border-slate-300 bg-white hover:bg-slate-50"><X className="h-4 w-4" /></button>
              </div>
              {error && <span id="family-rename-msg" role="alert" className="mt-1 block text-xs text-rose-600">{error}</span>}
            </div>
          ) : (
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="truncate text-lg font-bold text-slate-800">{family?.name}</h2>
              {isAdmin && (
                <button type="button" onClick={() => setEditing(true)} aria-label="Đổi tên gia đình"
                  className="rounded p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700">
                  <Pencil className="h-4 w-4" />
                </button>
              )}
              {family?.myRole && <StatusBadge status={family.myRole} text={`Bạn: ${family.myRole === "ADMIN" ? "Quản trị" : "Thành viên"}`} />}
            </div>
          )}
          <p className="mt-0.5 text-sm text-slate-500">
            {family?.memberCount} thành viên{family?.createdAt ? ` · tạo ${formatDate(family.createdAt)}` : ""}
          </p>
        </div>
      </div>
    </section>
  );
}
