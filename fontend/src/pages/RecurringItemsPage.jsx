import { useCallback, useEffect, useMemo, useState } from "react";
import { CalendarClock, Landmark, PiggyBank, Plus, Repeat, TrendingDown, TrendingUp } from "lucide-react";
import { useAuth } from "@/contexts/AuthContext";
import { accountApi, fundApi, liabilityApi, recurringApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { matchesQuery } from "@/utils/text";
import RecurringItemFormModal, { KIND_LABEL } from "@/components/RecurringItemFormModal";
import { useToast } from "@/contexts/ToastContext";
import {
  ActionMenu, ConfirmDialog, EmptyState, ErrorState, FilterSelect, GroupSection, Money, PageHeader,
  SkeletonList, StatCard, StatusBadge, Toolbar,
} from "@/components/manage";

const KIND_ORDER = ["INCOME", "EXPENSE", "FUND", "DEBT"];
const KIND_COLOR = {
  INCOME: "text-emerald-700",
  EXPENSE: "text-rose-700",
  FUND: "text-purple-700",
  DEBT: "text-orange-700",
};

// Tổng tháng này chỉ tính mục đang chạy (không tạm dừng, không lưu trữ).
const monthTotal = (items) => items
  .filter((i) => i.active && !i.archived)
  .reduce((s, i) => s + Number(i.currentMonthAmount || 0), 0);

/**
 * Màn hình "Thu chi cố định" (spec 005 US1), bố cục đồng nhất với các trang quản lý 007:
 * thẻ tổng quan, thanh tìm / lọc, nhóm theo loại thu gọn được, menu ⋮ cho từng mục.
 */
export default function RecurringItemsPage() {
  const { user } = useAuth();
  const familyId = user?.familyId;
  const toast = useToast();
  const [items, setItems] = useState([]);
  const [accounts, setAccounts] = useState([]);
  const [funds, setFunds] = useState([]);
  const [liabilities, setLiabilities] = useState([]);
  const [loaded, setLoaded] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState("");
  const [kindFilter, setKindFilter] = useState("");
  const [showArchived, setShowArchived] = useState(false);
  const [form, setForm] = useState(null);       // { item } | { item: null }
  const [deleting, setDeleting] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [list, accs, fs, ls] = await Promise.all([
        recurringApi.list(showArchived),
        accountApi.list(familyId).catch(() => []),
        fundApi.list(familyId).catch(() => []),
        liabilityApi.list(familyId).catch(() => []),
      ]);
      setItems(Array.isArray(list) ? list : []);
      setAccounts((Array.isArray(accs) ? accs : []).filter((a) => a.type !== "FUND"));
      setFunds(Array.isArray(fs) ? fs : []);
      setLiabilities(Array.isArray(ls) ? ls : []);
      setLoaded(true);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [familyId, showArchived]);

  useEffect(() => { load(); }, [load]);

  const totals = useMemo(() => Object.fromEntries(
    KIND_ORDER.map((k) => [k, monthTotal(items.filter((i) => i.kind === k))])), [items]);

  const groups = useMemo(() => KIND_ORDER
    .filter((k) => !kindFilter || k === kindFilter)
    .map((k) => ({ kind: k, items: items.filter((i) => i.kind === k && matchesQuery(query, i.name, i.note)) }))
    .filter((g) => g.items.length > 0), [items, kindFilter, query]);

  const run = async (fn, okMessage) => {
    try {
      const r = await fn();
      if (okMessage) toast.success(typeof okMessage === "function" ? okMessage(r) : okMessage);
      await load();
    } catch (e) {
      toast.error(describeApiError(e));
    }
  };

  // Lỗi khi xóa hiện ngay trong hộp xác nhận (ConfirmDialog).
  const confirmDelete = async () => {
    const it = deleting;
    const r = await recurringApi.remove(it.id);
    setDeleting(null);
    toast.success(r?.result === "ARCHIVED"
      ? `"${it.name}" đã có giao dịch nên được lưu trữ; giao dịch cũ giữ nguyên.`
      : `Đã xóa "${it.name}".`);
    load();
  };

  const menuFor = (it) => [
    { label: "Sửa", onClick: () => setForm({ item: it }), hidden: it.archived },
    { label: "Tạm dừng", hidden: it.archived || !it.active, onClick: () => run(() => recurringApi.pause(it.id), `Đã tạm dừng "${it.name}".`) },
    { label: "Bật lại", hidden: it.archived || it.active, onClick: () => run(() => recurringApi.resume(it.id), `Đã bật lại "${it.name}".`) },
    { label: "Xóa", danger: true, hidden: it.archived, onClick: () => setDeleting(it) },
  ];

  const filtering = !!(query || kindFilter);

  return (
    <div className="mx-auto max-w-7xl space-y-5 px-4 py-6 sm:px-6">
      <PageHeader
        title="Thu chi cố định"
        description="Đến ngày gợi ý, mục sẽ hiện ở Home để bạn đồng ý hoặc bỏ qua. Chỉ khi đồng ý mới ghi giao dịch."
        actions={(
          <button type="button" onClick={() => setForm({ item: null })} className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
            <Plus className="h-4 w-4" aria-hidden="true" /> Thêm mục
          </button>
        )}
      />

      {error && <ErrorState message={error} onRetry={load} />}
      {loading && !loaded && <SkeletonList cards={4} rows={5} />}

      {loaded && (
        <>
          <div className="grid grid-cols-2 gap-2 sm:gap-3 lg:grid-cols-4">
            <StatCard label="Thu cố định" value={<Money value={totals.INCOME} />} icon={TrendingUp} tone="positive"
              info="Tổng số tiền tháng này của các mục thu đang chạy" />
            <StatCard label="Chi cố định" value={<Money value={totals.EXPENSE} />} icon={TrendingDown} tone="danger"
              info="Tổng số tiền tháng này của các mục chi đang chạy" />
            <StatCard label="Trích quỹ" value={<Money value={totals.FUND} />} icon={PiggyBank} tone="brand"
              info="Tổng tiền trích vào quỹ tháng này" />
            <StatCard label="Trả nợ" value={<Money value={totals.DEBT} />} icon={Landmark} tone="warning"
              info="Tổng tiền trả nợ cố định tháng này" />
          </div>

          <Toolbar query={query} onQuery={setQuery} placeholder="Tìm mục cố định…"
            showClosed={showArchived} onShowClosed={setShowArchived} closedLabel="Hiện mục đã lưu trữ">
            <FilterSelect label="Loại" value={kindFilter} onChange={setKindFilter}
              options={[{ value: "", label: "Tất cả" }, ...KIND_ORDER.map((k) => ({ value: k, label: KIND_LABEL[k] }))]} />
          </Toolbar>

          {groups.length === 0 ? (
            <EmptyState icon={Repeat}
              title={filtering ? "Không có mục phù hợp" : "Chưa có mục nào"}
              description={filtering ? "Thử bỏ bớt bộ lọc." : "Khai báo lương, tiền nhà, học phí… để được gợi ý ghi mỗi tháng."}
              action={!filtering && (
                <button type="button" onClick={() => setForm({ item: null })} className="btn btn-sm btn-primary">Thêm mục</button>
              )} />
          ) : (
            <div className="space-y-3">
              {groups.map((g) => (
                // Thu gọn mặc định như trang Tài khoản; khi đang tìm / lọc thì mở để thấy kết quả.
                <GroupSection key={`${g.kind}:${filtering ? "f" : ""}`} title={KIND_LABEL[g.kind]}
                  subtitle={`${g.items.length} mục`} defaultOpen={filtering} alignActions
                  right={<Money value={monthTotal(g.items)} className={`font-semibold ${KIND_COLOR[g.kind]}`} />}>
                  <ul className="divide-y divide-slate-100">
                    {g.items.map((it) => (
                      <RecurringRow key={it.id} it={it} menu={menuFor(it)}
                        onOpen={it.archived ? undefined : () => setForm({ item: it })} />
                    ))}
                  </ul>
                </GroupSection>
              ))}
            </div>
          )}
        </>
      )}

      {form && (
        <RecurringItemFormModal
          item={form.item}
          accounts={accounts}
          funds={funds}
          liabilities={liabilities}
          onClose={() => setForm(null)}
          onSaved={() => { toast.success("Đã lưu."); load(); }}
        />
      )}

      <ConfirmDialog open={!!deleting} title={deleting ? `Xóa "${deleting.name}"?` : ""}
        description="Nếu mục đã có giao dịch, mục sẽ được lưu trữ và giao dịch cũ giữ nguyên."
        confirmLabel="Xóa" onCancel={() => setDeleting(null)} onConfirm={confirmDelete} />
    </div>
  );
}

/** Một dòng khoản định kỳ. */
function RecurringRow({ it, menu, onOpen }) {
  const dim = !it.active || it.archived;
  return (
    <li className={`flex items-center gap-3 px-4 py-3 hover:bg-slate-50 ${dim ? "opacity-60" : ""}`}>
      <button type="button" onClick={onOpen} disabled={!onOpen} className="min-w-0 flex-1 text-left disabled:cursor-default">
        <div className="flex flex-wrap items-center gap-2">
          <span className="truncate font-medium text-slate-800">{it.name}</span>
          {it.archived && <StatusBadge status="CLOSED" text="Đã lưu trữ" />}
          {!it.active && !it.archived && <StatusBadge status="CLOSED" text="Tạm dừng" />}
          {it.invalid && <StatusBadge status="NEGATIVE" text="Cần sửa số tiền" />}
        </div>
        <div className="mt-0.5 flex flex-wrap gap-x-3 gap-y-0.5 text-xs text-slate-500">
          <span className="inline-flex items-center gap-1">
            <CalendarClock className="h-3 w-3" aria-hidden="true" /> Gợi ý mồng {it.suggestionDay}
          </span>
          <span>{it.patternType === "CYCLIC" ? `Chu kỳ ${it.cycleAmounts?.length || 0} tháng` : "Cố định hằng tháng"}</span>
          {it.patternType === "CYCLIC" && it.cycleAmounts?.length > 0 && (
            <span className="truncate tabular-nums">
              {it.cycleAmounts.map((a) => new Intl.NumberFormat("vi-VN").format(a)).join(" / ")}
            </span>
          )}
        </div>
      </button>
      <div className="shrink-0 text-right">
        {it.currentMonthAmount != null
          ? <Money value={it.currentMonthAmount} className={`font-semibold ${KIND_COLOR[it.kind]}`} />
          : <span className="text-slate-400">—</span>}
        <div className="text-[11px] text-slate-400">tháng này</div>
      </div>
      <ActionMenu items={menu} label={`Thao tác cho ${it.name}`} />
    </li>
  );
}
