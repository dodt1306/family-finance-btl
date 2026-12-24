import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import { authApi, tokenStore } from "@/api/api";
import { clearStartupParams, readStartupParams } from "@/utils/startupParams";

/** Context chứa trạng thái đăng nhập. */
const AuthContext = createContext(null);

const INVITE_KEY = "ff.invite";

/** Đọc sessionStorage, lỗi thì trả null. */
function readSession(key) {
  try {
    return sessionStorage.getItem(key);
  } catch {
    return null;
  }
}

/** Ghi sessionStorage, null thì xóa. */
function writeSession(key, value) {
  try {
    if (value == null) sessionStorage.removeItem(key);
    else sessionStorage.setItem(key, value);
  } catch {
    // bỏ qua (chế độ riêng tư)
  }
}

/** Trạng thái theo việc người dùng đã có gia đình hay chưa. */
const statusOf = (user) => (user?.hasFamily ? "member" : "no-family");

/**
 * 010 contracts/ui-flows.md §1: máy trạng thái xác thực
 * booting → anonymous | no-family | member. Nghe auth:expired / auth:family-lost từ api.js (research R13).
 */
export function AuthProvider({ children }) {
  const [startup] = useState(readStartupParams);
  const [status, setStatus] = useState("booting");
  const [user, setUser] = useState(null);
  const [bootError, setBootError] = useState(null);
  const [error, setError] = useState(null);
  const [authNotice, setAuthNotice] = useState(null);
  const [restoreNav, setRestoreNav] = useState(false);
  const [loginReminder, setLoginReminder] = useState(false);
  const [pendingInvite, setPendingInviteState] = useState(() => startup.invite || readSession(INVITE_KEY));
  const [inviteAuthView, setInviteAuthView] = useState(null);
  const [pendingReset, setPendingReset] = useState(startup.reset);
  const statusRef = useRef(status);
  const userRef = useRef(user);
  statusRef.current = status;
  userRef.current = user;

  useEffect(() => {
    if (startup.invite) writeSession(INVITE_KEY, startup.invite);
    clearStartupParams();
  }, [startup]);

  const applyUser = useCallback((u) => {
    setUser(u);
    setStatus(u ? statusOf(u) : "anonymous");
  }, []);

  const boot = useCallback(async () => {
    setBootError(null);
    if (!tokenStore.get()) {
      applyUser(null);
      return;
    }
    try {
      applyUser(await authApi.me());
    } catch (e) {
      if (e?.code === "NETWORK_ERROR" || (e?.status >= 500 && !e?.code)) {
        setBootError(e);
        return;
      }
      tokenStore.clear();
      applyUser(null);
    }
  }, [applyUser]);

  useEffect(() => {
    boot();
  }, [boot]);

  const refresh = useCallback(async () => {
    try {
      const u = await authApi.me();
      applyUser(u);
      return u;
    } catch (e) {
      if (e?.status === 401) {
        tokenStore.clear();
        applyUser(null);
      }
      throw e;
    }
  }, [applyUser]);

  const finishAuth = useCallback((res, rememberMe) => {
    if (res?.token) tokenStore.set(res.token, !!rememberMe);
    applyUser(res?.user || null);
    setLoginReminder(true);
    setAuthNotice(null);
    // Đăng nhập / đăng ký từ trang mời: quay lại trang mời nếu lời mời vẫn còn (ui-flows §3).
    setInviteAuthView(null);
  }, [applyUser]);

  const login = useCallback(async ({ username, password, rememberMe }) => {
    setError(null);
    try {
      const res = await authApi.login({ username, password, rememberMe });
      finishAuth(res, rememberMe);
      return { success: true };
    } catch (err) {
      setError(err.message);
      return { success: false, error: err.message, code: err.code, data: err.data };
    }
  }, [finishAuth]);

  const register = useCallback(async (payload) => {
    setError(null);
    try {
      const res = await authApi.register(payload);
      finishAuth(res, payload.rememberMe);
      return { success: true, data: res };
    } catch (err) {
      setError(err.message);
      return { success: false, error: err.message, code: err.code, data: err.data };
    }
  }, [finishAuth]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } catch {
      // Đăng xuất phía client vẫn tiếp tục khi server lỗi.
    }
    tokenStore.clear();
    applyUser(null);
    setRestoreNav(false);
    setInviteAuthView(null);
  }, [applyUser]);

  const changePassword = useCallback(async (oldPassword, newPassword) => {
    setError(null);
    try {
      await authApi.changePassword(oldPassword, newPassword);
      return { success: true };
    } catch (err) {
      setError(err.message);
      // 009/010: kèm mã lỗi + data để form hiện lỗi đúng ô (AUTH_007, PASSWORD_TOO_WEAK...).
      return { success: false, error: err.message, code: err.code, data: err.data };
    }
  }, []);

  const setPendingInvite = useCallback((code) => {
    setPendingInviteState(code || null);
    writeSession(INVITE_KEY, code || null);
    if (!code) setInviteAuthView(null);
  }, []);

  const clearPendingReset = useCallback(() => setPendingReset(null), []);
  const clearNotice = useCallback(() => setAuthNotice(null), []);

  // Mở một trang cụ thể khi Dashboard dựng lần tới (ghi ff.nav trước khi gọi).
  const requestRestoreNav = useCallback(() => setRestoreNav(true), []);

  const consumeRestoreNav = useCallback(() => {
    const v = restoreNav;
    if (v) setRestoreNav(false);
    return v;
  }, [restoreNav]);

  const consumeLoginReminder = useCallback(() => {
    const v = loginReminder;
    if (v) setLoginReminder(false);
    return v;
  }, [loginReminder]);

  // 010 R13: hết phiên / phiên bị thu hồi ở bất kỳ request nào → về đăng nhập, nhớ để quay lại trang cũ.
  useEffect(() => {
    const onExpired = (e) => {
      const s = statusRef.current;
      if (s === "anonymous" || s === "booting") return;
      tokenStore.clear();
      setUser(null);
      setStatus("anonymous");
      setRestoreNav(true);
      setAuthNotice({
        type: "warning",
        message:
          e?.detail?.code === "AUTH_SESSION_REVOKED"
            ? "Phiên đăng nhập đã kết thúc trên thiết bị này. Vui lòng đăng nhập lại."
            : "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
      });
    };
    window.addEventListener("auth:expired", onExpired);
    return () => window.removeEventListener("auth:expired", onExpired);
  }, []);

  // 010 FR-033: bị xóa khỏi gia đình (403 FAMILY_REQUIRED) → về "Bắt đầu" kèm thông báo.
  useEffect(() => {
    const onFamilyLost = async () => {
      if (statusRef.current !== "member") return;
      const familyName = userRef.current?.familyName;
      try {
        await refresh();
      } catch {
        return;
      }
      setAuthNotice({
        type: "warning",
        message: familyName
          ? `Bạn không còn là thành viên của gia đình ${familyName}.`
          : "Bạn không còn là thành viên của gia đình.",
      });
    };
    window.addEventListener("auth:family-lost", onFamilyLost);
    return () => window.removeEventListener("auth:family-lost", onFamilyLost);
  }, [refresh]);

  const value = {
    status,
    user,
    bootError,
    authNotice,
    setAuthNotice,
    clearNotice,
    restoreNav,
    requestRestoreNav,
    consumeRestoreNav,
    consumeLoginReminder,
    pendingInvite,
    setPendingInvite,
    inviteAuthView,
    setInviteAuthView,
    pendingReset,
    clearPendingReset,
    retryBoot: boot,
    refresh,
    login,
    register,
    logout,
    changePassword,
    // Tương thích ngược (trước 010)
    loading: status === "booting",
    isAuthenticated: status === "member" || status === "no-family",
    error,
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

/** Hook lấy trạng thái và thao tác đăng nhập. */
export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
}
