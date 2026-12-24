// Hiển thị trạng thái kỳ trả nợ vay (spec 004, research R5) và các tiện ích dùng chung.

export const INSTALLMENT_STATUS = {
  PAID_BEFORE_TRACKING: { text: "Đã trả trước khi theo dõi", cls: "bg-slate-100 text-slate-500" },
  UPCOMING: { text: "Chưa đến hạn", cls: "bg-slate-100 text-slate-700" },
  DUE: { text: "Đến hạn hôm nay", cls: "bg-orange-100 text-orange-700" },
  OVERDUE: { text: "Quá hạn", cls: "bg-rose-100 text-rose-700" },
  PAID: { text: "Đã trả", cls: "bg-emerald-100 text-emerald-700" },
  PAID_LATE: { text: "Đã trả (muộn)", cls: "bg-emerald-100 text-emerald-800" },
  PARTIAL: { text: "Trả thiếu", cls: "bg-amber-100 text-amber-800" },
};

/** Tên trạng thái của kỳ trả nợ. */
export function statusLabel(inst) {
  if (!inst) return null;
  const s = INSTALLMENT_STATUS[inst.status] || { text: inst.status, cls: "bg-slate-100 text-slate-700" };
  const text = (inst.status === "OVERDUE" || (inst.status === "PARTIAL" && inst.overdueDays > 0)) && inst.overdueDays
    ? `${s.text} ${inst.overdueDays} ngày`
    : s.text;
  return { text, cls: s.cls };
}

export const CREDITOR_LABEL = { BANK: "Ngân hàng", PARENTS: "Bố mẹ", PERSON: "Cá nhân" };

/** Ngày theo kiểu Việt Nam. */
export const fmtDate = (d) => (d ? new Date(d).toLocaleDateString("vi-VN") : "");

/** Ngày hôm nay dạng ISO. */
export const todayIso = () => {
  const d = new Date();
  const p = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
};

// Số kỳ: tháng sau tháng vay đến tháng của ngày đến hạn cuối (research R1). Dùng để xem trước.
export function installmentCount(loanDate, maturityDate) {
  if (!loanDate || !maturityDate) return 0;
  const [y1, m1] = loanDate.split("-").map(Number);
  const [y2, m2] = maturityDate.split("-").map(Number);
  return Math.max(0, (y2 - y1) * 12 + (m2 - m1));
}

// ceil(số tiền / số kỳ / 1.000) × 1.000.
export function defaultInstallmentPrincipal(amount, count) {
  if (!amount || !count) return 0;
  return Math.ceil(amount / count / 1000) * 1000;
}

/** Chỉ giữ chữ số. */
export const digits = (v) => String(v ?? "").replace(/\D/g, "");
/** Số có dấu phân cách hàng nghìn. */
export const grouped = (v) => (v === "" || v == null ? "" : Number(v).toLocaleString("vi-VN"));
