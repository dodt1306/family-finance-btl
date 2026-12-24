import { INK, getPalette } from "@/constants/chartPalettes";
import { formatValue } from "@/utils/money";

/**
 * Danh sách thanh tiến độ: mục tiêu quỹ (US4 #2: "75%, còn thiếu 5.000.000") hoặc tiến độ trả nợ (FR-010 mục 26).
 * Trạng thái (quỹ âm, khóa, quá hạn) hiện bằng chữ, không chỉ bằng màu.
 */
export default function ProgressList({ progress, palette, hide, onDrill }) {
  const pal = getPalette(palette);
  const rows = progress.rows || [];
  if (!rows.length) {
    return (
      <p className="text-sm" style={{ color: INK.muted }}>
        {progress.mode === "fund" ? "Chưa có quỹ nào đặt mục tiêu." : "Chưa có khoản vay nào."}
      </p>
    );
  }
  return (
    <ul className="h-full space-y-2.5 overflow-auto pr-1">
      {rows.map((r) => {
        const pct = r.pct === null || r.pct === undefined ? null : Math.max(0, Math.min(100, r.pct));
        const warn = r.value < 0 || (r.note && r.note.startsWith("Quá hạn"));
        return (
          <li key={r.key}>
            <button type="button" onClick={() => onDrill && onDrill({ group: String(r.id) })}
              className="w-full text-left">
              <div className="flex items-baseline justify-between gap-2 text-xs">
                <span className="truncate font-medium" style={{ color: INK.primary }}>{r.label}</span>
                <span className="shrink-0 tabular-nums font-semibold" style={{ color: INK.primary }}>
                  {pct === null ? "—" : `${pct.toFixed(0)}%`}
                </span>
              </div>
              <div className="mt-1 h-2 overflow-hidden rounded-full" style={{ background: "#f0efec" }}
                role="progressbar" aria-valuenow={pct ?? 0} aria-valuemin={0} aria-valuemax={100} aria-label={r.label}>
                <div className="h-full rounded-full" style={{ width: `${pct ?? 0}%`, background: warn ? pal.negative : pal.colors[0] }} />
              </div>
              <div className="mt-0.5 flex justify-between text-[11px]" style={{ color: INK.muted }}>
                {progress.mode === "fund" ? (
                  <>
                    <span>{formatValue(r.value, "VND", { hide, short: true })} / {formatValue(r.target, "VND", { hide, short: true })}</span>
                    <span>{r.missing > 0 ? `Còn thiếu ${formatValue(r.missing, "VND", { hide })}` : "Đã đạt mục tiêu"}</span>
                  </>
                ) : (
                  <>
                    <span>Đã trả {formatValue(r.value, "VND", { hide, short: true })} / {formatValue(r.target, "VND", { hide, short: true })}</span>
                    <span>Còn nợ {formatValue(r.remaining, "VND", { hide, short: true })}</span>
                  </>
                )}
              </div>
              {r.note && <div className="text-[11px] font-semibold" style={{ color: warn ? pal.negative : INK.secondary }}>{r.note}</div>}
            </button>
          </li>
        );
      })}
    </ul>
  );
}
