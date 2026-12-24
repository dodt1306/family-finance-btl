// 010 research R8: mã mời 8 ký tự, không có ký tự dễ nhầm (0 O 1 I L).
export const ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

/** Bỏ khoảng trắng và gạch nối, viết hoa. */
export function normalize(raw) {
  return String(raw || "").replace(/[\s-]/g, "").toUpperCase();
}

/** Mã mời có đúng định dạng không. */
export function isValid(code) {
  const c = String(code || "");
  return c.length === 8 && [...c].every((ch) => ALPHABET.includes(ch));
}

/** ABCDEFGH → ABCD-EFGH */
export function format(code) {
  const c = normalize(code);
  return c.length === 8 ? `${c.slice(0, 4)}-${c.slice(4)}` : c;
}

/** Liên kết mời để gửi cho người khác. */
export function inviteLink(code) {
  return `${window.location.origin}/?invite=${normalize(code)}`;
}
