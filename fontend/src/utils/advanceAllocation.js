// 011: hàm thuần cho hộp hoàn trả tạm ứng (không React). selection = Map<"TYPE:id", amount>.
import { formatVND } from "@/utils/money";

/** Khóa nhận diện khoản ứng. */
export const itemKey = (item) => `${item.itemType}:${item.itemId}`;

/** Tổng số tiền các dòng đang chọn. */
export function totalOf(selection) {
  let sum = 0;
  for (const v of selection.values()) sum += Number(v) || 0;
  return sum;
}

/** null nếu hợp lệ, ngược lại là thông báo lỗi (FR-007: từ 1 đến số còn lại). */
export function validateLine(amount, remaining) {
  const n = Number(amount);
  if (amount === "" || amount == null || !Number.isInteger(n) || n < 1 || n > remaining) {
    return `Số tiền phải từ 1 đến ${formatVND(remaining)}`;
  }
  return null;
}

/** Dòng gửi lên server, theo đúng thứ tự danh sách khoản (cũ nhất trước). */
export function toLines(items, selection) {
  return items
    .filter((it) => selection.has(itemKey(it)))
    .map((it) => ({ itemType: it.itemType, itemId: it.itemId, amount: Number(selection.get(itemKey(it))) }));
}

/** Chọn mọi khoản với số tiền = số còn lại. */
export function selectAll(items) {
  return new Map(items.map((it) => [itemKey(it), it.remaining]));
}

/**
 * Hoàn theo số tiền (US3, FR-015): chọn các khoản theo thứ tự (đã cũ nhất trước) cho đến khi đủ tiền;
 * khoản cuối có thể chỉ hoàn một phần. Ví dụ 400.000 với 200.000 / 350.000 / 500.000 → {K1: 200.000, K2: 200.000}.
 * capped = true khi tổng nhập lớn hơn tổng còn phải hoàn (khi đó applied = tổng còn phải hoàn).
 */
export function suggestFifo(items, total) {
  const selection = new Map();
  const outstanding = items.reduce((s, it) => s + it.remaining, 0);
  const want = Math.max(0, Math.floor(Number(total) || 0));
  let left = Math.min(want, outstanding);
  for (const it of items) {
    if (left <= 0) break;
    const x = Math.min(it.remaining, left);
    if (x > 0) {
      selection.set(itemKey(it), x);
      left -= x;
    }
  }
  return { selection, applied: Math.min(want, outstanding), capped: want > outstanding };
}

/** Kẹp số tiền đang chọn về số còn lại mới (sau ADVANCE_ITEM_CHANGED); bỏ khoản đã hết nợ / không còn. */
export function clampSelection(items, selection) {
  const byKey = new Map(items.map((it) => [itemKey(it), it]));
  const next = new Map();
  for (const [k, v] of selection) {
    const it = byKey.get(k);
    if (it && it.remaining > 0) next.set(k, Math.min(Number(v) || 0, it.remaining) || it.remaining);
  }
  return next;
}
