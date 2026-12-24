import { useState } from "react";
import { DoorOpen } from "lucide-react";
import { ConfirmDialog } from "@/components/manage";
import { useAuth } from "@/contexts/AuthContext";

/**
 * 010 contracts/ui-flows.md §5 (FR-030–FR-032): rời gia đình. Thành viên cuối của gia đình trống → gia đình bị xóa.
 * Lỗi FAMILY_LAST_ADMIN / FAMILY_LAST_MEMBER_HAS_DATA hiện trong hộp xác nhận.
 */
export default function LeaveFamilyButton({ family, onLeave }) {
  const { refresh, setAuthNotice } = useAuth();
  const [open, setOpen] = useState(false);
  const last = family?.memberCount === 1;

  return (
    <div className="rounded-2xl border border-rose-100 bg-white p-4 shadow-sm">
      <div className="flex flex-wrap items-center gap-3">
        <div className="min-w-0 flex-1">
          <h3 className="font-semibold text-slate-800">Rời gia đình</h3>
          <p className="text-sm text-slate-500">Bạn sẽ không xem được dữ liệu của gia đình này nữa.</p>
        </div>
        <button type="button" onClick={() => setOpen(true)}
          className="btn btn-sm inline-flex items-center gap-1.5 border border-rose-200 bg-rose-50 text-rose-700 hover:bg-rose-100">
          <DoorOpen className="h-4 w-4" aria-hidden="true" /> Rời gia đình
        </button>
      </div>
      <ConfirmDialog
        open={open}
        title={`Rời ${family?.name}?`}
        description={last
          ? `Bạn là thành viên cuối: gia đình ${family?.name} sẽ bị xóa vì không còn ai.`
          : `Bạn sẽ không xem được dữ liệu của ${family?.name} nữa. Muốn quay lại, bạn cần lời mời mới.`}
        confirmLabel="Rời gia đình"
        onCancel={() => setOpen(false)}
        onConfirm={async () => {
          const res = await onLeave();
          setOpen(false);
          await refresh().catch(() => {});
          setAuthNotice({
            type: "info",
            message: res?.familyDissolved ? `Gia đình ${family?.name} đã được xóa.` : `Bạn đã rời ${family?.name}.`,
          });
        }}
      />
    </div>
  );
}
