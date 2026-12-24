import { Eye, EyeOff } from "lucide-react";

export const HIDE_AMOUNTS_KEY = "ff.dashboard.hideAmounts";

/** Đọc lựa chọn "Ẩn số tiền" của thiết bị này (FR-025). Không đồng bộ cho cả gia đình. */
export function readHideAmounts() {
  try {
    return localStorage.getItem(HIDE_AMOUNTS_KEY) === "1";
  } catch {
    return false;
  }
}

/** Lưu lựa chọn ẩn số tiền trên máy này. */
export function writeHideAmounts(value) {
  try {
    localStorage.setItem(HIDE_AMOUNTS_KEY, value ? "1" : "0");
  } catch {
    // Trình duyệt chặn lưu trữ: chỉ áp dụng trong phiên.
  }
}

/** Công tắc "Ẩn số tiền": số tiền hiện "•••", hình dạng biểu đồ giữ nguyên. */
export default function HideAmountsToggle({ hide, onChange }) {
  const Icon = hide ? EyeOff : Eye;
  return (
    <button type="button" onClick={() => { writeHideAmounts(!hide); onChange(!hide); }} aria-pressed={hide}
      title={hide ? "Hiện số tiền" : "Ẩn số tiền (chỉ trên thiết bị này)"}
      className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-sm ${hide ? "border-indigo-300 bg-indigo-50 text-indigo-700" : "border-slate-300 bg-white text-slate-700 hover:bg-slate-50"}`}>
      <Icon className="h-4 w-4" />
      <span className="hidden sm:inline">{hide ? "Đang ẩn số tiền" : "Ẩn số tiền"}</span>
    </button>
  );
}
