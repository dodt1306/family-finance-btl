// 010 contracts/ui-flows.md §1: tham số khởi động ?invite= / ?reset=.
// Hàm đọc là hàm thuần (StrictMode gọi hàm khởi tạo state hai lần); xóa khỏi thanh địa chỉ bằng clearStartupParams
// trong useEffect. Giữ nguyên các tham số khác (ví dụ page=settings… của 009).

/** Đọc mã mời / mã đặt lại mật khẩu trên địa chỉ trang. */
export function readStartupParams() {
  try {
    const q = new URLSearchParams(window.location.search);
    return { invite: q.get("invite") || null, reset: q.get("reset") || null };
  } catch {
    return { invite: null, reset: null };
  }
}

/** Xóa mã mời / mã đặt lại khỏi thanh địa chỉ. */
export function clearStartupParams() {
  try {
    const q = new URLSearchParams(window.location.search);
    if (!q.has("invite") && !q.has("reset")) return;
    q.delete("invite");
    q.delete("reset");
    const rest = q.toString();
    window.history.replaceState(null, "", window.location.pathname + (rest ? `?${rest}` : "") + window.location.hash);
  } catch {
    // bỏ qua
  }
}
