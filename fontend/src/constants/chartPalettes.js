// 008 research R13 / FR-026: bảng màu biểu đồ. Thứ tự màu là cơ chế an toàn cho người mù màu (không phải trang trí):
// mỗi bảng đã chạy bộ kiểm tra màu (dataviz validate_palette.js, nền sáng #fcfcfb):
//  - default: PASS mọi kiểm tra; CVD kề nhau tệ nhất ΔE 9.1; 3 màu dưới 3:1 tương phản → luôn có chú giải + "Xem dạng bảng".
//  - high-contrast: mọi màu ≥ 3:1 tương phản; CVD kề nhau tệ nhất ΔE 7.0 (dải 6–8) → bắt buộc kèm chú giải / nhãn.
// Một bảng "dịu" (pastel) đã bị loại vì trượt dải độ sáng và độ bão hòa.
// Màu trạng thái (dương / âm / cảnh báo) cố định, không đổi theo bảng, và luôn đi kèm nhãn chữ.
const STATUS = {
  positive: "#0ca30c",
  negative: "#d03b3b",
  warning: "#fab219",
  muted: "#c3c2b7",
};

export const PALETTES = {
  default: {
    label: "Mặc định",
    colors: ["#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4", "#008300", "#6250d6", "#e34948"],
    ...STATUS,
  },
  "high-contrast": {
    label: "Tương phản cao",
    colors: ["#1c5cab", "#c2410c", "#0f7a55", "#a16207", "#be185d", "#006300", "#4a3aa7", "#b91c1c"],
    ...STATUS,
  },
};

export const PALETTE_KEYS = Object.keys(PALETTES);

/** Mực chữ / trục / lưới của biểu đồ (chữ không bao giờ mang màu chuỗi). */
export const INK = {
  primary: "#0b0b0b",
  secondary: "#52514e",
  muted: "#898781",
  grid: "#e1e0d9",
  axis: "#c3c2b7",
  surface: "#fcfcfb",
};

/** Bảng màu theo khóa. */
export function getPalette(key) {
  return PALETTES[key] || PALETTES.default;
}

/** Màu theo thứ tự cố định (tối đa 8; chuỗi thứ 9 trở đi gộp vào "Khác" ở chartTransforms). */
export function colorAt(palette, i) {
  const p = typeof palette === "string" ? getPalette(palette) : palette;
  return p.colors[Math.min(Math.max(i, 0), p.colors.length - 1)];
}

export const OTHER_COLOR = "#898781";
