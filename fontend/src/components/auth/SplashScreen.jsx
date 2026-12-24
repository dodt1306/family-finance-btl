import { useEffect, useState } from "react";
import { Wallet } from "lucide-react";

/**
 * 010 FR-018: màn hình chờ khi mở ứng dụng lúc đã đăng nhập (không nháy qua màn hình đăng nhập).
 * Quá 10 giây hoặc lỗi kết nối → nút "Thử lại".
 */
export default function SplashScreen({ error, onRetry }) {
  const [slow, setSlow] = useState(false);
  useEffect(() => {
    const t = setTimeout(() => setSlow(true), 10000);
    return () => clearTimeout(t);
  }, []);
  const stuck = Boolean(error) || slow;
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-slate-100 px-4" role="status" aria-live="polite">
      <div className="flex h-16 w-16 items-center justify-center rounded-2xl bg-indigo-600 text-white shadow-lg">
        <Wallet className="h-8 w-8" aria-hidden="true" />
      </div>
      <h1 className="mt-4 text-xl font-bold text-slate-800">Family Finance</h1>
      {!stuck && (
        <div className="mt-6 flex items-center gap-2 text-sm text-slate-500">
          <span className="h-4 w-4 animate-spin rounded-full border-2 border-slate-300 border-t-indigo-600" aria-hidden="true" />
          Đang tải…
        </div>
      )}
      {stuck && (
        <div className="mt-6 max-w-sm text-center">
          <p className="text-sm text-slate-600">
            {error ? "Không kết nối được máy chủ, kiểm tra mạng rồi thử lại." : "Đang tải lâu hơn bình thường."}
          </p>
          <button type="button" onClick={onRetry || (() => window.location.reload())} className="btn btn-sm btn-primary mt-3">
            Thử lại
          </button>
        </div>
      )}
    </div>
  );
}
