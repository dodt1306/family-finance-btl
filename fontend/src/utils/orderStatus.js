// Trạng thái hiển thị của một đơn (spec 006 data-model §3). Thứ tự ưu tiên từ trên xuống.

export const ORDER_STATUS = {
  LOCKED: "LOCKED",
  ATTACHED_SELECTED: "ATTACHED_SELECTED",
  ATTACHED_OTHER: "ATTACHED_OTHER",
  UNATTACHED: "UNATTACHED",
};

/** Khóa nhận diện đơn trong danh sách. */
export const getOrderKey = (order) => String(order?.id ?? order?.orderId ?? "");

/** Mã đơn gửi lên API. */
export const getOrderPayloadId = (order) => order?.id ?? order?.orderId ?? null;

/** Trạng thái của đơn so với khoản nợ đang chọn. */
export function getOrderStatus(order, selectedLiabilityId) {
  if (order?.locked) return ORDER_STATUS.LOCKED;
  const attached = order?.liabilitiesId ? String(order.liabilitiesId) : "";
  if (!attached) return ORDER_STATUS.UNATTACHED;
  if (selectedLiabilityId && attached === String(selectedLiabilityId)) {
    return ORDER_STATUS.ATTACHED_SELECTED;
  }
  return ORDER_STATUS.ATTACHED_OTHER;
}

/** Bộ lọc trạng thái (US4). ATTACHED_OTHER chỉ hiện ở "Tất cả". */
export const STATUS_FILTERS = [
  { value: "ALL", label: "Tất cả" },
  { value: ORDER_STATUS.UNATTACHED, label: "Chưa gắn" },
  { value: ORDER_STATUS.ATTACHED_SELECTED, label: "Đã gắn" },
  { value: ORDER_STATUS.LOCKED, label: "Đã thanh toán" },
];
