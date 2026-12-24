import { useState } from "react";
import { ArrowDown, ArrowUp, Star, Trash2 } from "lucide-react";
import Modal from "@/components/Modal";
import { TEMPLATES, newPage } from "@/constants/dashboardTemplates";

const MAX_PAGES = 10;

/**
 * 008 FR-019–FR-020: quản lý trang dashboard — thêm (trống / từ 4 mẫu), đổi tên (1–40 ký tự), sắp xếp, xóa (xác nhận),
 * chọn trang mở mặc định. Thay đổi đi vào bản nháp; bấm Lưu trên thanh công cụ để lưu cho cả gia đình.
 */
export default function PageManagerModal({ config, onApply, onClose }) {
  const [pages, setPages] = useState(() => JSON.parse(JSON.stringify(config.pages)));
  const [defaultPageId, setDefault] = useState(config.defaultPageId);
  const [name, setName] = useState("");
  const [template, setTemplate] = useState("");
  const invalid = pages.some((p) => !p.name.trim() || p.name.length > 40);

  const add = () => {
    const n = name.trim() || (template ? TEMPLATES.find((t) => t.key === template)?.name : "Trang mới");
    setPages((ps) => [...ps, newPage(n.slice(0, 40), template || null)]);
    setName("");
  };
  const move = (i, d) => setPages((ps) => {
    const next = [...ps];
    const j = i + d;
    if (j < 0 || j >= next.length) return ps;
    [next[i], next[j]] = [next[j], next[i]];
    return next;
  });
  const remove = (p) => {
    if (pages.length <= 1) return;
    if (!window.confirm(`Xóa trang "${p.name}" cùng ${p.widgets.length} biểu đồ? Bạn vẫn lấy lại được qua Lịch sử sau khi lưu.`)) return;
    setPages((ps) => ps.filter((x) => x.id !== p.id));
    if (defaultPageId === p.id) setDefault(pages.find((x) => x.id !== p.id)?.id);
  };

  return (
    <Modal open title="Quản lý trang" subtitle="Thay đổi chỉ áp dụng sau khi bấm Lưu trên thanh công cụ." onClose={onClose} maxWidth="sm:max-w-lg">
      <div className="space-y-4">
        <ul className="space-y-2">
          {pages.map((p, i) => (
            <li key={p.id} className="flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-2 py-1.5">
              <input value={p.name} maxLength={40} aria-label="Tên trang"
                onChange={(e) => setPages((ps) => ps.map((x) => (x.id === p.id ? { ...x, name: e.target.value } : x)))}
                className={`min-w-0 flex-1 rounded border px-2 py-1 text-sm ${p.name.trim() ? "border-slate-300" : "border-rose-400"}`} />
              <span className="text-xs text-slate-400">{p.widgets.length} ô</span>
              <button type="button" onClick={() => setDefault(p.id)} aria-pressed={defaultPageId === p.id}
                title="Đặt làm trang mở mặc định" className={`rounded p-1 ${defaultPageId === p.id ? "text-amber-500" : "text-slate-300 hover:text-slate-500"}`}>
                <Star className="h-4 w-4" fill={defaultPageId === p.id ? "currentColor" : "none"} />
                <span className="sr-only">Trang mặc định</span>
              </button>
              <button type="button" onClick={() => move(i, -1)} disabled={i === 0} aria-label="Lên" className="rounded p-1 text-slate-500 disabled:opacity-30"><ArrowUp className="h-4 w-4" /></button>
              <button type="button" onClick={() => move(i, 1)} disabled={i === pages.length - 1} aria-label="Xuống" className="rounded p-1 text-slate-500 disabled:opacity-30"><ArrowDown className="h-4 w-4" /></button>
              <button type="button" onClick={() => remove(p)} disabled={pages.length <= 1} aria-label="Xóa trang" className="rounded p-1 text-rose-600 disabled:opacity-30"><Trash2 className="h-4 w-4" /></button>
            </li>
          ))}
        </ul>
        <div className="space-y-2 rounded-lg border border-dashed border-slate-300 p-3">
          <p className="text-xs font-semibold text-slate-600">Thêm trang</p>
          <input value={name} maxLength={40} onChange={(e) => setName(e.target.value)} placeholder="Tên trang"
            aria-label="Tên trang mới" className="w-full rounded border border-slate-300 px-2 py-1.5 text-sm" />
          <select value={template} onChange={(e) => setTemplate(e.target.value)} aria-label="Bắt đầu từ"
            className="w-full rounded border border-slate-300 bg-white px-2 py-1.5 text-sm">
            <option value="">Trang trống</option>
            {TEMPLATES.map((t) => <option key={t.key} value={t.key}>Mẫu "{t.name}" — {t.description}</option>)}
          </select>
          <button type="button" onClick={add} disabled={pages.length >= MAX_PAGES}
            className="rounded-lg bg-slate-800 px-3 py-1.5 text-sm text-white disabled:opacity-40">Thêm trang</button>
          {pages.length >= MAX_PAGES && <p className="text-xs text-rose-600">Tối đa {MAX_PAGES} trang.</p>}
        </div>
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onClose} className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm">Hủy</button>
          <button type="button" disabled={invalid} onClick={() => onApply(pages, defaultPageId)}
            className="rounded-lg bg-indigo-600 px-3 py-1.5 text-sm font-medium text-white disabled:opacity-50">Áp dụng</button>
        </div>
      </div>
    </Modal>
  );
}
