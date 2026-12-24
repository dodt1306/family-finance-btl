import { useCallback, useEffect, useRef, useState } from "react";
import { dashboardConfigApi } from "@/api/api";
import { buildDefaultConfig } from "@/constants/dashboardTemplates";
import { migrateConfig } from "@/utils/migrateConfig";
import { describeApiError } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { useAuth } from "@/contexts/AuthContext";
import { useNavigation } from "@/contexts/NavigationContext";

const POLL_MS = 30_000;

/**
 * 008 T063 / T078 / T079: cấu hình dashboard chung của gia đình.
 * - Tải từ server; chưa có → cấu hình mặc định (FR-033); luôn qua migrateConfig (FR-034).
 * - Chế độ chỉnh: bản nháp chỉ trong bộ nhớ; Lưu kèm baseVersion; Hủy về bản đã lưu (FR-028).
 * - Xung đột (409): giữ bản nháp, mở hộp thoại ghi đè / lấy bản mới (FR-031).
 * - Hỏi phiên bản mỗi 30 giây khi tab đang hiện và ngay khi tab hiện lại (FR-030, research R8).
 */
export function useDashboardConfig() {
  const toast = useToast();
  const { user } = useAuth();
  const { setLeaveGuard } = useNavigation();

  const [saved, setSaved] = useState(null);
  const [meta, setMeta] = useState({ version: 0, updatedBy: null, updatedAt: null });
  const [draft, setDraft] = useState(null);
  const [isEditing, setEditing] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [conflict, setConflict] = useState(null);       // DashboardConfigResponse hiện tại trên server
  const [newerVersion, setNewerVersion] = useState(null); // có bản mới khi đang chỉnh
  const [migrationNotes, setMigrationNotes] = useState({ dropped: [], replaced: [] });
  const [preview, setPreview] = useState(null);          // xem trước một phiên bản trong lịch sử (không lưu)

  const metaRef = useRef(meta);
  metaRef.current = meta;
  const editingRef = useRef(false);
  editingRef.current = isEditing;

  const isDirty = isEditing && draft !== null && JSON.stringify(draft) !== JSON.stringify(saved);

  const apply = useCallback((res) => {
    const base = res?.content ? res.content : buildDefaultConfig();
    const m = migrateConfig(base);
    setSaved(m.content);
    setMigrationNotes({ dropped: m.dropped, replaced: m.replaced });
    setMeta({ version: res?.version || 0, updatedBy: res?.updatedBy || null, updatedAt: res?.updatedAt || null });
    return m.content;
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      apply(await dashboardConfigApi.get());
    } catch (e) {
      setLoadError(describeApiError(e));
      // Vẫn hiển thị cấu hình mặc định để trang dùng được (FR-008).
      if (!saved) apply(null);
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apply]);

  useEffect(() => { load(); }, [load]);

  /* ---------------- Đồng bộ giữa các thành viên (FR-030) ---------------- */
  const checkVersion = useCallback(async () => {
    if (document.visibilityState !== "visible") return;
    try {
      const v = await dashboardConfigApi.version();
      if (!v || (v.version || 0) <= metaRef.current.version) return;
      if (editingRef.current) {
        setNewerVersion(v);
        return;
      }
      const res = await dashboardConfigApi.get();
      apply(res);
      const who = res?.updatedBy?.name;
      if (who && who !== user?.username) toast.info(`${who} vừa cập nhật dashboard`);
    } catch {
      // Lỗi mạng khi hỏi phiên bản: bỏ qua, lần sau hỏi lại.
    }
  }, [apply, toast, user]);

  useEffect(() => {
    const timer = setInterval(checkVersion, POLL_MS);
    const onVisible = () => { if (document.visibilityState === "visible") checkVersion(); };
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [checkVersion]);

  /* ---------------- Rời trang khi còn thay đổi chưa lưu (FR-028) ---------------- */
  useEffect(() => {
    const message = "Bạn có thay đổi chưa lưu trên dashboard. Rời trang và bỏ các thay đổi này?";
    // 009 R20: hỏi bằng hộp thoại của ứng dụng (Dashboard), không dùng hộp của trình duyệt.
    setLeaveGuard(isDirty ? { message } : null);
    const onBeforeUnload = (e) => {
      if (!isDirty) return undefined;
      e.preventDefault();
      e.returnValue = message;
      return message;
    };
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => {
      window.removeEventListener("beforeunload", onBeforeUnload);
      setLeaveGuard(null);
    };
  }, [isDirty, setLeaveGuard]);

  /* ---------------- Chỉnh sửa ---------------- */
  const startEdit = useCallback(() => {
    setPreview(null);
    setDraft(JSON.parse(JSON.stringify(saved)));
    setEditing(true);
    setNewerVersion(null);
    const { dropped, replaced } = migrationNotes;
    if (dropped.length || replaced.length) {
      const parts = [];
      if (dropped.length) parts.push(`${dropped.length} biểu đồ không còn được hỗ trợ đã bị bỏ (${dropped.join(", ")})`);
      if (replaced.length) parts.push(`${replaced.length} thiết lập được đưa về mặc định`);
      toast.warning(`${parts.join("; ")}. Bấm Lưu để cập nhật cấu hình.`);
    }
  }, [saved, migrationNotes, toast]);

  const updateDraft = useCallback((fn) => setDraft((d) => fn(JSON.parse(JSON.stringify(d)))), []);

  const cancel = useCallback(() => {
    setDraft(null);
    setEditing(false);
    setConflict(null);
    if (newerVersion) {
      setNewerVersion(null);
      load();
    }
  }, [newerVersion, load]);

  const write = useCallback(async ({ baseVersion, content, action = "SAVE" }) => {
    setSaving(true);
    try {
      const res = await dashboardConfigApi.save({ baseVersion, content, action });
      apply(res);
      setDraft(null);
      setEditing(false);
      setConflict(null);
      setNewerVersion(null);
      toast.success(action === "RESET_DEFAULT" ? "Đã khôi phục cấu hình mặc định" : "Đã lưu dashboard cho cả gia đình");
      return true;
    } catch (e) {
      if (e.code === "DASHBOARD_CONFIG_CONFLICT") {
        setConflict({ server: e.data, content, action });
      } else {
        toast.error(describeApiError(e));
      }
      return false;
    } finally {
      setSaving(false);
    }
  }, [apply, toast]);

  const save = useCallback(() => write({ baseVersion: meta.version, content: draft }), [write, meta.version, draft]);

  const resetDefault = useCallback(
    () => write({ baseVersion: meta.version, content: buildDefaultConfig(), action: "RESET_DEFAULT" }),
    [write, meta.version],
  );

  /** Hộp thoại xung đột: ghi đè bằng bản của tôi, hoặc bỏ thay đổi và lấy bản mới. */
  const resolveConflict = useCallback(async (choice) => {
    if (!conflict) return;
    if (choice === "dismiss") {
      // Giữ bản nháp; lần Lưu sau vẫn dựa trên phiên bản cũ nên sẽ hỏi lại.
      setConflict(null);
      return;
    }
    if (choice === "overwrite") {
      await write({ baseVersion: conflict.server?.version || 0, content: conflict.content, action: conflict.action });
    } else {
      apply(conflict.server);
      setDraft(null);
      setEditing(false);
      setConflict(null);
      setNewerVersion(null);
    }
  }, [conflict, write, apply]);

  const restore = useCallback(async (version) => {
    setSaving(true);
    try {
      const res = await dashboardConfigApi.restore({ baseVersion: meta.version, version });
      apply(res);
      setPreview(null);
      toast.success(`Đã khôi phục phiên bản ${version}`);
      return true;
    } catch (e) {
      if (e.code === "DASHBOARD_CONFIG_CONFLICT") {
        apply(e.data);
        toast.warning("Cấu hình vừa được thành viên khác lưu. Đã tải bản mới; hãy chọn lại phiên bản cần khôi phục.");
      } else {
        toast.error(describeApiError(e));
      }
      return false;
    } finally {
      setSaving(false);
    }
  }, [apply, meta.version, toast]);

  const showPreview = useCallback((content) => {
    setPreview(content ? migrateConfig(content).content : null);
  }, []);

  const current = preview || (isEditing ? draft : saved);

  return {
    config: current, saved, draft, meta, isEditing, isDirty, loading, loadError, saving, conflict, newerVersion,
    preview: Boolean(preview), startEdit, updateDraft, cancel, save, resetDefault, resolveConflict, restore,
    showPreview, reload: load,
  };
}
