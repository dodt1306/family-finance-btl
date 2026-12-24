import { formatVND } from "@/utils/money";

/** Ngày ISO sang dd/mm. */
const dayLabel = (d) => (d ? d.slice(8, 10) + "/" + d.slice(5, 7) : "");

/**
 * Dòng gợi ý cố định đang chờ trong khu "Cố định" của tháng (spec 005 FR-021), một dòng giống giao dịch phát
 * sinh: ✓ ở đầu dòng = đồng ý ngay; bấm vào dòng = sửa rồi đồng ý. Chữ nghiêng, nền vàng nhạt, không cộng vào tổng.
 */
export default function PendingSuggestionRow({
  suggestion: s,
  sign = "-",
  amountCls = "text-slate-600",
  describeTarget,
  busy = false,
  onAccept,
  onEdit,
}) {
  const target = describeTarget?.(s);
  const title = [s.name, `ngày ${dayLabel(s.suggestedDate)}`, target, s.note !== s.name && s.note]
    .filter(Boolean).join(" · ");
  return (
    <div
      className="flex items-center py-1.5 -mx-1 px-1 rounded cursor-pointer bg-amber-50/70 hover:bg-amber-100 border border-dashed border-amber-200"
      onClick={() => !busy && onEdit?.(s)}
      title={`Gợi ý: ${title} — bấm để sửa rồi đồng ý`}
    >
      <button
        type="button"
        disabled={busy}
        onClick={(e) => { e.stopPropagation(); onAccept?.(s); }}
        aria-label={`Đồng ý gợi ý ${s.name}`}
        title="Đồng ý"
        className="h-5 w-5 shrink-0 rounded-full border border-amber-400 text-amber-600 text-[11px] leading-none flex items-center justify-center hover:bg-amber-500 hover:text-white disabled:opacity-40"
      >
        {busy ? "…" : "✓"}
      </button>
      <span className="text-slate-400 text-xs hidden sm:inline ml-1.5">{dayLabel(s.suggestedDate)}</span>
      <span className="text-slate-700 italic truncate text-sm ml-1.5 flex-1 min-w-0">
        {s.name}
        {target && <span className="text-[11px] not-italic text-slate-400 hidden md:inline ml-1.5">{target}</span>}
      </span>
      {s.needsTarget && <span className="text-[10px] text-rose-600 ml-1 shrink-0">chọn lại TK</span>}
      <span className={`italic text-sm ml-2 shrink-0 ${amountCls}`}>{sign}{formatVND(s.amount)}</span>
    </div>
  );
}
