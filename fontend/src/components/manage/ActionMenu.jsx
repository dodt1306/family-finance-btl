import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { MoreVertical } from "lucide-react";

const MENU_WIDTH = 192; // w-48
const ITEM_HEIGHT = 36;
const GAP = 4;

/**
 * Menu thao tác "⋮" cho một dòng. items: [{ label, onClick, danger?, hidden? }].
 * Menu được vẽ qua portal với vị trí cố định nên không bị khung cha (overflow-hidden) cắt mất;
 * khi không đủ chỗ phía dưới thì mở lên trên.
 */
export default function ActionMenu({ items, label = "Thao tác" }) {
  const [open, setOpen] = useState(false);
  const [pos, setPos] = useState(null);
  const btnRef = useRef(null);
  const menuRef = useRef(null);
  const visible = items.filter((i) => !i.hidden);

  useLayoutEffect(() => {
    if (!open || !btnRef.current) return;
    const r = btnRef.current.getBoundingClientRect();
    const height = menuRef.current?.offsetHeight || visible.length * ITEM_HEIGHT + 8;
    const below = window.innerHeight - r.bottom;
    const up = below < height + GAP && r.top > below;
    const left = Math.max(8, Math.min(r.right - MENU_WIDTH, window.innerWidth - MENU_WIDTH - 8));
    setPos({ left, top: up ? Math.max(8, r.top - height - GAP) : r.bottom + GAP });
  }, [open, visible.length]);

  useEffect(() => {
    if (!open) return undefined;
    const inside = (t) => btnRef.current?.contains(t) || menuRef.current?.contains(t);
    const close = (e) => { if (!inside(e.target)) setOpen(false); };
    const esc = (e) => { if (e.key === "Escape") setOpen(false); };
    const dismiss = (e) => { if (!menuRef.current?.contains(e.target)) setOpen(false); };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", esc);
    window.addEventListener("scroll", dismiss, true);
    window.addEventListener("resize", dismiss);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", esc);
      window.removeEventListener("scroll", dismiss, true);
      window.removeEventListener("resize", dismiss);
    };
  }, [open]);

  // Không có thao tác: giữ chỗ bằng đúng nút ⋮ để số tiền các dòng vẫn thẳng cột.
  if (visible.length === 0) return <span className="w-7 shrink-0" aria-hidden="true" />;
  return (
    <div className="relative">
      <button ref={btnRef} type="button" aria-label={label} aria-haspopup="menu" aria-expanded={open}
        onClick={(e) => { e.stopPropagation(); setPos(null); setOpen((v) => !v); }}
        className="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-800">
        <MoreVertical className="h-4 w-4" aria-hidden="true" />
      </button>
      {open && createPortal(
        <div ref={menuRef} role="menu"
          style={{ position: "fixed", left: pos?.left ?? -9999, top: pos?.top ?? -9999, width: MENU_WIDTH }}
          className="z-[60] overflow-hidden rounded-xl border border-slate-200 bg-white py-1 shadow-lg">
          {visible.map((i) => (
            <button key={i.label} type="button" role="menuitem"
              onClick={(e) => { e.stopPropagation(); setOpen(false); i.onClick(); }}
              className={`block w-full px-3 py-2 text-left text-sm hover:bg-slate-50 ${i.danger ? "text-rose-600" : "text-slate-700"}`}>
              {i.label}
            </button>
          ))}
        </div>,
        document.body,
      )}
    </div>
  );
}
