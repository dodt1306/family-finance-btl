import { useCallback, useEffect, useRef, useState } from "react";
import { gmailApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import useSyncRunPoller from "@/hooks/useSyncRunPoller";

/**
 * 009 T102: thẻ đang "Kết nối lại" khi sang Google. Callback không đặt linkId lên URL với EMAIL_MISMATCH, nên ghi tạm
 * vào sessionStorage để thông báo nêu đúng địa chỉ cần chọn. Lỗi storage (chế độ riêng tư...) bị bỏ qua.
 */
const RECONNECT_KEY = "gmail.reconnectLinkId";

/** Nhớ liên kết đang kết nối lại trước khi sang trang Google. */
export function rememberReconnect(linkId) {
  try {
    if (linkId) sessionStorage.setItem(RECONNECT_KEY, String(linkId));
    else sessionStorage.removeItem(RECONNECT_KEY);
  } catch {
    /* không lưu được: thông báo dùng câu chung */
  }
}

/** Đọc rồi xóa thẻ đang kết nối lại; null nếu không có. */
export function takeReconnect() {
  try {
    const v = sessionStorage.getItem(RECONNECT_KEY);
    sessionStorage.removeItem(RECONNECT_KEY);
    return Number(v) || null;
  } catch {
    return null;
  }
}

/** Câu tóm tắt một lượt đồng bộ đã xong (dùng cho toast). */
export function summarizeRun(run) {
  if (!run) return "";
  const base = `Tìm thấy ${run.foundCount ?? 0} · Đơn mới ${run.createdCount ?? 0} · Bỏ qua ${run.skippedCount ?? 0} · Lỗi ${run.failedCount ?? 0}`;
  return run.error?.message ? `${base}. ${run.error.message}` : base;
}

/**
 * 009 T052 / T069 / T076: danh sách liên kết Gmail + tổng quan, và các thao tác trên liên kết.
 * Mỗi thao tác xong: tải lại và gọi onChanged (cập nhật dấu cảnh báo trên menu).
 */
export default function useGmailLinks({ onChanged } = {}) {
  const toast = useToast();
  const [links, setLinks] = useState([]);
  const [overview, setOverview] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [loadedOnce, setLoadedOnce] = useState(false);
  // linkId → SyncRunDTO của lượt vừa xong, hiện tóm tắt trong thẻ 10 giây.
  const [recentResults, setRecentResults] = useState({});
  const { runsById, track } = useSyncRunPoller();
  const onChangedRef = useRef(onChanged);
  onChangedRef.current = onChanged;

  const reload = useCallback(async ({ silent = false } = {}) => {
    if (!silent) setLoading(true);
    try {
      const [list, ov] = await Promise.all([gmailApi.listLinks(), gmailApi.overview()]);
      setLinks(Array.isArray(list) ? list : []);
      setOverview(ov || null);
      setError(null);
    } catch (e) {
      setError(describeApiError(e) || "Không tải được danh sách Gmail.");
    } finally {
      setLoading(false);
      setLoadedOnce(true);
    }
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  const changed = useCallback(async () => {
    await reload({ silent: true });
    onChangedRef.current?.();
  }, [reload]);

  // Chuyển sang màn hình đồng ý của Google (URL do backend trả).
  const goToGoogle = useCallback(async (purpose, linkId) => {
    const { authUrl } = await gmailApi.startOAuth(purpose, linkId);
    rememberReconnect(purpose === "RECONNECT" ? linkId : null);
    window.location.assign(authUrl);
  }, []);

  const connect = useCallback(() => goToGoogle("CONNECT"), [goToGoogle]);
  const reconnect = useCallback((linkId) => goToGoogle("RECONNECT", linkId), [goToGoogle]);

  const rename = useCallback(async (id, label) => {
    await gmailApi.updateLink(id, { label: (label || "").trim() });
    toast.success("Đã đổi nhãn.");
    await changed();
  }, [changed, toast]);

  const pause = useCallback(async (id, paused) => {
    try {
      await gmailApi.updateLink(id, { paused });
      toast.success(paused ? "Đã tạm dừng đồng bộ tự động hộp thư này." : "Đã tiếp tục đồng bộ tự động.");
      await changed();
    } catch (e) {
      toast.error(describeApiError(e));
    }
  }, [changed, toast]);

  const unlink = useCallback(async (id) => {
    const res = await gmailApi.unlink(id);
    await changed();
    return res?.revoked !== false;
  }, [changed]);

  const showResult = useCallback((run) => {
    if (!run?.linkId) return;
    setRecentResults((m) => ({ ...m, [run.linkId]: run }));
    setTimeout(() => {
      setRecentResults((m) => {
        if (m[run.linkId]?.id !== run.id) return m;
        const next = { ...m };
        delete next[run.linkId];
        return next;
      });
    }, 10_000);
  }, []);

  const onRunDone = useCallback((run) => {
    showResult(run);
    const mailbox = run?.mailboxEmail ? `${run.mailboxEmail}: ` : "";
    if (run?.status === "FAILED") toast.error(`${mailbox}${run.error?.message || "Đồng bộ không thành công."}`);
    else if (run?.status === "RUNNING") toast.info(`${mailbox}Đồng bộ vẫn đang chạy, kết quả sẽ có trong nhật ký.`);
    else toast.success(`${mailbox}${summarizeRun(run)}`);
    changed();
  }, [changed, showResult, toast]);

  const startTracking = useCallback((run) => {
    if (run?.joined) toast.info("Hộp thư đang được đồng bộ, đang chờ kết quả.");
    track(run, { onDone: onRunDone });
    reload({ silent: true });
  }, [onRunDone, reload, toast, track]);

  const syncLink = useCallback(async (id) => {
    try {
      const run = await gmailApi.syncLink(id);
      startTracking(run);
    } catch (e) {
      toast.error(describeApiError(e));
    }
  }, [startTracking, toast]);

  const syncAll = useCallback(async () => {
    try {
      const res = await gmailApi.syncAll();
      (res?.runs || []).forEach(startTracking);
      (res?.skipped || []).forEach((s) => {
        const l = links.find((x) => x.id === s.linkId);
        toast.warning(`${l?.email || "Một hộp thư"}: ${s.reason?.message || "bỏ qua"}`);
      });
      if (!res?.runs?.length && !res?.skipped?.length) toast.info("Chưa có Gmail nào để đồng bộ.");
    } catch (e) {
      toast.error(describeApiError(e));
    }
  }, [links, startTracking, toast]);

  // Liên kết đang có lượt chạy (theo dõi được ở client) → { [linkId]: SyncRunDTO }.
  const runningByLink = {};
  Object.values(runsById).forEach((r) => {
    if (r?.status === "RUNNING" && r.linkId != null) runningByLink[r.linkId] = r;
  });

  return {
    links, overview, loading, error, loadedOnce, reload, changed,
    connect, reconnect, rename, pause, unlink, syncLink, syncAll,
    runningByLink, recentResults,
  };
}
