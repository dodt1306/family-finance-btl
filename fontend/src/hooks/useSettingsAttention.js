import { useCallback, useEffect, useState } from "react";
import { gmailApi } from "@/api/api";

const POLL_MS = 60_000;

/**
 * 009 R12: số việc cần người dùng xử lý trong Cài đặt (dấu cảnh báo trên menu, FR-003).
 * Hỏi overview khi mở app, mỗi 60 giây và khi cửa sổ được focus lại. Lỗi thì giữ giá trị cũ.
 */
export default function useSettingsAttention() {
  const [total, setTotal] = useState(0);

  const refresh = useCallback(async () => {
    try {
      const o = await gmailApi.overview();
      setTotal(Number(o?.actionRequired?.total) || 0);
    } catch {
      /* giữ giá trị cũ */
    }
  }, []);

  useEffect(() => {
    refresh();
    const timer = setInterval(refresh, POLL_MS);
    window.addEventListener("focus", refresh);
    return () => {
      clearInterval(timer);
      window.removeEventListener("focus", refresh);
    };
  }, [refresh]);

  return { total, refresh };
}
