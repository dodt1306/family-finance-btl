import { AuthProvider, useAuth } from "@/contexts/AuthContext";
import { ToastProvider } from "@/contexts/ToastContext";
import { BrowserRouter, Routes, Route, Navigate } from "react-router-dom";
import SplashScreen from "@/components/auth/SplashScreen";
import AuthFlow from "@/components/auth/AuthFlow";
import OnboardingPage from "./pages/OnboardingPage";
import InvitationPage from "./pages/InvitationPage";
import Dashboard from "./pages/Dashboard";

/**
 * 010 contracts/ui-flows.md §1: chọn màn hình theo trạng thái xác thực.
 * booting → SplashScreen; liên kết đặt lại mật khẩu; lời mời đang mở; anonymous → AuthFlow;
 * no-family → "Bắt đầu"; member → ứng dụng.
 */
function AppContent() {
  const { status, bootError, retryBoot, pendingReset, pendingInvite, inviteAuthView } = useAuth();

  if (status === "booting") return <SplashScreen error={bootError} onRetry={retryBoot} />;
  if (pendingReset) return <AuthFlow key="reset" initialView="reset" />;
  // Người chưa đăng nhập bấm "Tạo tài khoản và tham gia" / "Tôi đã có tài khoản" trên trang mời → AuthFlow;
  // đăng nhập / đăng ký xong mà lời mời vẫn còn thì quay lại trang mời.
  if (pendingInvite && !(status === "anonymous" && inviteAuthView)) return <InvitationPage code={pendingInvite} />;
  if (status === "anonymous") return <AuthFlow key={inviteAuthView || "login"} initialView={inviteAuthView || "login"} />;
  if (status === "no-family") return <OnboardingPage />;

  return (
    <Routes>
      <Route path="/" element={<Dashboard />} />
      <Route path="*" element={<Navigate to="/" />} />
    </Routes>
  );
}

/** Thành phần gốc: bọc ứng dụng bằng xác thực, định tuyến và thông báo. */
export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <ToastProvider>
          <AppContent />
        </ToastProvider>
      </BrowserRouter>
    </AuthProvider>
  );
}
