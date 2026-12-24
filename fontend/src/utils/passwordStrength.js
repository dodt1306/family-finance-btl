// 010 research R5: thước đo độ mạnh mật khẩu (khớp PasswordPolicy ở backend).
export const PASSWORD_RULES = [
  { id: "MIN_LENGTH", label: "Ít nhất 8 ký tự" },
  { id: "NEEDS_LETTER", label: "Có chữ cái" },
  { id: "NEEDS_DIGIT", label: "Có chữ số" },
  { id: "SAME_AS_USERNAME", label: "Khác tên đăng nhập" },
];

const LEVEL_LABEL = { weak: "Yếu", medium: "Trung bình", strong: "Mạnh" };

/** Số byte UTF-8 của chuỗi (BCrypt giới hạn 72 byte). */
function byteLength(s) {
  try {
    return new TextEncoder().encode(s).length;
  } catch {
    return s.length;
  }
}

/** Trả { level, label, rules: [{ id, label, ok }], tooLong } */
export function evaluate(password = "", username = "") {
  const p = password || "";
  const length = [...p].length;
  const checks = {
    MIN_LENGTH: length >= 8,
    NEEDS_LETTER: /\p{L}/u.test(p),
    NEEDS_DIGIT: /\p{Nd}/u.test(p),
    SAME_AS_USERNAME: !username || p.toLowerCase() !== String(username).trim().toLowerCase(),
  };
  const tooLong = length > 64 || byteLength(p) > 72;
  const rules = PASSWORD_RULES.map((r) => ({ ...r, ok: checks[r.id] }));
  const allOk = rules.every((r) => r.ok) && !tooLong;
  const kinds = [/\p{Ll}/u, /\p{Lu}/u, /\p{Nd}/u, /[^\p{L}\p{Nd}]/u].filter((re) => re.test(p)).length;
  const level = !allOk ? "weak" : length >= 12 && kinds >= 3 ? "strong" : "medium";
  return { level, label: LEVEL_LABEL[level], rules, tooLong, ok: allOk };
}
