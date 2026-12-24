// Định dạng dùng chung cho màn hình Shopee Orders.

/** Số tiền kèm đơn vị. */
export const money = (value) =>
  new Intl.NumberFormat("vi-VN").format(Number(value || 0)) + " đ";

/** Chuẩn hóa chữ để tìm kiếm. */
export const normalize = (v) => String(v ?? "").toLowerCase().trim();

/** Ngày giờ theo kiểu Việt Nam. */
export const formatDate = (value) => {
  if (!value) return "-";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "-";
  return d.toLocaleString("vi-VN");
};

/** Ngày theo kiểu Việt Nam. */
export const formatDay = (value) => {
  if (!value) return "-";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "-";
  return d.toLocaleDateString("vi-VN");
};

/** "2026-10" → "10/2026". */
export const formatMonth = (ym) => {
  if (!ym || !/^\d{4}-\d{2}$/.test(ym)) return ym || "";
  const [y, m] = ym.split("-");
  return `${m}/${y}`;
};
