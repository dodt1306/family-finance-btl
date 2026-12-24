import { Mail, UserRound, Users, Zap } from "lucide-react";

export const SETTINGS_SECTIONS = [
  { id: "gmail", label: "Kết nối Gmail", icon: Mail },
  { id: "automation", label: "Tự động hóa đơn hàng", icon: Zap },
  // 010: gia đình và thành viên
  { id: "family", label: "Gia đình", icon: Users },
  { id: "account", label: "Tài khoản của tôi", icon: UserRound },
];

/**
 * 009 ui-navigation §3: danh mục mục Cài đặt. Màn hình rộng: cột bên trái; điện thoại: thanh tab cuộn ngang.
 * badges: { [sectionId]: số } — hiện chấm đỏ kèm số (ví dụ việc cần xử lý của Gmail).
 */
export default function SettingsNav({ active, onSelect, badges = {} }) {
  return (
    <nav aria-label="Mục cài đặt"
      className="-mx-4 flex gap-1 overflow-x-auto px-4 pb-1 sm:mx-0 sm:px-0 lg:mx-0 lg:flex-col lg:gap-1 lg:overflow-visible lg:pb-0">
      {SETTINGS_SECTIONS.map(({ id, label, icon: Icon }) => {
        const isActive = active === id;
        const badge = badges[id] || 0;
        return (
          <button key={id} type="button" onClick={() => onSelect(id)}
            aria-current={isActive ? "page" : undefined}
            className={`inline-flex shrink-0 items-center gap-2 whitespace-nowrap rounded-lg px-3 py-2 text-sm font-medium transition lg:w-full ${
              isActive ? "bg-white text-indigo-700 shadow-sm ring-1 ring-slate-200" : "text-slate-600 hover:bg-white/70 hover:text-slate-900"
            }`}>
            <Icon className={`h-4 w-4 ${isActive ? "text-indigo-600" : "text-slate-400"}`} aria-hidden="true" />
            <span>{label}</span>
            {badge > 0 && (
              <span className="ml-auto inline-flex min-w-[1.25rem] items-center justify-center rounded-full bg-rose-500 px-1.5 text-[11px] font-bold leading-5 text-white">
                {badge > 99 ? "99+" : badge}
              </span>
            )}
          </button>
        );
      })}
    </nav>
  );
}
