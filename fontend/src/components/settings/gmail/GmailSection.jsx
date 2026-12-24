import { useEffect, useRef, useState } from "react";
import { ConfirmDialog, ErrorState, SkeletonList } from "@/components/manage";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { oauthResultToast } from "@/utils/gmailStatus";
import useGmailLinks, { takeReconnect } from "@/hooks/useGmailLinks";
import GmailOverviewBar from "./GmailOverviewBar";
import GmailEmptyState from "./GmailEmptyState";
import GmailLinkCard from "./GmailLinkCard";
import ConnectConfirmDialog from "./ConnectConfirmDialog";
import LinkLabelModal from "./LinkLabelModal";
import FailedEmailsPanel from "./FailedEmailsPanel";
import SyncSettingsForm from "./SyncSettingsForm";
import SyncLogPanel from "./SyncLogPanel";

/**
 * 009: mục "Kết nối Gmail" của trang Cài đặt (US1–US3).
 * gmailResult / linkId: kết quả liên kết khi Google trả về — hiện toast đúng một lần, làm nổi thẻ vừa liên kết.
 * onChanged: sau mỗi thao tác (cập nhật dấu cảnh báo trên menu); onAttentionCount: số trên danh mục mục.
 */
export default function GmailSection({ gmailResult, linkId, onChanged, onAttentionCount }) {
  const toast = useToast();
  const g = useGmailLinks({ onChanged });
  const [connectFor, setConnectFor] = useState(null); // { link? } — hộp xác nhận phạm vi quyền
  const [renaming, setRenaming] = useState(null);
  const [unlinking, setUnlinking] = useState(null);
  const [highlightId, setHighlightId] = useState(null);
  const [logLinkFilter, setLogLinkFilter] = useState(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [syncingAll, setSyncingAll] = useState(false);
  const resultShown = useRef(false);
  const logRef = useRef(null);

  // Số trên danh mục mục Gmail = việc cần xử lý.
  useEffect(() => {
    onAttentionCount?.(g.overview?.actionRequired?.total || 0);
  }, [g.overview, onAttentionCount]);

  // Nhật ký / email lỗi tải lại khi danh sách thẻ đổi (sau đồng bộ, thử lại, hủy liên kết...).
  useEffect(() => {
    setReloadKey((k) => k + 1);
  }, [g.links]);

  // Kết quả quay về từ Google: chờ danh sách tải xong rồi hiện đúng một lần.
  // EMAIL_MISMATCH không có linkId trên URL: lấy thẻ đang kết nối lại đã ghi trước khi sang Google (T102).
  useEffect(() => {
    if (!gmailResult || resultShown.current || !g.loadedOnce) return;
    resultShown.current = true;
    const reconnectId = takeReconnect();
    const link = linkId ? g.links.find((l) => l.id === linkId) : null;
    const card = reconnectId ? g.links.find((l) => l.id === reconnectId) : null;
    const t = oauthResultToast(gmailResult, { email: link?.email, cardEmail: card?.email });
    if (t) toast.show(t);
    const target = link || (gmailResult === "EMAIL_MISMATCH" ? card : null);
    if (target) setHighlightId(target.id);
    onChanged?.();
  }, [gmailResult, linkId, g.loadedOnce, g.links, toast, onChanged]);

  const startGoogle = async () => {
    const target = connectFor?.link;
    try {
      if (target) await g.reconnect(target.id);
      else await g.connect();
    } catch (e) {
      setConnectFor(null);
      toast.error(describeApiError(e));
    }
  };

  const confirmUnlink = async () => {
    const link = unlinking;
    const revoked = await g.unlink(link.id);
    setUnlinking(null);
    if (revoked) toast.success(`Đã hủy liên kết ${link.email || "Gmail"}.`);
    else toast.warning("Đã hủy liên kết. Google không phản hồi: bạn có thể tự thu hồi quyền trong trang quản lý tài khoản Google.");
  };

  const syncAll = async () => {
    setSyncingAll(true);
    try {
      await g.syncAll();
    } finally {
      setSyncingAll(false);
    }
  };

  const showLog = (link) => {
    setLogLinkFilter(link.id);
    setTimeout(() => logRef.current?.scrollIntoView({ behavior: "smooth", block: "start" }), 50);
  };

  if (g.loading && !g.loadedOnce) return <SkeletonList cards={4} rows={2} />;
  if (g.error && !g.loadedOnce) return <ErrorState message={g.error} onRetry={() => g.reload()} />;

  const configured = g.overview?.configured !== false;
  const openConnect = () => setConnectFor({});

  return (
    <div className="space-y-4">
      {g.error && <ErrorState message={g.error} onRetry={() => g.reload()} />}

      {g.links.length === 0 ? (
        <GmailEmptyState configured={configured} onConnect={openConnect} />
      ) : (
        <>
          <GmailOverviewBar overview={g.overview} onConnect={openConnect} onSyncAll={syncAll} syncingAll={syncingAll} />
          {!configured && (
            <p className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-2 text-sm text-amber-800">
              Máy chủ chưa cấu hình kết nối Google: không liên kết hay kết nối lại được Gmail.
            </p>
          )}
          <div className="space-y-3">
            {g.links.map((link) => (
              <GmailLinkCard
                key={link.id}
                link={link}
                highlight={highlightId === link.id}
                running={g.runningByLink[link.id]}
                recentResult={g.recentResults[link.id]}
                onReconnect={(l) => setConnectFor({ link: l })}
                onRename={setRenaming}
                onUnlink={setUnlinking}
                onSync={(l) => g.syncLink(l.id)}
                onPause={(l, paused) => g.pause(l.id, paused)}
                onShowLog={showLog}
              />
            ))}
          </div>
        </>
      )}

      <FailedEmailsPanel reloadKey={reloadKey} onChanged={g.changed} />

      {g.links.length > 0 && (
        <>
          <SyncSettingsForm onSaved={g.changed} />
          <SyncLogPanel ref={logRef} links={g.links} linkFilter={logLinkFilter}
            onLinkFilter={setLogLinkFilter} reloadKey={reloadKey} />
        </>
      )}

      <ConnectConfirmDialog
        open={Boolean(connectFor)}
        reconnectEmail={connectFor?.link?.email}
        onCancel={() => setConnectFor(null)}
        onConfirm={startGoogle}
      />
      <LinkLabelModal link={renaming} onClose={() => setRenaming(null)} onSave={g.rename} />
      <ConfirmDialog
        open={Boolean(unlinking)}
        title="Hủy liên kết Gmail?"
        description={`Dừng đọc email từ ${unlinking?.email || "hộp thư này"}. Các đơn đã nhập vẫn được giữ nguyên.`}
        confirmLabel="Hủy liên kết"
        cancelLabel="Giữ lại"
        tone="danger"
        onCancel={() => setUnlinking(null)}
        onConfirm={confirmUnlink}
      />
    </div>
  );
}
