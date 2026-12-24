// 010: tên hiển thị của một tham chiếu người dùng (UserRefDTO / UserRef), thêm "(đã rời)" khi người đó đã rời gia đình.
export function refName(ref, fallback = "") {
  if (!ref) return fallback;
  const name = ref.displayName || ref.name || ref.username || fallback;
  return ref.formerMember ? `${name} (đã rời)` : name;
}
