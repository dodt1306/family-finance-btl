import { INK } from "@/constants/chartPalettes";

/** Ô ghi chú văn bản của gia đình (FR-010 mục 31). Sửa trong chế độ tùy chỉnh; tối đa 2.000 ký tự. */
export default function NoteWidget({ text, editing, onChange }) {
  if (editing) {
    return (
      <div className="flex h-full flex-col">
        <textarea value={text || ""} maxLength={2000} onChange={(e) => onChange(e.target.value)}
          aria-label="Nội dung ghi chú" placeholder="Ví dụ: Mục tiêu năm nay: tiết kiệm 20% thu nhập…"
          className="h-full w-full flex-1 resize-none rounded-lg border border-slate-300 p-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500" />
        <span className="mt-1 text-right text-[10px]" style={{ color: INK.muted }}>{(text || "").length}/2000</span>
      </div>
    );
  }
  return (
    <div className="h-full overflow-auto whitespace-pre-wrap text-sm" style={{ color: text ? INK.primary : INK.muted }}>
      {text || "Ghi chú trống. Vào \"Tùy chỉnh\" để viết."}
    </div>
  );
}
