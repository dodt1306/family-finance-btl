import { useCallback, useEffect, useMemo, useState } from "react";
import { AlertTriangle, Lock, PiggyBank, Plus, Sparkles, Target, Wallet } from "lucide-react";
import { fundApi } from "@/api/api";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError, isVersionConflict } from "@/utils/apiErrors";
import { matchesQuery } from "@/utils/text";
import {
  ActionMenu, ConfirmDialog, EmptyState, ErrorState, FilterSelect, GroupSection, Money, PageHeader,
  ProgressBar, SkeletonList, StatCard, StatusBadge, Toolbar,
} from "@/components/manage";
import FundFormModal from "@/components/funds/FundFormModal";
import FundMoveModal from "@/components/funds/FundMoveModal";
import InitialAllocationModal from "@/components/funds/InitialAllocationModal";
import FundDetailPanel from "@/components/funds/FundDetailPanel";
import { FUND_TYPES, FUND_TYPE_LABEL } from "@/components/funds/fundTypes";

/**
 * Trang "Quỹ" (spec 007 US4): số dư thực của từng quỹ, phần chưa phân bổ của tài khoản chứa, phân bổ ban đầu,
 * chuyển giữa quỹ, khóa / đóng quỹ, lịch sử. Σ số dư quỹ + chưa phân bổ = số dư tài khoản.
 */
export default function FundsPage({ openFundId } = {}) {
  const toast = useToast();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState("");
  const [showClosed, setShowClosed] = useState(false);

  const [form, setForm] = useState(null);       // { fund?, accountId? }
  const [move, setMove] = useState(null);       // { group, from?, to? }
  const [initial, setInitial] = useState(null); // group
  const [detail, setDetail] = useState(null);
  const [confirm, setConfirm] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await fundApi.overview({ includeClosed: showClosed }));
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [showClosed]);

  useEffect(() => { load(); }, [load]);

  // 008 FR-009: mở từ trang Biểu đồ thì mở luôn chi tiết quỹ.
  useEffect(() => {
    if (!openFundId || !data) return;
    const found = data.accounts?.flatMap((a) => a.funds).find((f) => f.id === openFundId);
    if (found) setDetail(found);
  }, [openFundId, data]);

  const act = async (fn, success) => {
    try {
      await fn();
      toast.success(success);
      setConfirm(null);
      load();
    } catch (e) {
      if (isVersionConflict(e)) {
        toast.info("Dữ liệu đã thay đổi bởi người khác, đã tải lại.");
        setConfirm(null);
        load();
        return;
      }
      throw e;
    }
  };
  const quick = (fn, success) => act(fn, success).catch((e) => toast.error(describeApiError(e)));

  const accounts = data?.accounts || [];
  const allFunds = accounts.flatMap((g) => g.funds);
  const stats = useMemo(() => ({
    total: allFunds.filter((f) => !f.closed).reduce((s, f) => s + f.balance, 0),
    unallocated: accounts.reduce((s, g) => s + g.unallocated, 0),
    locked: allFunds.filter((f) => f.locked && !f.closed).length,
    negative: allFunds.filter((f) => f.balance < 0).length,
  }), [accounts, allFunds]);

  const groups = accounts.map((g) => ({
    ...g,
    visible: g.funds.filter((f) => (!typeFilter || f.type === typeFilter) && matchesQuery(query, f.name, f.note)),
  })).filter((g) => g.visible.length > 0 || (!query && !typeFilter));

  const menuFor = (g, f) => [
    { label: "Lịch sử", onClick: () => setDetail(f) },
    { label: "Phân bổ vào quỹ", hidden: f.closed, onClick: () => setMove({ group: g, from: "__unallocated__", to: f.id }) },
    { label: "Chuyển sang quỹ khác", hidden: f.closed, onClick: () => setMove({ group: g, from: f.id }) },
    { label: "Sửa", onClick: () => setForm({ fund: f }) },
    { label: "Khóa quỹ", hidden: f.locked || f.closed, onClick: () => quick(() => fundApi.lock(f.id, f.version), "Đã khóa quỹ") },
    { label: "Mở khóa", hidden: !f.locked || f.closed, onClick: () => quick(() => fundApi.unlock(f.id, f.version), "Đã mở khóa quỹ") },
    {
      label: "Đóng quỹ", hidden: f.closed, danger: true,
      onClick: () => setConfirm({
        title: `Đóng quỹ "${f.name}"?`,
        description: "Chỉ đóng được quỹ có số dư 0. Quỹ đã đóng không hiện khi ghi giao dịch nhưng lịch sử vẫn giữ tên quỹ.",
        label: "Đóng quỹ",
        run: () => act(() => fundApi.close(f.id, f.version), "Đã đóng quỹ"),
      }),
    },
    { label: "Mở lại", hidden: !f.closed, onClick: () => quick(() => fundApi.reopen(f.id, f.version), "Đã mở lại quỹ") },
  ];

  return (
    <div className="mx-auto max-w-7xl space-y-5 px-4 py-6 sm:px-6">
      <PageHeader
        title="Quỹ"
        description="Chia tiền theo mục đích. Số dư quỹ tính từ giao dịch gắn quỹ và các lần phân bổ."
        actions={(
          <button type="button" onClick={() => setForm({})} disabled={accounts.length === 0}
            className="btn btn-sm btn-primary inline-flex items-center gap-1.5 disabled:opacity-60">
            <Plus className="h-4 w-4" aria-hidden="true" /> Tạo quỹ
          </button>
        )}
      />

      {error && <ErrorState message={error} onRetry={load} />}
      {loading && !data && <SkeletonList cards={4} rows={4} />}

      {data && (
        <>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <StatCard label="Tổng số dư quỹ" value={<Money value={stats.total} />} icon={PiggyBank} tone="positive" />
            <StatCard label="Chưa phân bổ" value={<Money value={stats.unallocated} />} icon={Wallet}
              tone={stats.unallocated < 0 ? "danger" : "brand"} />
            <StatCard label="Quỹ đang khóa" value={stats.locked} icon={Lock} tone={stats.locked > 0 ? "warning" : "neutral"} />
            <StatCard label="Quỹ đang âm" value={stats.negative} icon={AlertTriangle} tone={stats.negative > 0 ? "danger" : "neutral"} />
          </div>

          <Toolbar query={query} onQuery={setQuery} placeholder="Tìm quỹ…"
            showClosed={showClosed} onShowClosed={setShowClosed} closedLabel="Hiện quỹ đã đóng">
            <FilterSelect label="Loại" value={typeFilter} onChange={setTypeFilter}
              options={[{ value: "", label: "Tất cả" }, ...FUND_TYPES]} />
          </Toolbar>

          {accounts.length === 0 ? (
            <EmptyState icon={Target} title="Chưa có tài khoản quỹ"
              description='Tạo một tài khoản loại "Quỹ" ở trang Tài khoản, rồi tạo các quỹ con trong đó.' />
          ) : groups.length === 0 ? (
            <EmptyState icon={Target} title="Không có quỹ phù hợp" description="Thử bỏ bớt bộ lọc." />
          ) : (
            <div className="space-y-4">
              {groups.map((g) => (
                <GroupSection key={g.accountId} title={g.accountName} subtitle={`${g.funds.filter((f) => !f.closed).length} quỹ`}
                  right={<Money value={g.accountBalance} className="font-semibold" />}>
                  <div className="space-y-3 p-4">
                    <div className="grid grid-cols-1 gap-2 rounded-xl bg-slate-50 p-3 text-sm sm:grid-cols-3">
                      <div><p className="text-xs text-slate-500">Số dư tài khoản</p><p className="font-semibold"><Money value={g.accountBalance} /></p></div>
                      <div><p className="text-xs text-slate-500">Đã phân bổ vào quỹ</p><p className="font-semibold"><Money value={g.allocated} /></p></div>
                      <div title={g.unallocated < 0 ? "Âm do có khoản chi từ tài khoản này không gắn quỹ, hoặc quỹ chi vượt số dư." : undefined}>
                        <p className="text-xs text-slate-500">Chưa phân bổ</p>
                        <p className={`font-semibold ${g.unallocated < 0 ? "text-rose-600" : "text-indigo-700"}`}><Money value={g.unallocated} /></p>
                      </div>
                    </div>
                    {g.unallocated < 0 && (
                      <p className="rounded-lg bg-rose-50 px-3 py-2 text-xs text-rose-700">
                        Phần chưa phân bổ đang âm: có khoản chi từ tài khoản này không gắn quỹ. Hãy rút bớt tiền từ quỹ về "chưa phân bổ".
                      </p>
                    )}
                    {g.accountBalance > 0 && g.unallocated > g.accountBalance / 2 && g.funds.some((f) => !f.closed) && (
                      <div className="flex flex-col gap-2 rounded-xl border border-indigo-100 bg-indigo-50 p-3 text-sm text-indigo-900 sm:flex-row sm:items-center">
                        <Sparkles className="h-4 w-4 shrink-0" aria-hidden="true" />
                        <p className="flex-1">Phần lớn số dư chưa được chia vào quỹ. Dùng "Phân bổ ban đầu" để chia nhiều quỹ trong một lần.</p>
                        <button type="button" onClick={() => setInitial(g)} className="btn btn-sm btn-primary">Phân bổ ban đầu</button>
                      </div>
                    )}
                    <div className="flex flex-wrap gap-2">
                      <button type="button" onClick={() => setInitial(g)} disabled={!g.funds.some((f) => !f.closed)}
                        className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50 disabled:opacity-50">Phân bổ ban đầu</button>
                      <button type="button" onClick={() => setMove({ group: g })} disabled={!g.funds.some((f) => !f.closed)}
                        className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50 disabled:opacity-50">Chuyển giữa quỹ</button>
                      <button type="button" onClick={() => setForm({ accountId: g.accountId })}
                        className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">+ Quỹ trong tài khoản này</button>
                    </div>
                    {g.visible.length === 0 ? (
                      <p className="text-sm text-slate-500">Chưa có quỹ nào trong tài khoản này.</p>
                    ) : (
                      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
                        {g.visible.map((f) => <FundCard key={f.id} f={f} onOpen={() => setDetail(f)} menu={menuFor(g, f)} />)}
                      </div>
                    )}
                  </div>
                </GroupSection>
              ))}
            </div>
          )}
        </>
      )}

      {form && (
        <FundFormModal fund={form.fund} accounts={accounts} defaultAccountId={form.accountId}
          onClose={() => setForm(null)} onSaved={load} />
      )}
      {move && (
        <FundMoveModal group={move.group} defaultFrom={move.from} defaultTo={move.to}
          onClose={() => setMove(null)} onSaved={load} />
      )}
      {initial && <InitialAllocationModal group={initial} onClose={() => setInitial(null)} onSaved={load} />}
      {detail && <FundDetailPanel fund={detail} onClose={() => setDetail(null)} onChanged={load} />}
      <ConfirmDialog open={!!confirm} title={confirm?.title} description={confirm?.description}
        confirmLabel={confirm?.label} onCancel={() => setConfirm(null)} onConfirm={() => confirm.run()} />
    </div>
  );
}

/** Thẻ của một quỹ. */
function FundCard({ f, onOpen, menu }) {
  return (
    <div className={`rounded-xl border bg-white p-3 shadow-sm ${f.balance < 0 ? "border-rose-200" : "border-slate-200"} ${f.closed ? "opacity-60" : ""}`}>
      <div className="flex items-start gap-2">
        <button type="button" onClick={onOpen} className="min-w-0 flex-1 text-left">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="truncate font-medium text-slate-800">{f.name}</span>
            {f.locked && <StatusBadge status="LOCKED" />}
            {f.closed && <StatusBadge status="CLOSED" />}
          </div>
          <p className="text-xs text-slate-500">{FUND_TYPE_LABEL[f.type] || f.type}</p>
        </button>
        <ActionMenu items={menu} label={`Thao tác cho quỹ ${f.name}`} />
      </div>
      <button type="button" onClick={onOpen} className="mt-2 block w-full text-left">
        <p className="text-xl font-bold"><Money value={f.balance} /></p>
        <p className="text-xs text-slate-500">Chi tháng này <Money value={f.monthSpent} /></p>
        {f.targetAmount && (
          <div className="mt-2">
            <ProgressBar value={f.progressPct} tone={f.progressPct >= 1 ? "positive" : "brand"}
              label={<>Mục tiêu <Money value={f.targetAmount} /></>} />
          </div>
        )}
      </button>
    </div>
  );
}
