import { useCallback, useEffect, useState } from "react";
import { recurringApi } from "@/api/api";
import { describeApiError, notifyFundWarnings } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";

/** Mã yêu cầu duy nhất để không ghi trùng. */
const newRequestId = () =>
  (typeof crypto !== "undefined" && crypto.randomUUID
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`);

/**
 * Gợi ý thu chi cố định đang chờ (spec 005 US2/US3). Không lọc tháng: mọi tháng (khu gợi ý trên Home).
 * onChanged: gọi sau khi đồng ý / bỏ qua / hoàn tác để trang tải lại số liệu tháng.
 */
export function useRecurringSuggestions({ onChanged } = {}) {
  const toast = useToast();
  const [data, setData] = useState({ items: [], totalIncome: 0, totalExpense: 0, currentMonth: null });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [busyKey, setBusyKey] = useState(null);

  const reload = useCallback(async () => {
    try {
      const r = await recurringApi.suggestions();
      setData({
        items: r?.items || [],
        totalIncome: r?.totalIncome || 0,
        totalExpense: r?.totalExpense || 0,
        currentMonth: r?.currentMonth || null,
      });
      setError(null);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { reload(); }, [reload]);

  const keyOf = (item) => `${item.recurringItemId}|${item.month}`;

  const run = useCallback(async (item, fn) => {
    setBusyKey(keyOf(item));
    setError(null);
    try {
      const r = await fn();
      notifyFundWarnings(r, toast);
      await reload();
      await onChanged?.();
      return r;
    } catch (e) {
      setError(describeApiError(e));
      throw e;
    } finally {
      setBusyKey(null);
    }
  }, [reload, onChanged, toast]);

  /** Đồng ý kèm phần sửa (từ SuggestionAcceptModal); overrides chứa requestId sinh khi mở modal. */
  const accept = useCallback((item, overrides = {}) => run(item, () => recurringApi.accept({
    recurringItemId: item.recurringItemId,
    month: item.month,
    decisionVersion: item.decisionVersion ?? null,
    ...overrides,
    requestId: overrides.requestId || newRequestId(),
  })), [run]);

  /** Đồng ý một chạm: đúng số tiền gợi ý (SC-005). */
  const quickAccept = useCallback((item) => accept(item, {}), [accept]);

  const skip = useCallback((item) => run(item, () => recurringApi.skip({
    recurringItemId: item.recurringItemId,
    month: item.month,
    decisionVersion: item.decisionVersion ?? null,
  })), [run]);

  const unskip = useCallback((item) => run(item, () => recurringApi.unskip({
    recurringItemId: item.recurringItemId,
    month: item.month,
  })), [run]);

  /**
   * Đồng ý lần lượt nhiều gợi ý (mỗi gợi ý một requestId riêng). Không dừng khi một gợi ý lỗi:
   * trả { done, failed: [{ item, message }] } để hiển thị.
   */
  const acceptAll = useCallback(async (list) => {
    setBusyKey("ALL");
    setError(null);
    let done = 0;
    const failed = [];
    for (const item of list) {
      try {
        await recurringApi.accept({
          recurringItemId: item.recurringItemId,
          month: item.month,
          decisionVersion: item.decisionVersion ?? null,
          requestId: newRequestId(),
        });
        done += 1;
      } catch (e) {
        failed.push({ item, message: describeApiError(e) });
      }
    }
    try {
      await reload();
      await onChanged?.();
    } finally {
      setBusyKey(null);
    }
    return { done, failed };
  }, [reload, onChanged]);

  return { ...data, loading, error, setError, busyKey, keyOf, reload, accept, quickAccept, acceptAll, skip, unskip };
}
