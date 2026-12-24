import { useState } from "react";
import { Users } from "lucide-react";
import { ActionMenu, ConfirmDialog, StatusBadge } from "@/components/manage";
import { useToast } from "@/contexts/ToastContext";
import { formatDate } from "@/utils/text";

/**
 * 010 contracts/ui-flows.md §5 (US3, US4): danh sách thành viên. Quản trị: đổi vai trò, xóa (FR-028, FR-029);
 * dòng của chính mình (Quản trị): "Thôi làm Quản trị". Lỗi hiện ngay trong hộp xác nhận.
 */
export default function MemberList({ members, isAdmin, familyName, onChangeRole, onRemove, headerAction }) {
  const toast = useToast();
  const [confirm, setConfirm] = useState(null); // { kind: "remove" | "role", member, role }

  const name = (m) => m.displayName || m.username;

  const itemsFor = (m) => {
    if (!isAdmin) return [];
    if (m.isMe) {
      return m.role === "ADMIN" ? [{ label: "Thôi làm Quản trị", onClick: () => setConfirm({ kind: "role", member: m, role: "MEMBER" }) }] : [];
    }
    return [
      m.role === "ADMIN"
        ? { label: "Đặt làm Thành viên", onClick: () => setConfirm({ kind: "role", member: m, role: "MEMBER" }) }
        : { label: "Đặt làm Quản trị", onClick: () => setConfirm({ kind: "role", member: m, role: "ADMIN" }) },
      { label: "Xóa khỏi gia đình", danger: true, onClick: () => setConfirm({ kind: "remove", member: m }) },
    ];
  };

  const dialog = (() => {
    if (!confirm) return null;
    const n = name(confirm.member);
    if (confirm.kind === "remove") {
      return {
        title: `Xóa ${n} khỏi gia đình?`,
        description: `${n} sẽ không xem được dữ liệu của ${familyName} nữa, kể cả trên thiết bị đang mở. Giao dịch, đơn hàng họ đã nhập vẫn ở lại gia đình. Muốn quay lại, họ cần lời mời mới.`,
        confirmLabel: "Xóa khỏi gia đình",
        tone: "danger",
        run: async () => {
          await onRemove(confirm.member.userId);
          toast.success(`Đã xóa ${n} khỏi gia đình`);
        },
      };
    }
    const toAdmin = confirm.role === "ADMIN";
    const self = confirm.member.isMe;
    return {
      title: self ? "Thôi làm Quản trị?" : toAdmin ? `Đặt ${n} làm Quản trị?` : `Đặt ${n} làm Thành viên?`,
      description: self
        ? "Bạn sẽ không còn mời, xóa thành viên hay đổi tên gia đình được nữa."
        : toAdmin
          ? `${n} sẽ mời, xóa thành viên, đổi vai trò và đổi tên gia đình được.`
          : `${n} sẽ không còn các quyền quản lý gia đình.`,
      confirmLabel: "Xác nhận",
      tone: "neutral",
      run: async () => {
        await onChangeRole(confirm.member.userId, confirm.role);
        toast.success("Đã đổi vai trò");
      },
    };
  })();

  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="members-title">
      <header className="flex flex-wrap items-center gap-2 border-b border-slate-100 px-4 py-3">
        <Users className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 id="members-title" className="font-semibold text-slate-800">Thành viên</h3>
        <div className="ml-auto">{headerAction}</div>
      </header>
      <ul className="divide-y divide-slate-100">
        {members.map((m) => {
          const items = itemsFor(m);
          return (
            <li key={m.userId} className="flex items-center gap-3 px-4 py-3">
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-orange-400 to-orange-600 text-sm font-bold text-white" aria-hidden="true">
                {name(m).charAt(0).toUpperCase()}
              </div>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="truncate font-medium text-slate-800">{name(m)}</span>
                  <StatusBadge status={m.role} />
                  {m.isMe && <span className="rounded-full bg-orange-50 px-2 py-0.5 text-[11px] font-medium text-orange-700">Bạn</span>}
                </div>
                <p className="mt-0.5 truncate text-xs text-slate-500">
                  @{m.username}{m.email ? ` · ${m.email}` : ""}{m.joinedAt ? ` · tham gia ${formatDate(m.joinedAt)}` : ""}
                </p>
              </div>
              {items.length > 0 && <ActionMenu label={`Thao tác với ${name(m)}`} items={items} />}
            </li>
          );
        })}
      </ul>
      <ConfirmDialog
        open={Boolean(dialog)}
        title={dialog?.title}
        description={dialog?.description}
        confirmLabel={dialog?.confirmLabel}
        tone={dialog?.tone}
        onCancel={() => setConfirm(null)}
        onConfirm={async () => {
          await dialog.run();
          setConfirm(null);
        }}
      />
    </section>
  );
}
