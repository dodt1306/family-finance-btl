import { ConfirmDialog } from "@/components/manage";

/**
 * 009 FR-005: nhắc phạm vi quyền trước khi sang màn hình đồng ý của Google, cả khi liên kết mới lẫn kết nối lại.
 * email: hộp thư của thẻ khi kết nối lại (để nhắc chọn đúng tài khoản).
 */
export default function ConnectConfirmDialog({ open, reconnectEmail, onCancel, onConfirm }) {
  return (
    <ConfirmDialog
      open={open}
      tone="info"
      title={reconnectEmail ? "Kết nối lại Gmail" : "Liên kết Gmail"}
      confirmLabel="Tiếp tục với Google"
      onCancel={onCancel}
      onConfirm={onConfirm}
      description={
        <div className="space-y-3">
          {reconnectEmail && (
            <p>
              Hãy chọn đúng tài khoản <span className="font-semibold text-slate-800">{reconnectEmail}</span> trên Google.
            </p>
          )}
          <p>Ứng dụng sẽ xin quyền <span className="font-semibold">chỉ đọc</span> hộp thư:</p>
          <ul className="list-disc space-y-1 pl-5">
            <li>Chỉ xử lý email "đã giao hàng thành công" của Shopee.</li>
            <li>Không gửi, xóa hay sửa email nào.</li>
            <li>Hủy liên kết bất cứ lúc nào trong Cài đặt.</li>
          </ul>
          <p className="rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800">
            Google có thể hiện cảnh báo "ứng dụng chưa được xác minh". Chọn "Nâng cao" → "Tiếp tục" để đi tiếp.
          </p>
        </div>
      }
    />
  );
}
