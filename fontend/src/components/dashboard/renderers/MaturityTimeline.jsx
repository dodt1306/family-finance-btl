import { INK, getPalette } from "@/constants/chartPalettes";
import { formatPeriod } from "@/constants/chartCatalog";
import { formatValue } from "@/utils/money";

/**
 * Lịch đáo hạn sổ tiết kiệm (FR-010 mục 19, US3 #2–3): mỗi sổ là một mốc theo tháng đáo hạn, nhãn "Sắp đáo hạn"
 * (≤ 30 ngày) / "Đã đáo hạn" (chữ + màu, không chỉ màu), khối riêng "Chưa đủ thông tin".
 */
export default function MaturityTimeline({ maturity, palette, hide, onDrill }) {
  const pal = getPalette(palette);
  const items = [...(maturity.items || [])].sort((a, b) => String(a.maturityDate).localeCompare(String(b.maturityDate)));
  const byMonth = items.reduce((m, it) => {
    (m[it.month] = m[it.month] || []).push(it);
    return m;
  }, {});
  const badge = (it) => {
    if (it.matured || it.maturityStatus === "MATURED") return { text: "Đã đáo hạn", color: pal.negative };
    if (it.maturityStatus === "DUE_SOON") return { text: `Sắp đáo hạn · ${it.daysToMaturity ?? "?"} ngày`, color: pal.warning };
    return null;
  };
  return (
    <div className="h-full space-y-3 overflow-auto pr-1">
      {Object.keys(byMonth).length === 0 && maturity.incomplete?.length === 0 && (
        <p className="text-sm" style={{ color: INK.muted }}>Không có sổ nào đáo hạn trong 24 tháng tới.</p>
      )}
      {Object.entries(byMonth).map(([month, list]) => (
        <section key={month}>
          <h4 className="text-xs font-semibold" style={{ color: INK.secondary }}>{formatPeriod(month)}</h4>
          <ul className="mt-1 space-y-1">
            {list.map((it) => {
              const b = badge(it);
              return (
                <li key={it.id}>
                  <button type="button" onClick={() => onDrill && onDrill({ group: String(it.id) })}
                    className="flex w-full items-center gap-2 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-left text-xs hover:bg-slate-50">
                    <span aria-hidden="true" className="h-2 w-2 shrink-0 rounded-full" style={{ background: b ? b.color : pal.colors[0] }} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate font-medium" style={{ color: INK.primary }}>{it.name}</span>
                      <span style={{ color: INK.muted }}>
                        {it.maturityDate} · {it.bank || "—"} · lãi dự kiến {formatValue(it.expectedInterest, "VND", { hide, short: true })}
                      </span>
                    </span>
                    <span className="text-right">
                      <span className="block font-semibold tabular-nums" style={{ color: INK.primary }}>
                        {formatValue(it.balance, "VND", { hide, short: true })}
                      </span>
                      {b && <span className="block text-[10px] font-semibold" style={{ color: b.color }}>{b.text}</span>}
                    </span>
                  </button>
                </li>
              );
            })}
          </ul>
        </section>
      ))}
      {maturity.incomplete?.length > 0 && (
        <section>
          <h4 className="text-xs font-semibold" style={{ color: INK.secondary }}>Chưa đủ thông tin (thiếu ngày gửi / kỳ hạn / lãi suất)</h4>
          <ul className="mt-1 space-y-1">
            {maturity.incomplete.map((it) => (
              <li key={it.id} className="flex items-center justify-between rounded-lg border border-dashed border-slate-300 px-2.5 py-1.5 text-xs">
                <span>{it.name}</span>
                <span className="tabular-nums">{formatValue(it.balance, "VND", { hide, short: true })}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
