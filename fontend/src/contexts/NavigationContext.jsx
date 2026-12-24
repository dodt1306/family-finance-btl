import { createContext, useContext } from "react";

/**
 * Điều hướng giữa các trang của Dashboard (state currentPage) kèm tham số: navigate(page, params).
 *
 * Chặn rời trang khi còn thay đổi chưa lưu, setLeaveGuard nhận:
 * - null: không chặn;
 * - { message }: 009 research R20 — Dashboard hỏi bằng ConfirmDialog của ứng dụng, xác nhận mới điều hướng;
 * - hàm trả boolean (kiểu cũ của 008): gọi đồng bộ, false = ở lại.
 */
export const NavigationContext = createContext({
  navigate: () => {},
  setLeaveGuard: () => {},
});

/** Hook chuyển trang trong ứng dụng. */
export function useNavigation() {
  return useContext(NavigationContext);
}
