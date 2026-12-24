import { useCallback, useState } from "react";
import { orderApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { formatMonth } from "@/utils/orderFormat";
import { ORDER_STATUS, getOrderPayloadId, getOrderStatus } from "@/utils/orderStatus";

/**
 * Gắn / gỡ đơn vào khoản nợ đang chọn (tích = gắn, bỏ tích = gỡ), lưu ngay.
 * - Đơn đã khóa (spec 006 FR-002, FR-008): không gọi API, chỉ báo lý do.
 * - Đơn đang gắn khoản khác: trả { needsConfirm: true } để trang hỏi xác nhận (FR-014).
 * - Hàng loạt bỏ qua đơn khóa và gỡ theo từng khoản nợ (FR-004, research R5).
 * - Lỗi ORDER_LOCKED (dữ liệu trên màn hình đã cũ): hoàn tác và tải lại (FR-016).
 */
export default function useOrderSelection({ setOrders, selectedLiabilityId, toast, onReload, onSaved }) {
  const [saving, setSaving] = useState(false);
  const [savedAt, setSavedAt] = useState(null);

  const lockedMessage = (order) =>
    `Đơn #${order.id} đã thanh toán trong tháng ${formatMonth(order.lockedMonth)} đã chốt — không thể bỏ tích hoặc chuyển khoản nợ.`;

  /** Áp liabilitiesId mới cho các đơn (cập nhật lạc quan); trả hàm hoàn tác. */
  const applyLocal = useCallback((ids, liabilityId) => {
    const idSet = new Set(ids.map(String));
    let snapshot = null;
    setOrders((prev) => {
      snapshot = prev;
      return prev.map((o) =>
        idSet.has(String(getOrderPayloadId(o))) ? { ...o, liabilitiesId: liabilityId } : o
      );
    });
    return () => snapshot && setOrders(snapshot);
  }, [setOrders]);

  /** Gỡ các đơn, mỗi khoản nợ một lần gọi (endpoint từ chối lô nhiều khoản nợ). */
  const detachGrouped = async (orders) => {
    const groups = new Map();
    orders.forEach((o) => {
      const key = String(o.liabilitiesId);
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(getOrderPayloadId(o));
    });
    for (const ids of groups.values()) {
      await orderApi.detachMultiple(ids);
    }
  };

  const run = async (work, revert) => {
    setSaving(true);
    try {
      await work();
      setSavedAt(Date.now());
      return true;
    } catch (e) {
      console.error(e);
      revert?.();
      toast.error(describeApiError(e) || "Không thể cập nhật lựa chọn đơn hàng.");
      if (e?.code === "ORDER_LOCKED") onReload?.();
      return false;
    } finally {
      setSaving(false);
      onSaved?.();
    }
  };

  const toggleOrder = async (order, { confirmed = false } = {}) => {
    const status = getOrderStatus(order, selectedLiabilityId);
    if (status === ORDER_STATUS.LOCKED) {
      toast.info(lockedMessage(order));
      return { done: false };
    }
    if (!selectedLiabilityId) {
      toast.error("Vui lòng chọn khoản nợ trước khi tích đơn hàng.");
      return { done: false };
    }
    const orderId = getOrderPayloadId(order);
    if (!orderId) {
      toast.error("Đơn hàng không hợp lệ (thiếu mã đơn).");
      return { done: false };
    }
    if (status === ORDER_STATUS.ATTACHED_OTHER && !confirmed) {
      return { needsConfirm: true };
    }

    if (status === ORDER_STATUS.ATTACHED_SELECTED) {
      const revert = applyLocal([orderId], null);
      return { done: await run(() => orderApi.detachMultiple([orderId]), revert) };
    }

    const revert = applyLocal([orderId], selectedLiabilityId);
    return {
      done: await run(async () => {
        if (status === ORDER_STATUS.ATTACHED_OTHER) {
          await orderApi.detachMultiple([orderId]);
        }
        await orderApi.attachMultiple(selectedLiabilityId, [orderId]);
      }, revert),
    };
  };

  const reportSkipped = (skipped) => {
    if (skipped > 0) toast.info(`Đã bỏ qua ${skipped} đơn đã thanh toán (đã khóa).`);
  };

  /**
   * Gắn mọi đơn còn mở trong danh sách vào khoản đang chọn.
   * Có đơn đang gắn khoản khác mà chưa xác nhận → trả { needsConfirm, moveCount, attachCount },
   * không ghi gì (FR-014). mode: "all" (chuyển cả đơn khoản khác) | "unattachedOnly".
   */
  const selectAll = async (list, { mode } = {}) => {
    if (!selectedLiabilityId) {
      toast.error("Vui lòng chọn khoản nợ trước khi thao tác.");
      return {};
    }
    const valid = list.filter((o) => getOrderPayloadId(o));
    const open = valid.filter((o) => !o.locked);
    let targets = open.filter((o) => getOrderStatus(o, selectedLiabilityId) !== ORDER_STATUS.ATTACHED_SELECTED);
    const moveCount = targets.filter((o) => o.liabilitiesId).length;
    if (moveCount > 0 && !mode) {
      return { needsConfirm: true, moveCount, attachCount: targets.length - moveCount };
    }
    if (mode === "unattachedOnly") {
      targets = targets.filter((o) => !o.liabilitiesId);
    }
    if (targets.length === 0) {
      reportSkipped(valid.length - open.length);
      return {};
    }
    const fromOther = targets.filter((o) => o.liabilitiesId);
    const revert = applyLocal(targets.map(getOrderPayloadId), selectedLiabilityId);
    const ok = await run(async () => {
      if (fromOther.length > 0) await detachGrouped(fromOther);
      await orderApi.attachMultiple(selectedLiabilityId, targets.map(getOrderPayloadId));
    }, revert);
    if (ok) reportSkipped(valid.length - open.length);
    return { done: ok };
  };

  /** Gỡ mọi đơn còn mở đang gắn khoản đang chọn trong danh sách. */
  const deselectAll = async (list) => {
    if (!selectedLiabilityId) {
      toast.error("Vui lòng chọn khoản nợ trước khi thao tác.");
      return;
    }
    const mine = list.filter(
      (o) => getOrderPayloadId(o) && o.liabilitiesId && String(o.liabilitiesId) === String(selectedLiabilityId)
    );
    const open = mine.filter((o) => !o.locked);
    if (open.length === 0) {
      reportSkipped(mine.length);
      return;
    }
    const revert = applyLocal(open.map(getOrderPayloadId), null);
    const ok = await run(() => detachGrouped(open), revert);
    if (ok) reportSkipped(mine.length - open.length);
  };

  return { saving, savedAt, toggleOrder, selectAll, deselectAll };
}
