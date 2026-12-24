import { useEffect, useRef, useCallback } from "react";

/** Hộp thoại xác nhận trước khi xóa / hủy. */
export default function ConfirmDeleteModal({
  open,
  title = "Xoá giao dịch",
  description = "Bạn có chắc chắn muốn xoá giao dịch này? Hành động này không thể hoàn tác.",
  onCancel,
  onConfirm,
}) {
  const modalRef = useRef(null);

  const handleKeyDown = useCallback((e) => {
    if (e.key === "Escape") {
      onCancel();
    }
  }, [onCancel]);

  const handleBackdropClick = useCallback((e) => {
    if (modalRef.current && !modalRef.current.contains(e.target)) {
      onCancel();
    }
  }, [onCancel]);

  useEffect(() => {
    if (open) {
      document.addEventListener("keydown", handleKeyDown);
      return () => document.removeEventListener("keydown", handleKeyDown);
    }
  }, [open, handleKeyDown]);

  if (!open) return null;

  return (
    <div 
      className="fixed inset-0 bg-black/40 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={handleBackdropClick}
    >
      <div 
        ref={modalRef}
        className="bg-white w-full sm:w-[400px] sm:max-w-[90vw] rounded-t-2xl sm:rounded-xl p-5 shadow-xl safe-area-inset-bottom"
      >
        <h3 className="text-lg font-semibold mb-2">{title}</h3>
        <div className="text-sm text-gray-600 mb-4">{description}</div>

        <div className="flex flex-col-reverse sm:flex-row sm:justify-end gap-2">
          <button
            className="btn w-full sm:w-auto border border-slate-300 hover:bg-slate-50"
            onClick={onCancel}
          >
            Huỷ
          </button>
          <button
            className="btn w-full sm:w-auto bg-red-600 text-white hover:bg-red-700"
            onClick={onConfirm}
          >
           OK
          </button>
        </div>
      </div>
    </div>
  );
}
