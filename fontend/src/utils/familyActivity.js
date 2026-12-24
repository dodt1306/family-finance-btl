// 010 contracts/ui-flows.md §5: câu tiếng Việt cho một mục nhật ký gia đình (FR-034).
const ROLE = { ADMIN: "Quản trị", MEMBER: "Thành viên" };

/** Tên người trong nhật ký. */
function who(ref) {
  if (!ref) return "Hệ thống";
  const name = ref.displayName || ref.username || "Một thành viên";
  return ref.formerMember ? `${name} (đã rời)` : name;
}

/** Ghi chú của lời mời. */
function note(details) {
  return details?.note ? `"${details.note}"` : "không ghi chú";
}

/** Câu mô tả một mục nhật ký. */
export function describe(activity) {
  const { type, actor, target, details = {} } = activity || {};
  switch (type) {
    case "FAMILY_CREATED":
      return `${who(actor)} đã tạo gia đình ${details.name || ""}`.trim();
    case "FAMILY_RENAMED":
      return `${who(actor)} đã đổi tên gia đình từ ${details.from} thành ${details.to}`;
    case "INVITATION_CREATED":
      return `${who(actor)} đã tạo lời mời ${note(details)} (${ROLE[details.role] || details.role || "Thành viên"})`;
    case "INVITATION_REVOKED":
      return `${who(actor)} đã thu hồi lời mời ${note(details)}`;
    case "INVITATION_EXPIRED":
      return `Hệ thống: lời mời ${note(details)} đã hết hạn`;
    case "MEMBER_JOINED":
      return details.via === "MIGRATION" ? `${who(target)} là thành viên từ đầu` : `${who(target)} đã tham gia gia đình`;
    case "ROLE_CHANGED":
      return `${who(actor)} đã đổi vai trò của ${who(target)} thành ${ROLE[details.to] || details.to}`;
    case "MEMBER_REMOVED":
      return `${who(actor)} đã xóa ${who(target)} khỏi gia đình`;
    case "MEMBER_LEFT":
      return `${who(target)} đã rời gia đình`;
    default:
      return type || "";
  }
}
