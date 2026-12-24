import React, { Suspense, lazy, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useAuth } from "@/contexts/AuthContext";
import MonthDetailPage from "./MonthDetailPage";
import SettingsPage from "./SettingsPage";
import OrderPage from "./OrderPage";
import AccountsPage from "./AccountsPage";
import FundsPage from "./FundsPage";
import LoansPage from "./LoansPage";
import RecurringItemsPage from "./RecurringItemsPage";
import { NavigationContext } from "@/contexts/NavigationContext";
import ReconciliationPanel from "@/components/ReconciliationPanel";
import { ConfirmDialog } from "@/components/manage";
import useSettingsAttention from "@/hooks/useSettingsAttention";
import { useToast } from "@/contexts/ToastContext";
import {
  Home,
  BarChart3,
  Package2,
  LogOut,
  Menu,
  X,
  Wallet,
  Target,
  ClipboardCheck,
  Landmark,
  Repeat,
  Settings,
} from "lucide-react";

// 008: trang Biểu đồ tải riêng (recharts, dnd-kit) để không làm nặng các trang khác.
const AnalyticsPage = lazy(() => import("./AnalyticsPage"));

const SETTINGS_SECTIONS = ["gmail", "automation", "family", "account"];
const ROLE_LABEL = { ADMIN: "Quản trị", MEMBER: "Thành viên" };

// 010 FR-015: trang đang xem, để quay lại sau khi đăng nhập lại vì hết phiên.
const NAV_KEY = "ff.nav";
const ONE_SHOT_PARAMS = ["gmailResult", "linkId"];

/** Nhớ trang đang xem, bỏ các tham số chỉ dùng một lần. */
function saveNav(page, params) {
  try {
    const keep = Object.fromEntries(Object.entries(params || {}).filter(([k]) => !ONE_SHOT_PARAMS.includes(k)));
    sessionStorage.setItem(NAV_KEY, JSON.stringify({ page, params: keep }));
  } catch {
    // bỏ qua
  }
}

/** Đọc lại trang đang xem đã nhớ. */
function readSavedNav() {
  try {
    const v = JSON.parse(sessionStorage.getItem(NAV_KEY) || "null");
    return v && typeof v.page === "string" ? v : null;
  } catch {
    return null;
  }
}

/**
 * 009 R13: Google trả người dùng về /?page=settings&section=gmail&gmailResult=...&linkId=...
 * Hàm thuần (không tác dụng phụ): React.StrictMode gọi hàm khởi tạo state hai lần và giữ kết quả lần hai, nên không
 * được xóa query ở đây (T098). Query được xóa trong useEffect sau khi mount.
 */
function readReturnParams() {
  try {
    const q = new URLSearchParams(window.location.search);
    if (q.get("page") !== "settings") return null;
    const section = SETTINGS_SECTIONS.includes(q.get("section")) ? q.get("section") : "gmail";
    const linkId = Number(q.get("linkId")) || undefined;
    return { section, gmailResult: q.get("gmailResult") || undefined, linkId };
  } catch {
    return null;
  }
}

/** Khung ứng dụng: thanh điều hướng và trang đang chọn. */
export default function Dashboard() {
  const { user, logout, restoreNav, consumeRestoreNav, consumeLoginReminder } = useAuth();
  const toast = useToast();
  // Tham số quay về từ Google: đọc đúng một lần cho lần dựng đầu.
  const [initialReturn] = useState(readReturnParams);
  // 010 FR-015: đăng nhập lại sau khi hết phiên → mở lại trang đang xem.
  const [initialNav] = useState(() => (!initialReturn && restoreNav ? readSavedNav() : null));
  const [currentPage, setCurrentPage] = useState(initialReturn ? "settings" : initialNav?.page || "home");
  // 008: tham số khi mở trang từ trang khác (FR-009), ví dụ { initialMonth } / { openAccountId } / 009 { section }.
  const [pageParams, setPageParams] = useState(initialReturn || initialNav?.params || {});
  // Bỏ query quay về sau khi đã đọc, để F5 không hiện lại thông báo (R13). Chạy lại dưới StrictMode cũng vô hại.
  useEffect(() => {
    if (initialReturn) window.history.replaceState(null, "", window.location.pathname);
  }, [initialReturn]);
  useEffect(() => {
    consumeRestoreNav();
    // chỉ khi mount
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  // 008 FR-028 / 009 R20: trang có thay đổi chưa lưu đăng ký guard; { message } hỏi bằng hộp thoại của ứng dụng.
  const leaveGuard = useRef(null);
  const [pendingNav, setPendingNav] = useState(null); // { page, params, message }
  const { total: attentionTotal, refresh: refreshAttention } = useSettingsAttention();

  const navigateNow = useCallback((page, params = {}) => {
    leaveGuard.current = null;
    setCurrentPage(page);
    setPageParams(params);
  }, []);

  useEffect(() => {
    saveNav(currentPage, pageParams);
  }, [currentPage, pageParams]);

  const [confirmLogout, setConfirmLogout] = useState(false);

  const goTo = useCallback((page, params = {}) => {
    const guard = leaveGuard.current;
    if (typeof guard === "function") {
      if (!guard()) return; // kiểu cũ: hàm trả boolean
    } else if (guard && guard.message) {
      setPendingNav({ page, params, message: guard.message });
      return;
    }
    navigateNow(page, params);
  }, [navigateNow]);

  const navigation = useMemo(() => ({
    navigate: goTo,
    setLeaveGuard: (guard) => { leaveGuard.current = guard || null; },
  }), [goTo]);
  const [sidebarOpen, setSidebarOpen] = useState(window.innerWidth >= 1024);

  const menuItems = [
    { id: "home", label: "Home", icon: Home, page: "home" },
    { id: "analytics", label: "Biểu đồ", icon: BarChart3, page: "analytics" },
    { id: "orders", label: "Orders", icon: Package2, page: "orders" },
    { id: "accounts", label: "Tài khoản", icon: Wallet, page: "accounts" },
    { id: "funds", label: "Quỹ", icon: Target, page: "funds" },
    { id: "recurring", label: "Thu chi cố định", icon: Repeat, page: "recurring" },
    { id: "loans", label: "Khoản vay", icon: Landmark, page: "loans" },
    { id: "ledger", label: "Đối soát", icon: ClipboardCheck, page: "ledger" },
    // 009: Cài đặt (thay mục "Gmail"), đặt cuối danh sách.
    { id: "settings", label: "Cài đặt", icon: Settings, page: "settings" },
  ];

  const activeItem = menuItems.find((item) => item.page === currentPage);
  const activeLabel = activeItem?.label || "Dashboard";
  const ActiveIcon = activeItem?.icon;

  // Tên trang trên tab trình duyệt.
  useEffect(() => {
    document.title = `${activeLabel} · Family Finance`;
  }, [activeLabel]);

  const renderContent = () => {
    switch (currentPage) {
      case "home":
        return <MonthDetailPage initialMonth={pageParams.initialMonth} />;
      case "analytics":
        return (
          <Suspense fallback={<div className="p-6"><div className="h-40 animate-pulse rounded-xl bg-slate-200" /></div>}>
            <AnalyticsPage />
          </Suspense>
        );
      case "settings":
        return (
          <SettingsPage
            section={pageParams.section}
            gmailResult={pageParams.gmailResult}
            linkId={pageParams.linkId}
            onAttentionChanged={refreshAttention}
          />
        );
      case "gmail": // bí danh cũ → Cài đặt / Kết nối Gmail
        return <SettingsPage section="gmail" onAttentionChanged={refreshAttention} />;
      case "orders":
        return <OrderPage initialQuery={pageParams.initialQuery} />;
      case "accounts":
        return <AccountsPage openAccountId={pageParams.openAccountId} />;
      case "funds":
        return <FundsPage openFundId={pageParams.openFundId} />;
      case "recurring":
        return <RecurringItemsPage />;
      case "loans":
        return <LoansPage openLiabilityId={pageParams.openLiabilityId} />;
      case "ledger":
        return <ReconciliationPanel />;
      default:
        return <MonthDetailPage />;
    }
  };

  // 010 FR-043: nhắc tài khoản chưa có email, mỗi lần đăng nhập một lần.
  useEffect(() => {
    if (user?.needsEmail && consumeLoginReminder()) {
      toast.warning("Tài khoản chưa có email: bạn sẽ không tự lấy lại được mật khẩu khi quên.", {
        action: { label: "Thêm email", onClick: () => goTo("settings", { section: "account" }) },
      });
    }
  }, [user?.needsEmail, consumeLoginReminder, toast, goTo]);

  const displayName = user?.displayName || user?.username || "Người dùng";

  return (
    <NavigationContext.Provider value={navigation}>
    <div className="flex h-screen bg-slate-100">
      {/* Sidebar */}
      <div
        className={`fixed left-0 top-0 h-screen w-64 bg-gradient-to-b from-slate-800 to-slate-900 text-white shadow-lg transition-transform duration-300 z-30 lg:relative lg:translate-x-0 ${
          sidebarOpen ? "translate-x-0" : "-translate-x-full"
        }`}
      >
        {/* Close button on mobile */}
        <button
          onClick={() => setSidebarOpen(false)}
          className="absolute right-4 top-4 lg:hidden"
        >
          <X className="h-6 w-6" />
        </button>

        {/* User Profile — 009 T088: bấm mở Cài đặt → Tài khoản của tôi */}
        <button
          type="button"
          onClick={() => {
            goTo("settings", { section: "account" });
            setSidebarOpen(false);
          }}
          title="Tài khoản của tôi"
          className="block w-full border-b border-slate-700 px-6 py-8 transition hover:bg-slate-700/40"
        >
          <div className="flex flex-col items-center">
            <div className="flex h-16 w-16 items-center justify-center rounded-full bg-gradient-to-br from-orange-400 to-orange-600 text-2xl font-bold">
              {displayName.charAt(0).toUpperCase()}
            </div>
            <h2 className="mt-4 max-w-full truncate text-center text-lg font-bold">
              {displayName}
            </h2>
            <p className="mt-1 max-w-full truncate text-center text-xs text-slate-400">
              {user?.familyName ? `${user.familyName} · ${ROLE_LABEL[user.role] || user.role || ""}` : "Tài khoản của tôi"}
            </p>
          </div>
        </button>

        {/* Navigation Menu */}
        <nav className="space-y-2 px-4 py-6">
          {menuItems.map((item) => {
            const Icon = item.icon;
            const isActive = currentPage === item.page;
            // 009 FR-003: dấu cảnh báo trên mục Cài đặt khi có việc cần xử lý.
            const badge = item.id === "settings" && attentionTotal > 0 ? attentionTotal : 0;
            return (
              <button
                key={item.id}
                onClick={() => {
                  goTo(item.page, badge ? { section: "gmail" } : {});
                  setSidebarOpen(false);
                }}
                className={`flex w-full items-center gap-3 rounded-lg px-4 py-3 transition ${
                  isActive
                    ? "bg-orange-600 text-white shadow-lg"
                    : "text-slate-300 hover:bg-slate-700/50"
                }`}
              >
                <Icon className="h-5 w-5 shrink-0" />
                <span className="text-sm font-medium">{item.label}</span>
                {badge > 0 && (
                  <span
                    className="ml-auto inline-flex min-w-[1.25rem] items-center justify-center rounded-full bg-rose-500 px-1.5 text-[11px] font-bold leading-5 text-white"
                    aria-label={`${badge} việc cần xử lý`}
                  >
                    {badge > 99 ? "99+" : badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {/* Logout Button */}
        <div className="absolute bottom-6 left-0 right-0 px-4">
          <button
            type="button"
            onClick={() => setConfirmLogout(true)}
            className="flex w-full items-center gap-3 rounded-lg bg-red-600/20 px-4 py-3 text-red-300 transition hover:bg-red-600/40"
          >
            <LogOut className="h-5 w-5" />
            <span className="text-sm font-medium">Đăng xuất</span>
          </button>
        </div>
      </div>

      {/* Main Content */}
      <div className="flex flex-1 flex-col overflow-hidden">
        {/* Điện thoại: thanh mảnh gồm nút menu + tên trang đang mở. Màn hình rộng không có thanh này:
            trang đang mở là mục sáng màu cam ở sidebar. */}
        <div className="lg:hidden border-b border-slate-200 bg-white">
          <button
            onClick={() => setSidebarOpen(!sidebarOpen)}
            className="flex items-center gap-2 px-3 py-1.5 text-slate-700"
            title="Mở menu"
          >
            <span className="relative">
              <Menu className="h-5 w-5 text-slate-500" />
              {attentionTotal > 0 && (
                <span className="absolute -right-1 -top-1 h-2.5 w-2.5 rounded-full bg-rose-500 ring-2 ring-white" aria-label="Có việc cần xử lý trong Cài đặt" />
              )}
            </span>
            {ActiveIcon && <ActiveIcon className="h-4 w-4 text-orange-600" />}
            <span className="text-sm font-semibold">{activeLabel}</span>
          </button>
        </div>

        {/* Content Area */}
        <div className="flex-1 overflow-auto">
          {renderContent()}
        </div>
      </div>

      {/* Mobile Overlay */}
      {sidebarOpen && (
        <button
          onClick={() => setSidebarOpen(false)}
          className="absolute inset-0 z-20 bg-black/50 lg:hidden"
        />
      )}

      {/* 009 R20: hỏi trước khi rời trang còn thay đổi chưa lưu */}
      <ConfirmDialog
        open={Boolean(pendingNav)}
        title="Bỏ thay đổi chưa lưu?"
        description={pendingNav?.message}
        confirmLabel="Rời trang"
        cancelLabel="Ở lại"
        tone="danger"
        onCancel={() => setPendingNav(null)}
        onConfirm={() => {
          const nav = pendingNav;
          setPendingNav(null);
          if (nav) navigateNow(nav.page, nav.params);
        }}
      />

      {/* 010: thay window.confirm khi đăng xuất */}
      <ConfirmDialog
        open={confirmLogout}
        title="Đăng xuất khỏi thiết bị này?"
        description="Bạn sẽ cần đăng nhập lại để tiếp tục."
        confirmLabel="Đăng xuất"
        tone="neutral"
        onCancel={() => setConfirmLogout(false)}
        onConfirm={async () => {
          setConfirmLogout(false);
          try {
            sessionStorage.removeItem(NAV_KEY);
          } catch {
            // bỏ qua
          }
          await logout();
        }}
      />
    </div>
    </NavigationContext.Provider>
  );
}
