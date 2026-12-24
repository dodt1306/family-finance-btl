import { useEffect, useState } from "react";
import { ledgerApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";

/**
 * Đối soát sổ cái (US5 AS3, FR-021): số dư đang lưu của từng tài khoản so với tổng sổ cái.
 * Kỳ vọng mọi chênh lệch = 0; dòng lệch được tô đỏ.
 */
export default function ReconciliationPanel() {
  const [rows, setRows] = useState([]);
  const [debts, setDebts] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [checkedAt, setCheckedAt] = useState(null);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const [data, debtData] = await Promise.all([ledgerApi.reconciliation(), ledgerApi.liabilityReconciliation()]);
      setRows(Array.isArray(data) ? data : []);
      setDebts(Array.isArray(debtData) ? debtData : []);
      setCheckedAt(new Date());
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(); }, []);

  const mismatched = rows.filter((r) => r.diff !== 0);
  const mismatchedDebts = debts.filter((d) => d.diff !== 0);

  return (
    <div className="max-w-3xl mx-auto p-4 sm:p-6 space-y-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-slate-800">Đối soát sổ cái</h2>
          <p className="text-sm text-slate-500">
            So sánh số dư đang hiển thị của từng tài khoản với tổng các bút toán trong sổ cái.
          </p>
        </div>
        <button type="button" onClick={load} disabled={loading} className="btn border border-slate-300 hover:bg-slate-50 disabled:opacity-50">
          {loading ? "Đang kiểm tra…" : "Kiểm tra lại"}
        </button>
      </div>

      {error && <p role="alert" className="text-sm text-rose-600">{error}</p>}

      {!error && checkedAt && (
        <div className={`rounded-lg px-3 py-2 text-sm ${mismatched.length || mismatchedDebts.length ? "bg-rose-50 text-rose-700" : "bg-emerald-50 text-emerald-700"}`}>
          {mismatched.length
            ? `${mismatched.length} tài khoản lệch so với sổ cái.`
            : "Mọi tài khoản khớp với sổ cái."}
          {mismatchedDebts.length
            ? ` ${mismatchedDebts.length} khoản nợ lệch so với lịch sử.`
            : " Mọi khoản nợ khớp với lịch sử."}
          <span className="text-xs text-slate-500 ml-2">({checkedAt.toLocaleString("vi-VN")})</span>
        </div>
      )}

      <div className="bg-white rounded-xl border border-slate-200 overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="text-left text-slate-500 border-b">
              <th className="py-2 px-3 font-medium">Tài khoản</th>
              <th className="py-2 px-3 font-medium text-right">Số dư lưu</th>
              <th className="py-2 px-3 font-medium text-right">Theo sổ cái</th>
              <th className="py-2 px-3 font-medium text-right">Chênh lệch</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.accountId} className={`border-b border-slate-100 ${r.diff !== 0 ? "bg-rose-50" : ""}`}>
                <td className="py-2 px-3 text-slate-700">{r.accountName}</td>
                <td className="py-2 px-3 text-right">{formatVND(r.cachedBalance)}</td>
                <td className="py-2 px-3 text-right">{formatVND(r.ledgerBalance)}</td>
                <td className={`py-2 px-3 text-right font-semibold ${r.diff !== 0 ? "text-rose-700" : "text-slate-400"}`}>
                  {formatVND(r.diff)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <h3 className="text-sm font-semibold text-slate-700 pt-2">Khoản nợ</h3>
      <div className="bg-white rounded-xl border border-slate-200 overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="text-left text-slate-500 border-b">
              <th className="py-2 px-3 font-medium">Khoản nợ</th>
              <th className="py-2 px-3 font-medium text-right">Còn lại (lưu)</th>
              <th className="py-2 px-3 font-medium text-right">Theo lịch sử</th>
              <th className="py-2 px-3 font-medium text-right">Chênh lệch</th>
            </tr>
          </thead>
          <tbody>
            {debts.map((d) => (
              <tr key={d.liabilityId} className={`border-b border-slate-100 ${d.diff !== 0 ? "bg-rose-50" : ""}`}>
                <td className="py-2 px-3 text-slate-700">{d.name}</td>
                <td className="py-2 px-3 text-right">{formatVND(d.cachedRemaining)}</td>
                <td className="py-2 px-3 text-right">{formatVND(d.ledgerRemaining)}</td>
                <td className={`py-2 px-3 text-right font-semibold ${d.diff !== 0 ? "text-rose-700" : "text-slate-400"}`}>
                  {formatVND(d.diff)}
                </td>
              </tr>
            ))}
            {debts.length === 0 && (
              <tr><td colSpan={4} className="py-2 px-3 text-slate-400">Chưa có khoản nợ nào.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
