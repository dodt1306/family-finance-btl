import { createContext, useCallback, useContext, useMemo, useRef, useState } from "react";

/**
 * Thông báo nhất thời (thành công / lỗi / thông tin) ở góc dưới bên trái; trên điện thoại ở đáy màn hình.
 * - success, info: tự tắt (mặc định 4 giây; có nút hành động như "Hoàn tác" thì 8 giây).
 * - error: giữ tới khi người dùng bấm ✕.
 */
const ToastContext = createContext(null);

const STYLE = {
  success: { box: "bg-emerald-600 text-white", icon: "✓" },
  error: { box: "bg-rose-600 text-white", icon: "⚠" },
  info: { box: "bg-slate-800 text-white", icon: "ℹ" },
  warning: { box: "bg-amber-500 text-white", icon: "!" },
};

/** Cung cấp thông báo nổi cho toàn ứng dụng. */
export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([]);
  const timers = useRef({});
  const seq = useRef(0);

  const dismiss = useCallback((id) => {
    clearTimeout(timers.current[id]);
    delete timers.current[id];
    setToasts((list) => list.filter((t) => t.id !== id));
  }, []);

  const show = useCallback(({ type = "info", message, action, duration }) => {
    if (!message) return null;
    seq.current += 1;
    const id = seq.current;
    setToasts((list) => [...list.slice(-3), { id, type, message, action }]);
    const ms = duration ?? (type === "error" ? 0 : action ? 8000 : 4000);
    if (ms > 0) timers.current[id] = setTimeout(() => dismiss(id), ms);
    return id;
  }, [dismiss]);

  const api = useMemo(() => ({
    show,
    dismiss,
    success: (message, opts) => show({ ...opts, type: "success", message }),
    error: (message, opts) => show({ ...opts, type: "error", message }),
    info: (message, opts) => show({ ...opts, type: "info", message }),
    warning: (message, opts) => show({ ...opts, type: "warning", message, duration: opts?.duration ?? 8000 }),
  }), [show, dismiss]);

  return (
    <ToastContext.Provider value={api}>
      {children}
      <div
        aria-live="polite"
        className="fixed z-[60] bottom-3 inset-x-3 sm:inset-x-auto sm:left-4 sm:bottom-4 sm:w-96 flex flex-col gap-2 pointer-events-none"
      >
        {toasts.map((t) => {
          const st = STYLE[t.type] || STYLE.info;
          return (
            <div
              key={t.id}
              role={t.type === "error" ? "alert" : "status"}
              className={`pointer-events-auto rounded-xl shadow-lg px-3 py-2.5 text-sm flex items-start gap-2 ${st.box}`}
            >
              <span aria-hidden="true" className="font-bold leading-5">{st.icon}</span>
              <span className="flex-1 leading-5">{t.message}</span>
              {t.action && (
                <button
                  type="button"
                  onClick={() => { dismiss(t.id); t.action.onClick(); }}
                  className="font-semibold underline underline-offset-2 hover:opacity-80 shrink-0"
                >
                  {t.action.label}
                </button>
              )}
              <button type="button" onClick={() => dismiss(t.id)} className="opacity-70 hover:opacity-100 shrink-0" aria-label="Đóng">✕</button>
            </div>
          );
        })}
      </div>
    </ToastContext.Provider>
  );
}

/** Không có provider (ví dụ trong test) thì trả bản rỗng để không làm hỏng trang. */
const NOOP = { show: () => null, dismiss: () => {}, success: () => null, error: () => null, info: () => null, warning: () => null };

/** Hook hiện thông báo nổi. */
export function useToast() {
  return useContext(ToastContext) || NOOP;
}
