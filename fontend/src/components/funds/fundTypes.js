export const FUND_TYPES = [
  { value: "GENERAL", label: "Chung" },
  { value: "YEARLY", label: "Theo năm" },
  { value: "DEBT", label: "Trả nợ" },
  { value: "PARENTS", label: "Bố mẹ" },
];
export const FUND_TYPE_LABEL = Object.fromEntries(FUND_TYPES.map((t) => [t.value, t.label]));
