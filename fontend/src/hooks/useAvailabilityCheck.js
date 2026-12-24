import { useCallback, useEffect, useRef, useState } from "react";
import { authApi } from "@/api/api";

/**
 * 010 FR-002: kiểm tra tên đăng nhập / email đã có người dùng khi rời ô (chờ 400 ms).
 * state: idle | checking | available | taken | unknown (429, lỗi mạng hoặc sai định dạng → bỏ qua, server kiểm lại khi gửi).
 */
export default function useAvailabilityCheck(field) {
  const [state, setState] = useState("idle");
  const timer = useRef(null);
  const seq = useRef(0);

  useEffect(() => () => clearTimeout(timer.current), []);

  const reset = useCallback(() => {
    clearTimeout(timer.current);
    seq.current += 1;
    setState("idle");
  }, []);

  const check = useCallback((value) => {
    clearTimeout(timer.current);
    const v = String(value || "").trim();
    const my = ++seq.current;
    if (!v) {
      setState("idle");
      return;
    }
    setState("checking");
    timer.current = setTimeout(async () => {
      try {
        const res = await authApi.checkAvailability({ [field]: v });
        if (my !== seq.current) return;
        const key = field === "username" ? "usernameAvailable" : "emailAvailable";
        const ok = res?.[key];
        setState(ok === true ? "available" : ok === false ? "taken" : "unknown");
      } catch {
        if (my === seq.current) setState("unknown");
      }
    }, 400);
  }, [field]);

  return { state, check, reset };
}
