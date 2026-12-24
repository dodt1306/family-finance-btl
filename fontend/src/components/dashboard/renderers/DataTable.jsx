import { formatPeriod } from "@/constants/chartCatalog";
import { INK } from "@/constants/chartPalettes";
import { formatValue } from "@/utils/money";

/**
 * Bảng số liệu (kiểu hiển thị "bảng" và nút "Xem dạng bảng" — dạng thay thế dễ tiếp cận cho mọi biểu đồ).
 * Theo thời gian: hàng = kỳ, cột = chuỗi, có hàng tổng (FLOW) . Hạng mục: hàng = hạng mục, có hàng tổng.
 */
export default function DataTable({ data, series, compare = [], hide, onDrill, flowTotals = true }) {
  const unit = series[0]?.unit || "VND";
  const fmt = (v) => formatValue(v, unit, { hide });
  const cols = [...series, ...compare];
  if (Array.isArray(data.periods)) {
    const totals = cols.map((s) => s.values.reduce((a, v) => a + (v === null || v === undefined ? 0 : Number(v)), 0));
    return (
      <div className="h-full overflow-auto">
        <table className="w-full text-xs">
          <thead className="sticky top-0 bg-white">
            <tr style={{ color: INK.secondary }}>
              <th className="px-2 py-1.5 text-left font-medium">Kỳ</th>
              {cols.map((s) => <th key={s.key} className="px-2 py-1.5 text-right font-medium">{s.label}</th>)}
            </tr>
          </thead>
          <tbody>
            {data.periods.map((p, i) => (
              <tr key={p} className={`border-t border-slate-100 ${onDrill ? "cursor-pointer hover:bg-slate-50" : ""}`}
                onClick={() => onDrill && onDrill({ period: p })}>
                <td className="px-2 py-1.5" style={{ color: INK.primary }}>{formatPeriod(p)}</td>
                {cols.map((s) => {
                  const v = s.values[i];
                  return (
                    <td key={s.key} className={`px-2 py-1.5 text-right tabular-nums ${v < 0 ? "text-rose-700" : ""}`}>{fmt(v)}</td>
                  );
                })}
              </tr>
            ))}
          </tbody>
          {flowTotals && unit === "VND" && (
            <tfoot>
              <tr className="border-t border-slate-300 font-semibold">
                <td className="px-2 py-1.5">Tổng</td>
                {totals.map((t, i) => <td key={cols[i].key} className="px-2 py-1.5 text-right tabular-nums">{fmt(t)}</td>)}
              </tr>
            </tfoot>
          )}
        </table>
      </div>
    );
  }
  const rows = series.map((s) => ({ key: s.key, group: s.group, label: s.label, value: Number(s.values[0] ?? 0) }));
  const sum = rows.reduce((a, r) => a + r.value, 0);
  return (
    <div className="h-full overflow-auto">
      <table className="w-full text-xs">
        <thead className="sticky top-0 bg-white">
          <tr style={{ color: INK.secondary }}>
            <th className="px-2 py-1.5 text-left font-medium">Mục</th>
            <th className="px-2 py-1.5 text-right font-medium">Giá trị</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.key} className={`border-t border-slate-100 ${onDrill ? "cursor-pointer hover:bg-slate-50" : ""}`}
              onClick={() => onDrill && onDrill({ group: r.group, key: r.key })}>
              <td className="px-2 py-1.5">{r.label}</td>
              <td className={`px-2 py-1.5 text-right tabular-nums ${r.value < 0 ? "text-rose-700" : ""}`}>{fmt(r.value)}</td>
            </tr>
          ))}
        </tbody>
        {unit === "VND" && rows.length > 1 && (
          <tfoot>
            <tr className="border-t border-slate-300 font-semibold">
              <td className="px-2 py-1.5">Tổng</td>
              <td className="px-2 py-1.5 text-right tabular-nums">{fmt(sum)}</td>
            </tr>
          </tfoot>
        )}
      </table>
    </div>
  );
}
