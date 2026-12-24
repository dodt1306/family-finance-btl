// Loại tài khoản và nhãn tiếng Việt (007).
export const ACCOUNT_TYPES = [
  { value: "CASH", label: "Chi tiêu" },
  { value: "BANK", label: "Ngân hàng" },
  { value: "SALARY", label: "Lương" },
  { value: "SAVINGS", label: "Tiết kiệm" },
  { value: "FUND", label: "Quỹ" },
  { value: "ADVANCE", label: "Tạm ứng" },
];

export const ACCOUNT_TYPE_LABEL = Object.fromEntries(ACCOUNT_TYPES.map((t) => [t.value, t.label]));

// Nhãn loại bút toán trong lịch sử.
export const ENTRY_KIND_LABEL = {
  ORIGINAL: "Gốc",
  REVERSAL: "Hủy",
  REPLACEMENT: "Sửa",
  ADJUSTMENT: "Điều chỉnh",
  OPENING: "Đầu kỳ",
};

export const TX_TYPE_LABEL = {
  INCOME: "Thu",
  EXPENSE: "Chi",
  TRANSFER: "Chuyển khoản",
  OPENING: "Số dư ban đầu",
};
