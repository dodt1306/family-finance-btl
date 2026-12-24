import { useCallback, useEffect, useRef, useState } from "react";
import { gmailApi } from "@/api/api";

const POLL_MS = 2_000;
const MAX_MS = 5 * 60_000;

/**
 * 009 R6: theo dõi lượt đồng bộ đang chạy. track(run, { onDone }) hỏi getRun mỗi 2 giây khi status RUNNING,
 * tối đa 5 phút. Nhiều lượt cùng lúc theo runId. Dừng khi unmount.
 * runsById: { [runId]: SyncRunDTO mới nhất }.
 */
export default function useSyncRunPoller() {
  const [runsById, setRunsById] = useState({});
  const timers = useRef({});
  const alive = useRef(true);

  useEffect(() => {
    alive.current = true;
    const t = timers.current;
    return () => {
      alive.current = false;
      Object.values(t).forEach(clearTimeout);
    };
  }, []);

  const track = useCallback((run, { onDone } = {}) => {
    if (!run?.id) return;
    const runId = run.id;
    const startedAt = Date.now();
    setRunsById((m) => ({ ...m, [runId]: run }));
    clearTimeout(timers.current[runId]);

    const finish = (latest) => {
      delete timers.current[runId];
      onDone?.(latest);
    };

    const tick = async () => {
      if (!alive.current) return;
      let latest = null;
      try {
        latest = await gmailApi.getRun(runId);
      } catch {
        latest = null; // lỗi mạng tạm thời: thử lại ở nhịp sau
      }
      if (!alive.current) return;
      if (latest) setRunsById((m) => ({ ...m, [runId]: latest }));
      if (latest && latest.status !== "RUNNING") return finish(latest);
      if (Date.now() - startedAt > MAX_MS) return finish(latest || run);
      timers.current[runId] = setTimeout(tick, POLL_MS);
    };

    if (run.status !== "RUNNING") {
      finish(run);
      return;
    }
    timers.current[runId] = setTimeout(tick, POLL_MS);
  }, []);

  return { runsById, track };
}
