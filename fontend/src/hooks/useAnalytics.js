import { useCallback, useEffect, useRef, useState } from "react";
import { analyticsApi } from "@/api/api";

const MAX_BATCH = 60;

/** Khóa ổn định của một truy vấn (bỏ id) để nhớ kết quả trong phiên. */
export function queryKey(q) {
  const { id, ...rest } = q;
  return JSON.stringify(rest, Object.keys(rest).sort());
}

/**
 * 008 T017 (research R3, R11): gom truy vấn của mọi ô đang hiện thành MỘT lời gọi analyticsApi.query
 * (tách 60 truy vấn / lần nếu nhiều hơn), nhớ kết quả theo khóa trong phiên.
 *
 * requests: [{ widgetId, queries: AnalyticsQuery[] }]
 * Trả: { resultsById: { [widgetId]: AnalyticsResult[] }, loadingIds:Set, errorById, staleIds:Set, refetch }
 *
 * Mất kết nối (offline hoặc lỗi mạng): giữ kết quả đang có, đánh dấu stale; có mạng lại thì tự tải lại.
 */
export function useAnalytics(requests) {
  const cache = useRef(new Map()); // queryKey -> AnalyticsResult
  const [version, setVersion] = useState(0);
  const [loadingKeys, setLoadingKeys] = useState(new Set());
  const [networkError, setNetworkError] = useState(null);
  const [staleKeys, setStaleKeys] = useState(new Set());
  const inflight = useRef(new Set());

  const signature = JSON.stringify(requests.map((r) => r.queries.map(queryKey)));

  const load = useCallback(async (force = false) => {
    const wanted = [];
    const seen = new Set();
    for (const r of requests) {
      for (const q of r.queries) {
        const k = queryKey(q);
        if (seen.has(k) || inflight.current.has(k)) continue;
        seen.add(k);
        if (force || !cache.current.has(k)) wanted.push({ ...q, id: `q${wanted.length}`, __key: k });
      }
    }
    if (!wanted.length) return;
    const keys = wanted.map((q) => q.__key);
    keys.forEach((k) => inflight.current.add(k));
    setLoadingKeys((s) => new Set([...s, ...keys]));
    try {
      for (let i = 0; i < wanted.length; i += MAX_BATCH) {
        const chunk = wanted.slice(i, i + MAX_BATCH);
        const res = await analyticsApi.query(chunk.map(({ __key, ...q }) => q));
        const byId = new Map((res?.results || []).map((r) => [r.id, r]));
        chunk.forEach((q) => cache.current.set(q.__key, byId.get(q.id) || {
          status: "ERROR", error: { code: "ANALYTICS_QUERY_FAILED", message: "Không có kết quả" },
        }));
      }
      setNetworkError(null);
      setStaleKeys((s) => {
        const next = new Set(s);
        keys.forEach((k) => next.delete(k));
        return next;
      });
    } catch (e) {
      const offline = typeof navigator !== "undefined" && navigator.onLine === false;
      if (offline || !e.code) {
        // Lỗi mạng: giữ kết quả cũ (nếu có) và đánh dấu "chưa cập nhật".
        setStaleKeys((s) => new Set([...s, ...keys]));
      }
      setNetworkError(e);
    } finally {
      keys.forEach((k) => inflight.current.delete(k));
      setLoadingKeys((s) => {
        const next = new Set(s);
        keys.forEach((k) => next.delete(k));
        return next;
      });
      setVersion((v) => v + 1);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature]);

  useEffect(() => { load(false); }, [load]);

  // Có mạng lại: tải lại các truy vấn đang "chưa cập nhật".
  useEffect(() => {
    const onOnline = () => {
      staleKeys.forEach((k) => cache.current.delete(k));
      load(false);
    };
    const onOffline = () => {
      const all = requests.flatMap((r) => r.queries.map(queryKey));
      setStaleKeys(new Set(all));
    };
    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    return () => {
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [load, staleKeys, signature]);

  const resultsById = {};
  const loadingIds = new Set();
  const staleIds = new Set();
  const errorById = {};
  for (const r of requests) {
    const keys = r.queries.map(queryKey);
    const results = keys.map((k) => cache.current.get(k));
    if (keys.some((k) => loadingKeys.has(k)) && results.some((x) => !x)) loadingIds.add(r.widgetId);
    if (keys.some((k) => staleKeys.has(k))) staleIds.add(r.widgetId);
    if (results.every(Boolean)) resultsById[r.widgetId] = results;
    else if (networkError && !keys.some((k) => loadingKeys.has(k))) errorById[r.widgetId] = networkError;
  }

  const refetch = useCallback((widgetId) => {
    const r = requests.find((x) => x.widgetId === widgetId);
    if (r) r.queries.forEach((q) => cache.current.delete(queryKey(q)));
    else cache.current.clear();
    load(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [load, signature]);

  return { resultsById, loadingIds, errorById, staleIds, refetch, version };
}
