import { useCallback, useEffect, useState } from "react";
import { familyApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { useAuth } from "@/contexts/AuthContext";

/**
 * 010 (US3, US4): dữ liệu mục Gia đình: thông tin gia đình, thành viên, lời mời đang chờ (Quản trị), nhật ký.
 * Thao tác thành công thì tải lại; đổi vai trò của chính mình thì làm mới quyền (FR-033).
 */
export default function useFamily() {
  const { user, refresh: refreshMe } = useAuth();
  const [family, setFamily] = useState(null);
  const [members, setMembers] = useState([]);
  const [invitations, setInvitations] = useState([]);
  const [activities, setActivities] = useState([]);
  const [nextBefore, setNextBefore] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [loadingMore, setLoadingMore] = useState(false);

  const loadActivities = useCallback(async () => {
    try {
      const page = await familyApi.activities({ size: 20 });
      setActivities(page?.items || []);
      setNextBefore(page?.nextBefore ?? null);
    } catch {
      setActivities([]);
      setNextBefore(null);
    }
  }, []);

  const reload = useCallback(async () => {
    setError(null);
    try {
      const [f, m] = await Promise.all([familyApi.current(), familyApi.members()]);
      setFamily(f);
      setMembers(Array.isArray(m) ? m : []);
      if (f?.myRole === "ADMIN") {
        const inv = await familyApi.invitations().catch(() => []);
        setInvitations(Array.isArray(inv) ? inv : []);
      } else {
        setInvitations([]);
      }
      await loadActivities();
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [loadActivities]);

  useEffect(() => {
    reload();
  }, [reload]);

  const loadMore = useCallback(async () => {
    if (nextBefore == null) return;
    setLoadingMore(true);
    try {
      const page = await familyApi.activities({ before: nextBefore, size: 20 });
      setActivities((list) => [...list, ...(page?.items || [])]);
      setNextBefore(page?.nextBefore ?? null);
    } finally {
      setLoadingMore(false);
    }
  }, [nextBefore]);

  const after = useCallback(async (fn) => {
    const res = await fn();
    await reload();
    return res;
  }, [reload]);

  const isAdmin = family?.myRole === "ADMIN";

  return {
    family,
    members,
    invitations,
    activities,
    hasMoreActivities: nextBefore != null,
    loadingMore,
    loading,
    error,
    isAdmin,
    reload,
    loadMore,
    createInvitation: (payload) => after(() => familyApi.createInvitation(payload)),
    revokeInvitation: (id) => after(() => familyApi.revokeInvitation(id)),
    rename: (name) => after(() => familyApi.rename(name)),
    changeRole: async (userId, role) => {
      const res = await after(() => familyApi.changeRole(userId, role));
      if (userId === user?.id) await refreshMe().catch(() => {});
      return res;
    },
    removeMember: (userId) => after(() => familyApi.removeMember(userId)),
    leave: () => familyApi.leave(),
  };
}
