import { useEffect, useRef, useState } from "react";
import { Copy, Share2 } from "lucide-react";
import Modal from "@/components/Modal";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { format, inviteLink } from "@/utils/invitationCode";
import { formatDate } from "@/utils/text";
import { uuid } from "@/utils/uuid";

const ROLES = [
  { id: "MEMBER", label: "Thành viên", hint: "Xem và ghi dữ liệu tài chính của gia đình." },
  { id: "ADMIN", label: "Quản trị", hint: "Thêm quyền mời, xóa thành viên, đổi vai trò, đổi tên gia đình." },
];

/** Ô hiển thị giá trị kèm nút sao chép. */
function CopyField({ id, label, value, mono }) {
  const toast = useToast();
  const inputRef = useRef(null);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      toast.success("Đã sao chép");
    } catch {
      inputRef.current?.select();
      toast.info("Đã chọn sẵn, hãy nhấn Ctrl+C (hoặc giữ để sao chép).");
    }
  };
  return (
    <div>
      <label htmlFor={id} className="mb-1 block text-sm font-medium text-slate-700">{label}</label>
      <div className="flex gap-2">
        <input ref={inputRef} id={id} readOnly value={value} onFocus={(e) => e.target.select()}
          className={`input min-w-0 flex-1 bg-slate-50 text-sm ${mono ? "font-mono tracking-wider" : ""}`} />
        <button type="button" onClick={copy} className="btn btn-sm inline-flex shrink-0 items-center gap-1 border border-slate-300 bg-white hover:bg-slate-50">
          <Copy className="h-4 w-4" aria-hidden="true" /> Sao chép
        </button>
      </div>
    </div>
  );
}

/**
 * 010 contracts/ui-flows.md §5 (US3, FR-019): mời thành viên. Bước 1: vai trò + ghi chú. Bước 2: liên kết và mã
 * (sao chép / chia sẻ). Gửi qua Zalo, Messenger… do Quản trị tự làm.
 */
export default function InviteMemberModal({ open, onClose, onCreate }) {
  const [role, setRole] = useState("MEMBER");
  const [note, setNote] = useState("");
  const [requestId, setRequestId] = useState(uuid);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [created, setCreated] = useState(null);

  useEffect(() => {
    if (open) {
      setRole("MEMBER");
      setNote("");
      setRequestId(uuid());
      setError(null);
      setCreated(null);
    }
  }, [open]);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      setCreated(await onCreate({ role, note: note.trim() || undefined, requestId }));
    } catch (e2) {
      setError(describeApiError(e2));
    } finally {
      setBusy(false);
    }
  };

  const share = async () => {
    try {
      await navigator.share({
        title: "Lời mời Family Finance",
        text: `Tham gia gia đình trên Family Finance. Mã mời: ${format(created.code)}`,
        url: inviteLink(created.code),
      });
    } catch {
      // người dùng hủy chia sẻ
    }
  };

  return (
    <Modal open={open} title="Mời thành viên" subtitle={created ? "Gửi liên kết hoặc mã cho người được mời" : undefined}
      onClose={busy ? () => {} : onClose} maxWidth="sm:max-w-lg">
      {!created ? (
        <form onSubmit={submit} className="space-y-4">
          <fieldset>
            <legend className="mb-2 text-sm font-medium text-slate-700">Vai trò khi tham gia</legend>
            <div className="space-y-2">
              {ROLES.map((r) => (
                <label key={r.id} className={`flex cursor-pointer items-start gap-3 rounded-lg border p-3 ${role === r.id ? "border-indigo-400 bg-indigo-50" : "border-slate-200 bg-white"}`}>
                  <input type="radio" name="invite-role" value={r.id} checked={role === r.id} onChange={() => setRole(r.id)}
                    className="mt-0.5 h-4 w-4 text-indigo-600 focus:ring-indigo-500" />
                  <span>
                    <span className="block text-sm font-medium text-slate-800">{r.label}</span>
                    <span className="block text-xs text-slate-500">{r.hint}</span>
                  </span>
                </label>
              ))}
            </div>
          </fieldset>
          <div>
            <label htmlFor="invite-note" className="mb-1 block text-sm font-medium text-slate-700">Ghi chú (không bắt buộc)</label>
            <input id="invite-note" className="input" value={note} maxLength={60} placeholder="Ví dụ: Mẹ"
              onChange={(e) => setNote(e.target.value)} aria-describedby="invite-note-count" />
            <span id="invite-note-count" className="mt-1 block text-right text-xs text-slate-500">{note.length}/60</span>
          </div>
          {error && <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</p>}
          <div className="flex justify-end gap-2">
            <button type="button" onClick={onClose} disabled={busy} className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hủy</button>
            <button type="submit" disabled={busy} className="btn btn-sm btn-primary disabled:opacity-60">{busy ? "Đang tạo…" : "Tạo lời mời"}</button>
          </div>
        </form>
      ) : (
        <div className="space-y-4">
          <CopyField id="invite-link" label="Liên kết mời" value={inviteLink(created.code)} />
          <CopyField id="invite-code-out" label="Mã mời" value={format(created.code)} mono />
          <p className="text-sm text-slate-600">
            Dùng được <strong>một lần</strong>, hết hạn {formatDate(created.expiresAt)}. Người được mời mở liên kết, hoặc nhập mã ở
            màn hình "Bắt đầu" sau khi tạo tài khoản.
          </p>
          <div className="flex flex-wrap justify-end gap-2">
            {typeof navigator !== "undefined" && navigator.share && (
              <button type="button" onClick={share} className="btn btn-sm inline-flex items-center gap-1 border border-slate-300 bg-white hover:bg-slate-50">
                <Share2 className="h-4 w-4" aria-hidden="true" /> Chia sẻ…
              </button>
            )}
            <button type="button" onClick={onClose} className="btn btn-sm btn-primary">Xong</button>
          </div>
        </div>
      )}
    </Modal>
  );
}
