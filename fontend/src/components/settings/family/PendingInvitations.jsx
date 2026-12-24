import { useState } from "react";
import { MailPlus } from "lucide-react";
import { ActionMenu, ConfirmDialog, StatusBadge } from "@/components/manage";
import { useToast } from "@/contexts/ToastContext";
import { format, inviteLink } from "@/utils/invitationCode";
import { formatDate } from "@/utils/text";

const ROLE_LABEL = { ADMIN: "Quản trị", MEMBER: "Thành viên" };

/** 010 contracts/ui-flows.md §5 (FR-021): lời mời đang chờ, chỉ Quản trị thấy. */
export default function PendingInvitations({ invitations, onRevoke }) {
  const toast = useToast();
  const [revoking, setRevoking] = useState(null);

  const copy = async (text) => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success("Đã sao chép");
    } catch {
      toast.info(text);
    }
  };

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="pending-inv-title">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <MailPlus className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 id="pending-inv-title" className="font-semibold text-slate-800">Lời mời đang chờ</h3>
        <span className="ml-auto text-xs text-slate-500">{invitations.length}/20</span>
      </header>
      {invitations.length === 0 ? (
        <p className="px-4 py-6 text-center text-sm text-slate-500">Chưa có lời mời nào đang chờ.</p>
      ) : (
        <ul className="divide-y divide-slate-100">
          {invitations.map((inv) => (
            <li key={inv.id} className="flex items-center gap-3 px-4 py-3">
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="truncate font-medium text-slate-800">{inv.note || "Không ghi chú"}</span>
                  <StatusBadge status={inv.role} text={ROLE_LABEL[inv.role]} />
                </div>
                <p className="mt-0.5 text-xs text-slate-500">
                  <span className="font-mono tracking-wider">{format(inv.code)}</span>
                  {" · "}hết hạn {formatDate(inv.expiresAt)}
                  {inv.createdBy ? ` · bởi ${inv.createdBy.displayName || inv.createdBy.username}` : ""}
                </p>
              </div>
              <ActionMenu
                label={`Thao tác với lời mời ${inv.note || format(inv.code)}`}
                items={[
                  { label: "Sao chép liên kết", onClick: () => copy(inviteLink(inv.code)) },
                  { label: "Sao chép mã", onClick: () => copy(format(inv.code)) },
                  { label: "Thu hồi", danger: true, onClick: () => setRevoking(inv) },
                ]}
              />
            </li>
          ))}
        </ul>
      )}
      <ConfirmDialog
        open={Boolean(revoking)}
        title="Thu hồi lời mời?"
        description={`Thu hồi lời mời "${revoking?.note || format(revoking?.code)}"? Liên kết và mã sẽ không dùng được nữa.`}
        confirmLabel="Thu hồi"
        onCancel={() => setRevoking(null)}
        onConfirm={async () => {
          await onRevoke(revoking.id);
          setRevoking(null);
          toast.success("Đã thu hồi lời mời");
        }}
      />
    </section>
  );
}
