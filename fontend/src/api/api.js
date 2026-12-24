const BASE_URL = import.meta.env.VITE_API_BASE;

// ==================== TOKEN (010 research R2) ====================
// "Ghi nhớ đăng nhập" → localStorage (còn sau khi đóng trình duyệt); không ghi nhớ → sessionStorage.
// Mọi thao tác storage bọc try/catch (chế độ riêng tư có thể chặn storage).
const TOKEN_KEY = "token";

/** Chạy hàm, lỗi thì trả giá trị thay thế. */
function safe(fn, fallback = null) {
  try {
    return fn();
  } catch {
    return fallback;
  }
}

export const tokenStore = {
  get() {
    return safe(() => sessionStorage.getItem(TOKEN_KEY)) || safe(() => localStorage.getItem(TOKEN_KEY));
  },
  set(token, remember) {
    const keep = remember ? localStorage : sessionStorage;
    const drop = remember ? sessionStorage : localStorage;
    safe(() => drop.removeItem(TOKEN_KEY));
    safe(() => keep.setItem(TOKEN_KEY, token));
  },
  clear() {
    safe(() => sessionStorage.removeItem(TOKEN_KEY));
    safe(() => localStorage.removeItem(TOKEN_KEY));
  },
};

// 010 research R13: mã 401 khiến ứng dụng đưa người dùng về màn hình đăng nhập.
const SESSION_CODES = new Set(["AUTH_REQUIRED", "AUTH_SESSION_EXPIRED", "AUTH_SESSION_REVOKED"]);

// Helper để xử lý response format mới: { status: "success", data: ... }
const parseResponse = async (r) => {
  if (!r.ok) {
    // Backend trả { status: "error", code, message } — giữ lại để UI hiển thị lỗi nghiệp vụ.
    const body = await r.json().catch(() => null);
    const err = new Error(body?.message || "Request failed");
    err.code = body?.code;
    err.data = body?.data; // ví dụ ADJUSTMENT_CONFIRM_REQUIRED kèm { systemBalance, bankBalance, difference }
    err.status = r.status;
    // 010: hết phiên / mất gia đình được xử lý tập trung ở AuthContext (FR-015, FR-033).
    if (typeof window !== "undefined") {
      if (r.status === 401 && SESSION_CODES.has(err.code)) {
        window.dispatchEvent(new CustomEvent("auth:expired", { detail: { code: err.code } }));
      } else if (r.status === 403 && err.code === "FAMILY_REQUIRED") {
        window.dispatchEvent(new CustomEvent("auth:family-lost", { detail: { code: err.code } }));
      }
    }
    throw err;
  }
  const json = await r.json();
  // Nếu API trả về format mới với status và data
  if (json.status === "success" && json.data !== undefined) {
    return json.data;
  }
  // Fallback cho API cũ
  return json;
};

// Helper để lấy token (010: qua tokenStore, sessionStorage hoặc localStorage)
const getAuthHeaders = () => {
  const token = tokenStore.get();
  return token ? { Authorization: `Bearer ${token}` } : {};
};

// 010: fetch + parseResponse; lỗi mạng ném Error có code NETWORK_ERROR.
function request(path, { method = "GET", body, auth = true } = {}) {
  const headers = { ...(auth ? getAuthHeaders() : {}) };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  return fetch(`${BASE_URL}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
    .catch(() => {
      const err = new Error("Không kết nối được máy chủ, kiểm tra mạng rồi thử lại");
      err.code = "NETWORK_ERROR";
      throw err;
    })
    .then(parseResponse);
}

const enc = encodeURIComponent;

// ==================== AUTH API (010 contracts/api.md §B, §G) ====================
export const authApi = {
  // Trả LoginResponse { token, expiresIn, user, ... }
  login({ username, password, rememberMe }) {
    return request("/api/auth/login", { method: "POST", body: { username, password, rememberMe: !!rememberMe }, auth: false });
  },
  // payload: { displayName, username, email, password, invitationCode?, rememberMe, requestId }
  register(payload) {
    return request("/api/auth/register", { method: "POST", body: payload, auth: false });
  },
  me() {
    return request("/api/auth/me");
  },
  // payload: { displayName?, email?, currentPassword? }
  updateProfile(payload) {
    return request("/api/auth/me", { method: "PATCH", body: payload });
  },
  // Giữ chữ ký 009; lỗi ném kèm code (AUTH_007, PASSWORD_TOO_WEAK...) và data.
  changePassword(oldPassword, newPassword) {
    return request("/api/auth/change-password", { method: "POST", body: { oldPassword, newPassword } });
  },
  logout() {
    return request("/api/auth/logout", { method: "POST" });
  },
  // Trả { revoked }
  logoutOthers() {
    return request("/api/auth/logout-others", { method: "POST" });
  },
  // Trả { usernameAvailable?, emailAvailable? } (null = sai định dạng)
  checkAvailability({ username, email }) {
    const params = new URLSearchParams();
    if (username !== undefined) params.set("username", username);
    if (email !== undefined) params.set("email", email);
    return request(`/api/auth/availability?${params.toString()}`, { auth: false });
  },
  forgotPassword(email) {
    return request("/api/auth/password/forgot", {
      method: "POST",
      body: { email, appOrigin: window.location.origin },
      auth: false,
    });
  },
  // Trả { status: VALID|EXPIRED|USED|SUPERSEDED|NOT_FOUND, username? }
  getResetToken(token) {
    return request(`/api/auth/password/reset/${enc(token)}`, { auth: false });
  },
  resetPassword(token, newPassword) {
    return request("/api/auth/password/reset", { method: "POST", body: { token, newPassword }, auth: false });
  },
};

// ==================== GIA ĐÌNH (010 contracts/api.md §C) ====================
export const familyApi = {
  create({ name, requestId }) {
    return request("/api/families", { method: "POST", body: { name, requestId } });
  },
  current() {
    return request("/api/families/current");
  },
  rename(name) {
    return request("/api/families/current", { method: "PATCH", body: { name } });
  },
  members() {
    return request("/api/families/current/members");
  },
  changeRole(userId, role) {
    return request(`/api/families/current/members/${userId}/role`, { method: "PATCH", body: { role } });
  },
  removeMember(userId) {
    return request(`/api/families/current/members/${userId}`, { method: "DELETE" });
  },
  // Trả { familyDissolved }
  leave() {
    return request("/api/families/current/leave", { method: "POST" });
  },
  // Trả { items, nextBefore }
  activities({ before, size } = {}) {
    const params = new URLSearchParams();
    if (before != null) params.set("before", before);
    if (size != null) params.set("size", size);
    const q = params.toString();
    return request(`/api/families/current/activities${q ? `?${q}` : ""}`);
  },
  invitations() {
    return request("/api/families/current/invitations");
  },
  createInvitation({ role, note, requestId }) {
    return request("/api/families/current/invitations", { method: "POST", body: { role, note, requestId } });
  },
  revokeInvitation(id) {
    return request(`/api/families/current/invitations/${id}`, { method: "DELETE" });
  },
};

// ==================== LỜI MỜI (010 contracts/api.md §D) ====================
export const invitationApi = {
  // Gửi kèm token nếu có để biết viewer.status (NO_FAMILY / SAME_FAMILY / OTHER_FAMILY).
  preview(code) {
    return request(`/api/invitations/${enc(code)}`);
  },
  accept(code) {
    return request(`/api/invitations/${enc(code)}/accept`, { method: "POST" });
  },
};


// ==================== GMAIL API (009, contracts/api.md §H) ====================
// Gọi tới các helper sendJson / getJson / qs khai báo phía dưới: chỉ dùng khi gọi hàm, sau khi module đã nạp xong.
export const gmailApi = {
  overview() {
    return getJson(`${BASE_URL}/api/gmail/overview`);
  },
  listLinks() {
    return getJson(`${BASE_URL}/api/gmail/accounts`);
  },
  // { label?, paused? }
  updateLink(id, patch) {
    return sendJson(`${BASE_URL}/api/gmail/accounts/${id}`, patch, "PATCH");
  },
  // Trả { revoked }: false khi Google không phản hồi (người dùng tự thu hồi quyền).
  unlink(id) {
    return fetch(`${BASE_URL}/api/gmail/accounts/${id}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // R2a: gửi địa chỉ ứng dụng đang mở để Google trả người dùng về đúng chỗ. Trả { authUrl }.
  startOAuth(purpose, linkId) {
    return sendJson(`${BASE_URL}/api/gmail/oauth/start`, {
      purpose,
      linkId: linkId ?? undefined,
      returnOrigin: window.location.origin,
    });
  },
  syncLink(id) {
    return sendJson(`${BASE_URL}/api/gmail/accounts/${id}/sync`, {});
  },
  syncAll() {
    return sendJson(`${BASE_URL}/api/gmail/sync`, {});
  },
  getRun(runId) {
    return getJson(`${BASE_URL}/api/gmail/sync-runs/${runId}`);
  },
  listRuns({ linkId, onlyChanges = true, page = 0, size = 20 } = {}) {
    return getJson(`${BASE_URL}/api/gmail/sync-runs${qs({ linkId, onlyChanges, page, size })}`);
  },
  listFailedMessages({ linkId } = {}) {
    return getJson(`${BASE_URL}/api/gmail/messages${qs({ status: "FAILED", linkId })}`);
  },
  retryMessage(id) {
    return sendJson(`${BASE_URL}/api/gmail/messages/${id}/retry`, {});
  },
  ignoreMessage(id) {
    return sendJson(`${BASE_URL}/api/gmail/messages/${id}/ignore`, {});
  },
  getSettings() {
    return getJson(`${BASE_URL}/api/gmail/settings`);
  },
  // { autoSyncEnabled, intervalMinutes, initialLookbackDays }
  saveSettings(body) {
    return sendJson(`${BASE_URL}/api/gmail/settings`, body, "PUT");
  },
};

export const orderApi = {
  getAll() {
    return fetch(`${BASE_URL}/api/orders`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  attachMultiple(liabilityId, orderIds) {
    return fetch(`${BASE_URL}/api/liabilities/attach-multiple?liabilityId=${liabilityId}`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(orderIds),
    }).then(parseResponse);
  },

  detachMultiple(orderIds) {
    return fetch(`${BASE_URL}/api/liabilities/detach-multiple`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(orderIds),
    }).then(parseResponse);
  },
};



// Tạo chuỗi query từ object, bỏ giá trị rỗng.
const qs = (params = {}) => {
  const p = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== "");
  return p.length ? `?${p.map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join("&")}` : "";
};

export const accountApi = {
  // 007: mặc định chỉ tài khoản đang mở; { includeClosed: true } để lấy cả tài khoản đã đóng.
  list(familyId, { includeClosed } = {}) {
    return fetch(`${BASE_URL}/api/accounts${qs({ familyId, includeClosed: includeClosed ? true : undefined })}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // ===== 007: trang Tài khoản =====
  overview({ month, includeClosed } = {}) {
    return getJson(`${BASE_URL}/api/accounts/overview${qs({ month, includeClosed: includeClosed ? true : undefined })}`);
  },
  create(payload) {
    return sendJson(`${BASE_URL}/api/accounts`, { ...payload, requestId: payload.requestId || newRequestId() });
  },
  update(id, payload) {
    return sendJson(`${BASE_URL}/api/accounts/${id}`, payload, "PUT");
  },
  close(id, version) {
    return sendJson(`${BASE_URL}/api/accounts/${id}/close`, { version });
  },
  reopen(id, version) {
    return sendJson(`${BASE_URL}/api/accounts/${id}/reopen`, { version });
  },
  remove(id, version) {
    return fetch(`${BASE_URL}/api/accounts/${id}${qs({ version })}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // month (YYYY-MM): theo tháng hạch toán; from / to: theo ngày giao dịch.
  ledger(id, { month, from, to, page = 0, size = 50 } = {}) {
    return getJson(`${BASE_URL}/api/accounts/${id}/ledger${qs({ month, from, to, page, size })}`);
  },
  saveSavings(id, payload) {
    return sendJson(`${BASE_URL}/api/accounts/${id}/savings`, payload, "PUT");
  },
  // Tất toán sổ: ghi thu lãi + chuyển toàn bộ số dư + đóng sổ, trong một lần.
  settle(id, payload) {
    return sendJson(`${BASE_URL}/api/accounts/${id}/settle`, { ...payload, requestId: payload.requestId || newRequestId() });
  },
};

export const transactionApi = {
  // Tạo (không có id) hoặc sửa (có id). requestId chống ghi trùng khi gửi lại cùng một yêu cầu.
  save(payload) {
    const body = { ...payload, requestId: payload.requestId || newRequestId() };
    return fetch(`${BASE_URL}/api/transactions`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(body),
    }).then(parseResponse);
  },

  // Hủy giao dịch: backend ghi bút toán đảo, không xóa lịch sử.
  // expectedVersion (tùy chọn): phiên bản đang xem; bị người khác sửa trước thì trả TX_VERSION_CONFLICT.
  delete(id, expectedVersion) {
    const q = expectedVersion != null ? `?expectedVersion=${expectedVersion}` : "";
    return fetch(`${BASE_URL}/api/transactions/${id}${q}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  // Lịch sử bút toán của một giao dịch (gốc, đảo, thay thế, điều chỉnh).
  history(id) {
    return fetch(`${BASE_URL}/api/transactions/${id}/history`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  // Điều chỉnh giao dịch thuộc tháng đã chốt: ghi vào tháng đang mở, giữ nguyên bản chốt.
  // body: { reason, closingMonth, replacement?, requestId?, expectedVersion? }
  adjust(id, body) {
    const payload = { ...body, requestId: body.requestId || newRequestId() };
    return fetch(`${BASE_URL}/api/transactions/${id}/adjust`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(payload),
    }).then(parseResponse);
  },

  // 012: hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc id (hủy giao dịch thay thế, ghi lại giao dịch gốc).
  // body: { reason, requestId?, expectedVersion? }
  undoAdjustment(id, body) {
    return sendJson(`${BASE_URL}/api/transactions/${id}/adjust/undo`, {
      ...body, requestId: body.requestId || newRequestId(),
    });
  },

  // 012: điều chỉnh kỳ trước đang hiệu lực của tháng (kể cả điều chỉnh chỉ hủy giao dịch gốc).
  adjustments(month) {
    return getJson(`${BASE_URL}/api/transactions/adjustments${qs({ month })}`);
  },
};

/** Mã yêu cầu duy nhất, giúp backend không ghi trùng khi gửi lại. */
function newRequestId() {
  if (typeof crypto !== "undefined" && crypto.randomUUID) return crypto.randomUUID();
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

export const monthApi = {
  // includeVoided (tùy chọn): thêm giao dịch đã hủy (status VOIDED) vào danh sách để xem lại lịch sử.
  getDetail(month, familyId, { includeVoided = false } = {}) {
    const extra = includeVoided ? "&includeVoided=true" : "";
    return fetch(`${BASE_URL}/api/months/${month}/detail?familyId=${familyId}${extra}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
};

// ==================== CHỐT THÁNG ====================
export const monthClosingApi = {
  // Xem trước: không ghi gì.
  preview(month) {
    return fetch(`${BASE_URL}/api/months/${month}/closing/preview`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  close(month) {
    return fetch(`${BASE_URL}/api/months/${month}/close`, {
      method: "POST",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  // Chỉ mở lại được tháng chốt gần nhất; lý do bắt buộc.
  reopen(month, reason) {
    return fetch(`${BASE_URL}/api/months/${month}/reopen`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify({ reason }),
    }).then(parseResponse);
  },

  // Bản chốt hiệu lực + lịch sử các bản đã thay thế; lỗi CLOSING_NOT_FOUND nếu chưa chốt.
  get(month) {
    return fetch(`${BASE_URL}/api/months/${month}/closing`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
};

// ==================== SỔ CÁI ====================
export const ledgerApi = {
  // Số dư lưu so với tổng sổ cái của từng tài khoản (kỳ vọng mọi diff = 0).
  reconciliation() {
    return fetch(`${BASE_URL}/api/ledger/reconciliation`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  // Đối soát khoản nợ: số còn lại đang lưu so với giá trị tính từ lịch sử (spec 003 FR-015).
  liabilityReconciliation() {
    return fetch(`${BASE_URL}/api/ledger/liability-reconciliation`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
};

export const fundApi = {
  // 007: chỉ quỹ của gia đình hiện tại, mặc định ẩn quỹ đã đóng; mỗi quỹ có balance (số dư thực).
  list(familyId, { includeClosed } = {}) {
    return fetch(`${BASE_URL}/api/funds${qs({ familyId, includeClosed: includeClosed ? true : undefined })}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // ===== 007: trang Quỹ =====
  overview({ includeClosed } = {}) {
    return getJson(`${BASE_URL}/api/funds/overview${qs({ includeClosed: includeClosed ? true : undefined })}`);
  },
  create(payload) {
    return sendJson(`${BASE_URL}/api/funds`, payload);
  },
  update(id, payload) {
    return sendJson(`${BASE_URL}/api/funds/${id}`, payload, "PUT");
  },
  lock(id, version) {
    return sendJson(`${BASE_URL}/api/funds/${id}/lock`, { version });
  },
  unlock(id, version) {
    return sendJson(`${BASE_URL}/api/funds/${id}/unlock`, { version });
  },
  close(id, version) {
    return sendJson(`${BASE_URL}/api/funds/${id}/close`, { version });
  },
  reopen(id, version) {
    return sendJson(`${BASE_URL}/api/funds/${id}/reopen`, { version });
  },
  // lines: [{ fromFundId|null, toFundId|null, amount }] — null = phần chưa phân bổ.
  move(payload) {
    return sendJson(`${BASE_URL}/api/funds/movements`, { ...payload, requestId: payload.requestId || newRequestId() });
  },
  reverseBatch(batchId) {
    return fetch(`${BASE_URL}/api/funds/movements/${batchId}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  history(id, { month, page = 0, size = 50 } = {}) {
    return getJson(`${BASE_URL}/api/funds/${id}/history${qs({ month, page, size })}`);
  },
};

export const liabilityApi = {
  // 007: thêm khoản nợ không lịch (chỉ ghi số nợ, không ghi tiền vào tài khoản).
  create(payload) {
    return sendJson(`${BASE_URL}/api/liabilities`, { ...payload, requestId: payload.requestId || newRequestId() });
  },
  // 007: sửa thông tin chung { name, note, dueDate, lender, version }.
  update(id, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${id}`, payload, "PUT");
  },

  list(familyId) {
    return fetch(`${BASE_URL}/api/liabilities?familyId=${familyId}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  pay(liabilityId, payload) {
    return fetch(`${BASE_URL}/api/liabilities/${liabilityId}/pay`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(payload),
    }).then(parseResponse);
  },

  updatePayment(liabilityId, payload) {
    return fetch(`${BASE_URL}/api/liabilities/${liabilityId}/pay/update`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...getAuthHeaders() },
      body: JSON.stringify(payload),
    }).then(parseResponse);
  },

  // Lịch sử khoản nợ: biến động số gốc (gắn / gỡ đơn, ...) + các khoản trả nợ (spec 003 FR-010).
  history(liabilityId) {
    return fetch(`${BASE_URL}/api/liabilities/${liabilityId}/history`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },

  deletePayment(transactionId, expectedVersion) {
    const q = expectedVersion != null ? `?expectedVersion=${expectedVersion}` : "";
    return fetch(`${BASE_URL}/api/liabilities/${transactionId}${q}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
};

// ==================== KHOẢN VAY CÓ LỊCH (spec 004) ====================
const sendJson = (url, payload, method = "POST") =>
  fetch(url, {
    method,
    headers: { "Content-Type": "application/json", ...getAuthHeaders() },
    body: JSON.stringify(payload),
  }).then(parseResponse);

/** Gọi GET kèm token và đọc phản hồi. */
const getJson = (url) => fetch(url, { headers: { ...getAuthHeaders() } }).then(parseResponse);

export const loanApi = {
  // Tạo khoản vay mới (khoản nợ + điều khoản). Trả LoanDetailDTO.
  create(payload) {
    return sendJson(`${BASE_URL}/api/liabilities/loans`, { ...payload, requestId: payload.requestId || newRequestId() });
  },
  // Bổ sung điều khoản cho khoản nợ có sẵn; chênh lệch dư nợ -> lỗi ADJUSTMENT_CONFIRM_REQUIRED (err.data).
  attachTerms(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/loan-terms`, payload, "PUT");
  },
  overview() {
    return getJson(`${BASE_URL}/api/liabilities/overview`);
  },
  schedule(liabilityId) {
    return getJson(`${BASE_URL}/api/liabilities/${liabilityId}/schedule`);
  },
  // Gợi ý gốc / lãi / tổng của kỳ chưa trả sớm nhất; date (YYYY-MM-DD) mặc định hôm nay.
  suggestion(liabilityId, date) {
    const q = date ? `?date=${date}` : "";
    return getJson(`${BASE_URL}/api/liabilities/${liabilityId}/payment-suggestion${q}`);
  },
  pay(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/loan-payment`,
      { ...payload, requestId: payload.requestId || newRequestId() });
  },
  updatePayment(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/loan-payment/update`,
      { ...payload, requestId: payload.requestId || newRequestId() });
  },
  prepay(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/prepayment`,
      { ...payload, requestId: payload.requestId || newRequestId() });
  },
  changeRate(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/rates`, payload);
  },
  changeInstallmentPrincipal(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/installment-principal`, payload);
  },
  // confirmAdjustment = false: chỉ trả chênh lệch; true (kèm reason): ghi điều chỉnh.
  reconcile(liabilityId, payload) {
    return sendJson(`${BASE_URL}/api/liabilities/${liabilityId}/reconcile`, payload);
  },
};

// ==================== THU CHI CỐ ĐỊNH (005) ====================
export const recurringApi = {
  // Danh sách mục cố định; includeArchived = true để xem cả mục đã lưu trữ.
  list(includeArchived = false) {
    return getJson(`${BASE_URL}/api/recurring-items?includeArchived=${includeArchived}`);
  },
  // Xem trước số tiền các tháng tới (không lưu): { patternType, fixedAmount, startMonth, cycleAmounts, fromMonth?, months? }
  preview(payload) {
    return sendJson(`${BASE_URL}/api/recurring-items/preview`, payload);
  },
  create(payload) {
    return sendJson(`${BASE_URL}/api/recurring-items`, payload);
  },
  update(id, payload) {
    return sendJson(`${BASE_URL}/api/recurring-items/${id}`, payload, "PUT");
  },
  pause(id) {
    return sendJson(`${BASE_URL}/api/recurring-items/${id}/pause`, {});
  },
  resume(id) {
    return sendJson(`${BASE_URL}/api/recurring-items/${id}/resume`, {});
  },
  // Trả { result: "DELETED" | "ARCHIVED" }
  remove(id) {
    return fetch(`${BASE_URL}/api/recurring-items/${id}`, {
      method: "DELETE",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // Gợi ý đang chờ: không có month = mọi tháng (khu gợi ý trên Home); có month = của tháng đó.
  suggestions(month) {
    const q = month ? `?month=${month}` : "";
    return getJson(`${BASE_URL}/api/recurring-suggestions${q}`);
  },
  // requestId nên sinh một lần khi mở hộp thoại để gửi lại không ghi trùng.
  accept(payload) {
    return sendJson(`${BASE_URL}/api/recurring-suggestions/accept`,
      { ...payload, requestId: payload.requestId || newRequestId() });
  },
  skip(payload) {
    return sendJson(`${BASE_URL}/api/recurring-suggestions/skip`, payload);
  },
  unskip(payload) {
    return sendJson(`${BASE_URL}/api/recurring-suggestions/unskip`, payload);
  },
};

// /api/auto-configs giữ định dạng cũ (không bọc ApiResponse): parseResponse trả JSON thô.
export const autoConfigApi = {
  // 009: danh sách cấu hình của gia đình đăng nhập (kèm liabilityName, liabilityStatus).
  list() {
    return getJson(`${BASE_URL}/api/auto-configs`);
  },
  // 009: { type: "SHOPEE", liabilityId, enabled } — tạo hoặc cập nhật.
  upsert(payload) {
    return sendJson(`${BASE_URL}/api/auto-configs`, payload);
  },
  toggleAutoAddLiability(configId, enabled) {
    return fetch(`${BASE_URL}/api/auto-configs/${configId}/toggle?enabled=${enabled}`, {
      method: "PATCH",
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
};

// 011: hoàn trả tạm ứng theo từng giao dịch (contracts/api.md §B). getJson / sendJson khai báo phía dưới,
// chỉ dùng khi gọi hàm (sau khi module đã nạp xong).
export const advanceApi = {
  findByAccountFrom(accountId) {
    return fetch(`${BASE_URL}/api/transactions/findByAccountFrom?accountFrom=${accountId}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  // Khoản tạm ứng kèm trạng thái; filter: OPEN (mặc định) | PAID | ALL. summary luôn tính trên mọi khoản.
  items(accountId, filter = "OPEN") {
    return getJson(`${BASE_URL}/api/advances/${accountId}/items?filter=${encodeURIComponent(filter)}`);
  },
  // Các lần hoàn trả đã trả cho một khoản (chọn tay và tự phân bổ).
  itemRepayments(accountId, itemType, itemId) {
    return getJson(`${BASE_URL}/api/advances/${accountId}/items/${itemType}/${itemId}/repayments`);
  },
  // { requestId, fromAccountId, date, note?, lines: [{ itemType, itemId, amount }] } → trạng thái sau khi ghi.
  repay(accountId, payload) {
    return sendJson(`${BASE_URL}/api/advances/${accountId}/repay`, payload);
  },
  // Phân bổ của các giao dịch đi vào tài khoản tạm ứng trong tháng: { month, byTransaction: { [txId]: … } }.
  monthRepayments(month) {
    return getJson(`${BASE_URL}/api/advances/repayments?month=${encodeURIComponent(month)}`);
  },
};

// ==================== 008: DASHBOARD BIỂU ĐỒ ====================
// Số liệu biểu đồ: một batch truy vấn chỉ số cho cả trang (contracts/api.md §B).
export const analyticsApi = {
  catalog() {
    return fetch(`${BASE_URL}/api/analytics/catalog`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  query(queries) {
    return sendJson(`${BASE_URL}/api/analytics/query`, { queries });
  },
};

// Cấu hình dashboard chung của gia đình (contracts/api.md §C). Lưu kèm baseVersion; lệch phiên bản
// trả 409 DASHBOARD_CONFIG_CONFLICT với err.data = bản hiện tại.
export const dashboardConfigApi = {
  get() {
    return fetch(`${BASE_URL}/api/dashboard-config`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  version() {
    return fetch(`${BASE_URL}/api/dashboard-config/version`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  save({ baseVersion, content, action = "SAVE" }) {
    return sendJson(`${BASE_URL}/api/dashboard-config`, { baseVersion, content, action }, "PUT");
  },
  revisions(limit = 20) {
    return fetch(`${BASE_URL}/api/dashboard-config/revisions?limit=${limit}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  revision(version) {
    return fetch(`${BASE_URL}/api/dashboard-config/revisions/${version}`, {
      headers: { ...getAuthHeaders() },
    }).then(parseResponse);
  },
  restore({ baseVersion, version }) {
    return sendJson(`${BASE_URL}/api/dashboard-config/restore`, { baseVersion, version });
  },
};
