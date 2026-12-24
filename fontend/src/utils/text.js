// Tìm kiếm tiếng Việt không phân biệt hoa thường và dấu (007 FR-007).

/** "Chi phí cố định" -> "chi phi co dinh". */
export function normalizeVi(s) {
  return String(s ?? "")
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/đ/g, "d")
    .replace(/Đ/g, "d")
    .toLowerCase()
    .trim();
}

/** Thêm số 0 cho đủ 2 chữ số. */
const pad = (n) => String(n).padStart(2, "0");
/** Giờ:phút. */
const hhmm = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}`;
/** Ngày/tháng. */
const ddmm = (d) => `${pad(d.getDate())}/${pad(d.getMonth() + 1)}`;
/** Hai thời điểm có cùng ngày không. */
const sameDay = (a, b) => a.toDateString() === b.toDateString();

/** 009: thời điểm đã qua, dạng tương đối: "vừa xong", "5 phút trước", "hôm qua 14:30", "12/11 08:00". */
export function relativeTime(iso, now = new Date()) {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  const sec = Math.round((now - d) / 1000);
  if (sec < 60) return "vừa xong";
  if (sec < 3600) return `${Math.floor(sec / 60)} phút trước`;
  if (sameDay(d, now)) return `${Math.floor(sec / 3600)} giờ trước`;
  const y = new Date(now);
  y.setDate(y.getDate() - 1);
  if (sameDay(d, y)) return `hôm qua ${hhmm(d)}`;
  return d.getFullYear() === now.getFullYear() ? `${ddmm(d)} ${hhmm(d)}` : `${ddmm(d)}/${d.getFullYear()} ${hhmm(d)}`;
}

/** 009: thời điểm sắp tới: "sắp tới", "sau 12 phút", "lúc 15:30", "12/11 08:00". */
export function futureTime(iso, now = new Date()) {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  const sec = Math.round((d - now) / 1000);
  if (sec <= 60) return "sắp tới";
  if (sec < 3600) return `sau ${Math.ceil(sec / 60)} phút`;
  if (sameDay(d, now)) return `lúc ${hhmm(d)}`;
  return `${ddmm(d)} ${hhmm(d)}`;
}

/** 009: ngày đầy đủ "20/11/2026". */
export function formatDate(iso) {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "—" : `${ddmm(d)}/${d.getFullYear()}`;
}

/** 009: ngày giờ "20/11/2026 14:30". */
export function formatDateTime(iso) {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "—" : `${ddmm(d)}/${d.getFullYear()} ${hhmm(d)}`;
}

/** true nếu query rỗng hoặc một trong các trường chứa query (không dấu). */
export function matchesQuery(query, ...fields) {
  const q = normalizeVi(query);
  if (!q) return true;
  return fields.some((f) => normalizeVi(f).includes(q));
}
