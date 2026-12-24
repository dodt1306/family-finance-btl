import { useCallback, useEffect, useMemo, useState } from "react";
import { ArrowLeftRight, CalendarClock, Landmark, Plus, Scale, Wallet, WalletCards } from "lucide-react";
import { accountApi } from "@/api/api";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError, isVersionConflict } from "@/utils/apiErrors";
import { matchesQuery } from "@/utils/text";
import { fmtDate } from "@/utils/loan";
import {
  ActionMenu, ConfirmDialog, EmptyState, ErrorState, FilterSelect, GroupSection, Money, PageHeader,
  SkeletonList, StatCard, StatusBadge, Toolbar,
} from "@/components/manage";
import AccountFormModal from "@/components/accounts/AccountFormModal";
import TransferModal from "@/components/accounts/TransferModal";
import AccountDetailPanel from "@/components/accounts/AccountDetailPanel";
import SavingsInfoModal from "@/components/accounts/SavingsInfoModal";
import SettleSavingsModal from "@/components/accounts/SettleSavingsModal";
import { ACCOUNT_TYPES } from "@/components/accounts/accountTypes";

/**
 * Trang "Tài khoản" (spec 007 US1, US2, US5): tổng tài sản / tạm ứng / dư nợ / tài sản ròng, tài khoản nhóm
 * theo loại, thêm / sửa / đóng / mở lại / xóa, lịch sử + chuyển tiền, thông tin và tất toán sổ tiết kiệm.
 */
export default function AccountsPage({ openAccountId } = {}) {
  const toast = useToast();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState("");
  const [showClosed, setShowClosed] = useState(false);

  const [form, setForm] = useState(null);          // { account? }
  const [transfer, setTransfer] = useState(null);  // { from? }
  const [detail, setDetail] = useState(null);
  const [savingsEdit, setSavingsEdit] = useState(null);
  const [settle, setSettle] = useState(null);
  const [confirm, setConfirm] = useState(null);    // { title, description, label, run }
  const [reloadKey, setReloadKey] = useState(0);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await accountApi.overview({ includeClosed: showClosed }));
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [showClosed]);

  useEffect(() => { load(); }, [load]);

  // 008 FR-009: mở từ trang Biểu đồ thì mở luôn bảng chi tiết tài khoản.
  useEffect(() => {
    if (!openAccountId || !data) return;
    const found = data.groups?.flatMap((g) => g.accounts).find((a) => a.id === openAccountId);
    if (found) setDetail(found);
  }, [openAccountId, data]);

  const refresh = useCallback(() => { load(); setReloadKey((k) => k + 1); }, [load]);

  // Lỗi khi thao tác: xung đột phiên bản -> tải lại, lỗi khác -> ném để hộp xác nhận hiện.
  const act = async (fn, success) => {
    try {
      await fn();
      toast.success(success);
      setConfirm(null);
      refresh();
    } catch (e) {
      if (isVersionConflict(e)) {
        toast.info("Dữ liệu đã thay đổi bởi người khác, đã tải lại.");
        setConfirm(null);
        refresh();
        return;
      }
      throw e;
    }
  };

  const groups = useMemo(() => (data?.groups || [])
    .filter((g) => !typeFilter || g.type === typeFilter)
    .map((g) => ({ ...g, accounts: g.accounts.filter((a) => matchesQuery(query, a.name, a.note, a.savings?.depositNo)) }))
    .filter((g) => g.accounts.length > 0), [data, typeFilter, query]);

  const dueSoon = useMemo(() => (data?.groups || []).flatMap((g) => g.accounts)
    .filter((a) => !a.closed && ["DUE_SOON", "MATURED"].includes(a.savings?.maturityStatus)).length, [data]);

  const menuFor = (a) => [
    { label: "Xem lịch sử", onClick: () => setDetail(a) },
    { label: "Chuyển tiền", onClick: () => setTransfer({ from: a.id }), hidden: a.closed },
    { label: "Sửa", onClick: () => setForm({ account: a }) },
    { label: "Thông tin sổ", onClick: () => setSavingsEdit(a), hidden: a.type !== "SAVINGS" || a.closed },
    { label: "Tất toán", onClick: () => setSettle(a), hidden: a.type !== "SAVINGS" || a.closed },
    {
      label: "Đóng tài khoản", hidden: a.closed,
      onClick: () => setConfirm({
        title: `Đóng tài khoản "${a.name}"?`,
        description: "Tài khoản đã đóng không hiện trong các ô chọn khi ghi giao dịch. Lịch sử được giữ nguyên và bạn có thể mở lại.",
        label: "Đóng tài khoản",
        run: () => act(() => accountApi.close(a.id, a.version), "Đã đóng tài khoản"),
      }),
    },
    { label: "Mở lại", hidden: !a.closed, onClick: () => act(() => accountApi.reopen(a.id, a.version), "Đã mở lại tài khoản").catch((e) => toast.error(describeApiError(e))) },
    {
      label: "Xóa", danger: true,
      onClick: () => setConfirm({
        title: `Xóa tài khoản "${a.name}"?`,
        description: "Chỉ xóa được tài khoản chưa từng có giao dịch. Thao tác này không hoàn tác được.",
        label: "Xóa",
        run: () => act(() => accountApi.remove(a.id, a.version), "Đã xóa tài khoản"),
      }),
    },
  ];

  return (
    <div className="mx-auto max-w-7xl space-y-5 px-4 py-6 sm:px-6">
      <PageHeader
        title="Tài khoản"
        description="Mọi tài khoản của gia đình, số dư tính từ sổ cái."
        actions={(
          <>
            <button type="button" onClick={() => setTransfer({})} className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white hover:bg-slate-50">
              <ArrowLeftRight className="h-4 w-4" aria-hidden="true" /> Chuyển tiền
            </button>
            <button type="button" onClick={() => setForm({})} className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
              <Plus className="h-4 w-4" aria-hidden="true" /> Thêm tài khoản
            </button>
          </>
        )}
      />

      {error && <ErrorState message={error} onRetry={load} />}
      {loading && !data && <SkeletonList cards={4} rows={5} />}

      {data && (
        <>
          <div className="grid grid-cols-2 gap-2 sm:gap-3 lg:grid-cols-4">
            <StatCard label="Tổng tài sản" value={<Money value={data.totalAssets} />} icon={Wallet} tone="positive" />
            <StatCard label="Tạm ứng" value={<Money value={data.totalAdvance} />} icon={WalletCards}
              tone={data.totalAdvance < 0 ? "warning" : "neutral"} info="Số tiền đã ứng ra, chưa hoàn" />
            <StatCard label="Dư nợ" value={<Money value={data.totalDebt} />} icon={Landmark} tone="danger" />
            <StatCard label="Tài sản ròng" value={<Money value={data.netWorth} />} icon={Scale} tone="brand"
              info="Tài sản + tạm ứng − dư nợ" hint={dueSoon > 0 ? `${dueSoon} sổ sắp / đã đáo hạn` : undefined} />
          </div>

          <Toolbar query={query} onQuery={setQuery} placeholder="Tìm tài khoản, số sổ…"
            showClosed={showClosed} onShowClosed={setShowClosed} closedLabel="Hiện tài khoản đã đóng">
            <FilterSelect label="Loại" value={typeFilter} onChange={setTypeFilter}
              options={[{ value: "", label: "Tất cả" }, ...ACCOUNT_TYPES]} />
          </Toolbar>

          {groups.length === 0 ? (
            <EmptyState icon={Wallet}
              title={query || typeFilter ? "Không có tài khoản phù hợp" : "Chưa có tài khoản nào"}
              description={query || typeFilter ? "Thử bỏ bớt bộ lọc." : "Thêm tài khoản đầu tiên để bắt đầu theo dõi số dư."}
              action={!query && !typeFilter && (
                <button type="button" onClick={() => setForm({})} className="btn btn-sm btn-primary">Thêm tài khoản</button>
              )} />
          ) : (
            <div className="space-y-3">
              {groups.map((g) => (
                // Mọi nhóm thu gọn mặc định, bấm tiêu đề để xem; khi đang tìm / lọc thì mở để thấy kết quả.
                <GroupSection key={`${g.type}:${query || typeFilter ? "f" : ""}`} title={g.label}
                  defaultOpen={!!(query || typeFilter)} alignActions subtitle={`${g.accounts.length} tài khoản`}
                  right={<Money value={g.accounts.reduce((s, a) => s + Number(a.balance || 0), 0)} className="font-semibold" />}>
                  <ul className="divide-y divide-slate-100">
                    {g.accounts.map((a) => <AccountRow key={a.id} a={a} onOpen={() => setDetail(a)} menu={menuFor(a)} />)}
                  </ul>
                </GroupSection>
              ))}
            </div>
          )}
        </>
      )}

      {form && <AccountFormModal account={form.account} onClose={() => setForm(null)} onSaved={refresh} />}
      {transfer && <TransferModal defaultFrom={transfer.from} onClose={() => setTransfer(null)} onSaved={refresh} />}
      {detail && (
        <AccountDetailPanel account={detail} reloadKey={reloadKey} onClose={() => setDetail(null)} onChanged={load}
          onTransfer={(a) => setTransfer({ from: a.id })} />
      )}
      {savingsEdit && <SavingsInfoModal account={savingsEdit} onClose={() => setSavingsEdit(null)} onSaved={refresh} />}
      {settle && <SettleSavingsModal account={settle} onClose={() => setSettle(null)} onSaved={refresh} />}
      <ConfirmDialog open={!!confirm} title={confirm?.title} description={confirm?.description}
        confirmLabel={confirm?.label} onCancel={() => setConfirm(null)} onConfirm={() => confirm.run()} />
    </div>
  );
}

/** Một dòng tài khoản. */
function AccountRow({ a, onOpen, menu }) {
  const s = a.savings;
  return (
    <li className={`flex items-center gap-3 px-4 py-3 hover:bg-slate-50 ${a.closed ? "opacity-60" : ""}`}>
      <button type="button" onClick={onOpen} className="min-w-0 flex-1 text-left">
        <div className="flex flex-wrap items-center gap-2">
          <span className="truncate font-medium text-slate-800">{a.name}</span>
          {a.closed && <StatusBadge status="CLOSED" />}
          {s && ["DUE_SOON", "MATURED"].includes(s.maturityStatus) && <StatusBadge status={s.maturityStatus} />}
        </div>
        <div className="mt-0.5 flex flex-wrap gap-x-3 gap-y-0.5 text-xs text-slate-500">
          {(a.monthIn > 0 || a.monthOut > 0) && (
            <span>Tháng này <Money value={a.monthIn} signed className="text-emerald-700" /> / <Money value={-a.monthOut} /></span>
          )}
          {a.fundCount > 0 && <span>{a.fundCount} quỹ con</span>}
          {s?.depositNo && <span>Sổ {s.depositNo}</span>}
          {s?.maturityDate && (
            <span className="inline-flex items-center gap-1">
              <CalendarClock className="h-3 w-3" aria-hidden="true" /> Đáo hạn {fmtDate(s.maturityDate)}
              {s.expectedInterest != null && <> · lãi dự kiến <Money value={s.expectedInterest} /></>}
            </span>
          )}
          {a.note && <span className="truncate">{a.note}</span>}
        </div>
      </button>
      <Money value={a.balance} className={`shrink-0 font-semibold ${a.type === "ADVANCE" && a.balance < 0 ? "text-amber-700" : "text-slate-900"}`}
        negativeClass={a.type === "ADVANCE" ? "text-amber-700" : "text-rose-600"} />
      <ActionMenu items={menu} label={`Thao tác cho ${a.name}`} />
    </li>
  );
}
