import React, { useCallback, useEffect, useMemo, useState } from "react";
import { orderApi, liabilityApi, autoConfigApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import LiabilityHistoryModal from "@/components/LiabilityHistoryModal";
import Modal from "@/components/Modal";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { useNavigation } from "@/contexts/NavigationContext";
import useOrderSelection from "@/hooks/useOrderSelection";
import { money, normalize } from "@/utils/orderFormat";
import { ORDER_STATUS, getOrderKey, getOrderStatus } from "@/utils/orderStatus";
import OrderLiabilityBar from "@/components/orders/OrderLiabilityBar";
import OrderStatsBar from "@/components/orders/OrderStatsBar";
import OrderToolbar from "@/components/orders/OrderToolbar";
import OrderBulkBar from "@/components/orders/OrderBulkBar";
import OrderCard from "@/components/orders/OrderCard";
import { AlertTriangle, Package2, RefreshCw, Search, ShoppingBag } from "lucide-react";

// 009: cấu hình "tự gắn đơn mới từ email vào khoản nợ" đọc từ server (type SHOPEE), dùng chung với Cài đặt.
const AUTO_CONFIG_TYPE = "SHOPEE";

/** Khoản nợ đã chọn lần trước. */
const readCachedLiability = () => {
  try {
    return localStorage.getItem("selectedLiabilityId") || "";
  } catch {
    return "";
  }
};

/** initialQuery (009 FR-023): mở trang với ô tìm kiếm điền sẵn, ví dụ mã đơn từ nhật ký đồng bộ Gmail. */
export default function OrderPage({ initialQuery } = {}) {
  const { user } = useAuth();
  const toast = useToast();
  const { navigate } = useNavigation();

  const [orders, setOrders] = useState([]);
  const [liabilities, setLiabilities] = useState([]);
  const [selectedLiabilityId, setSelectedLiabilityId] = useState(readCachedLiability);
  const [historyLiabilityId, setHistoryLiabilityId] = useState(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [confirmOrder, setConfirmOrder] = useState(null);
  const [confirmBulk, setConfirmBulk] = useState(null); // { list, moveCount, attachCount }

  const [query, setQuery] = useState(initialQuery || "");
  const [sortBy, setSortBy] = useState("newest");
  const [showFilters, setShowFilters] = useState(false);
  const [sellerFilter, setSellerFilter] = useState("all");
  const [dateFrom, setDateFrom] = useState("");
  const [dateTo, setDateTo] = useState("");
  const [minTotal, setMinTotal] = useState("");
  const [maxTotal, setMaxTotal] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [autoConfig, setAutoConfig] = useState(null); // cấu hình SHOPEE đã lưu, null = chưa thiết lập
  const [autoLoaded, setAutoLoaded] = useState(false);
  const [autoToggling, setAutoToggling] = useState(false);
  const [expandedOrders, setExpandedOrders] = useState(new Set());
  const autoConfigEnabled = Boolean(autoConfig?.enabled);

  const fetchAutoConfig = useCallback(async () => {
    try {
      const list = await autoConfigApi.list();
      const c = (Array.isArray(list) ? list : []).find((x) => (x.type || "").toUpperCase() === AUTO_CONFIG_TYPE) || null;
      setAutoConfig(c);
    } catch (e) {
      console.error(e);
    } finally {
      setAutoLoaded(true);
    }
  }, []);

  const fetchOrders = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError("");
      const data = await orderApi.getAll();
      setOrders(Array.isArray(data) ? data : []);
    } catch (e) {
      console.error(e);
      setLoadError(describeApiError(e) || "Không tải được dữ liệu đơn hàng.");
    } finally {
      setLoading(false);
    }
  }, []);

  const fetchLiabilities = useCallback(async () => {
    try {
      const familyId = user?.familyId;
      if (!familyId) {
        setLiabilities([]);
        return;
      }
      const data = await liabilityApi.list(familyId);
      const list = Array.isArray(data) ? data : [];
      setLiabilities(list);
      setSelectedLiabilityId((current) => {
        if (current && list.some((l) => String(l.id) === String(current))) return current;
        return list.length > 0 ? list[0].id : "";
      });
    } catch (e) {
      console.error(e);
      setLiabilities([]);
    }
  }, [user?.familyId]);

  useEffect(() => {
    fetchOrders();
    fetchLiabilities();
    fetchAutoConfig();
  }, [fetchOrders, fetchLiabilities, fetchAutoConfig]);

  useEffect(() => {
    try {
      if (selectedLiabilityId) localStorage.setItem("selectedLiabilityId", selectedLiabilityId);
    } catch {
      /* bỏ qua: trình duyệt chặn lưu trữ */
    }
  }, [selectedLiabilityId]);

  const { saving, savedAt, toggleOrder, selectAll, deselectAll } = useOrderSelection({
    setOrders,
    selectedLiabilityId,
    toast,
    onReload: fetchOrders,
    // Số nợ còn lại tính từ biến động: tải lại sau mỗi lần gắn / gỡ.
    onSaved: fetchLiabilities,
  });

  const selectedLiability = liabilities.find((l) => String(l.id) === String(selectedLiabilityId));

  // Tên khoản nợ cho nhãn khi cập nhật lạc quan (liabilityName từ máy chủ có thể chưa kịp đổi).
  const liabilityNames = useMemo(
    () => Object.fromEntries(liabilities.map((l) => [String(l.id), l.name || l.id])),
    [liabilities]
  );
  const ordersView = useMemo(
    () =>
      orders
        .filter((o) => Array.isArray(o?.items) && o.items.length > 0)
        .map((o) => ({
          ...o,
          liabilityName: o.liabilitiesId ? liabilityNames[String(o.liabilitiesId)] || o.liabilityName : null,
          _status: getOrderStatus(o, selectedLiabilityId),
        })),
    [orders, liabilityNames, selectedLiabilityId]
  );

  const sellers = useMemo(() => {
    const set = new Set();
    orders.forEach((o) => o?.seller && set.add(o.seller));
    return ["all", ...Array.from(set).sort((a, b) => a.localeCompare(b))];
  }, [orders]);

  // Lọc theo mọi tiêu chí trừ trạng thái — dùng để đếm số đơn mỗi trạng thái.
  const baseFiltered = useMemo(() => {
    const q = normalize(query);
    const from = dateFrom ? new Date(`${dateFrom}T00:00:00`) : null;
    const to = dateTo ? new Date(`${dateTo}T23:59:59`) : null;
    const min = minTotal === "" ? null : Number(minTotal);
    const max = maxTotal === "" ? null : Number(maxTotal);

    const list = ordersView.filter((order) => {
      const text = [order?.orderId, order?.id, order?.seller, order?.orderDate, order?.totalPayment, ...order.items.map((i) => i?.productName)]
        .map(normalize)
        .join(" ");
      const orderDate = order?.orderDate ? new Date(order.orderDate) : null;
      const total = Number(order?.totalPayment || 0);
      return (
        (!q || text.includes(q)) &&
        (sellerFilter === "all" || normalize(order?.seller) === normalize(sellerFilter)) &&
        (!from || (orderDate && orderDate >= from)) &&
        (!to || (orderDate && orderDate <= to)) &&
        (min === null || total >= min) &&
        (max === null || total <= max)
      );
    });

    list.sort((a, b) => {
      const dateA = a?.orderDate ? new Date(a.orderDate).getTime() : 0;
      const dateB = b?.orderDate ? new Date(b.orderDate).getTime() : 0;
      const totalA = Number(a?.totalPayment || 0);
      const totalB = Number(b?.totalPayment || 0);
      switch (sortBy) {
        case "oldest":
          return dateA - dateB;
        case "highest":
          return totalB - totalA;
        case "lowest":
          return totalA - totalB;
        default:
          return dateB - dateA;
      }
    });
    return list;
  }, [ordersView, query, sellerFilter, dateFrom, dateTo, minTotal, maxTotal, sortBy]);

  const statusCounts = useMemo(() => {
    const c = { ALL: baseFiltered.length };
    baseFiltered.forEach((o) => {
      c[o._status] = (c[o._status] || 0) + 1;
    });
    return c;
  }, [baseFiltered]);

  const filteredOrders = useMemo(
    () => (statusFilter === "ALL" ? baseFiltered : baseFiltered.filter((o) => o._status === statusFilter)),
    [baseFiltered, statusFilter]
  );

  // 009 FR-023: mở từ nhật ký Gmail với mã đơn → mở sẵn đơn khi chỉ có đúng một đơn khớp (một lần).
  const [initialExpanded, setInitialExpanded] = useState(!initialQuery);
  useEffect(() => {
    if (initialExpanded || loading || orders.length === 0) return;
    setInitialExpanded(true);
    if (filteredOrders.length === 1) setExpandedOrders(new Set([getOrderKey(filteredOrders[0])]));
  }, [initialExpanded, loading, orders.length, filteredOrders]);

  const stats = useMemo(() => {
    const sum = (list) => list.reduce((s, o) => s + Number(o?.totalPayment || 0), 0);
    return {
      totalOrders: filteredOrders.length,
      totalSpend: sum(filteredOrders),
      totalItems: filteredOrders.reduce((s, o) => s + (o?.items?.length || 0), 0),
      totalSelectedPrice: selectedLiabilityId
        ? sum(orders.filter((o) => o.liabilitiesId && String(o.liabilitiesId) === String(selectedLiabilityId)))
        : 0,
      lockedCount: filteredOrders.filter((o) => o._status === ORDER_STATUS.LOCKED).length,
    };
  }, [filteredOrders, orders, selectedLiabilityId]);

  const activeFilterCount =
    (sellerFilter !== "all" ? 1 : 0) + (dateFrom ? 1 : 0) + (dateTo ? 1 : 0) + (minTotal ? 1 : 0) + (maxTotal ? 1 : 0);
  const hasAnyFilter = activeFilterCount > 0 || query.trim() !== "" || statusFilter !== "ALL";

  const clearFilters = () => {
    setQuery("");
    setSellerFilter("all");
    setDateFrom("");
    setDateTo("");
    setSortBy("newest");
    setMinTotal("");
    setMaxTotal("");
    setStatusFilter("ALL");
  };

  const openAutomationSettings = () => navigate("settings", { section: "automation" });

  const handleToggleAuto = async () => {
    // Chưa có cấu hình: chọn khoản nợ đích trong Cài đặt → Tự động hóa đơn hàng.
    if (!autoConfig) {
      openAutomationSettings();
      return;
    }
    try {
      setAutoToggling(true);
      const next = !autoConfigEnabled;
      const saved = await autoConfigApi.toggleAutoAddLiability(autoConfig.id, next);
      setAutoConfig(saved && saved.id ? saved : { ...autoConfig, enabled: next });
      toast.success(next ? "Đã bật tự gắn đơn mới vào khoản nợ." : "Đã tắt tự gắn đơn mới.");
    } catch (e) {
      console.error(e);
      const action = e?.code === "AUTO_CONFIG_LIABILITY_INACTIVE"
        ? { label: "Mở Cài đặt", onClick: openAutomationSettings }
        : undefined;
      toast.error(describeApiError(e) || "Không thể cập nhật cấu hình tự động.", { action });
    } finally {
      setAutoToggling(false);
    }
  };

  const toggleOrderExpanded = (orderKey) => {
    setExpandedOrders((prev) => {
      const next = new Set(prev);
      if (next.has(orderKey)) next.delete(orderKey);
      else next.add(orderKey);
      return next;
    });
  };

  const handleToggleSelect = async (order) => {
    const res = await toggleOrder(order);
    if (res?.needsConfirm) setConfirmOrder(order);
  };

  const handleSelectAll = async () => {
    const list = filteredOrders;
    const res = await selectAll(list);
    if (res?.needsConfirm) setConfirmBulk({ list, moveCount: res.moveCount, attachCount: res.attachCount });
  };

  const runBulk = async (mode) => {
    const pending = confirmBulk;
    setConfirmBulk(null);
    if (pending) await selectAll(pending.list, { mode });
  };

  const confirmMove = async () => {
    const order = confirmOrder;
    setConfirmOrder(null);
    if (order) await toggleOrder(order, { confirmed: true });
  };

  const openCount = filteredOrders.filter((o) => o._status !== ORDER_STATUS.LOCKED).length;
  const selectedInView = filteredOrders.filter(
    (o) => o._status === ORDER_STATUS.ATTACHED_SELECTED || (o._status === ORDER_STATUS.LOCKED && String(o.liabilitiesId) === String(selectedLiabilityId))
  ).length;

  return (
    <div className="min-h-screen bg-slate-100 text-slate-800">
      <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/90 backdrop-blur">
        {/* Cao cố định 64px (+1px viền): dải thống kê dính ở top-[65px] ngay bên dưới. */}
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-4 sm:px-6">
          <div className="flex min-w-0 items-center gap-3">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-orange-500 text-white shadow-sm">
              <Package2 className="h-5 w-5" />
            </span>
            <div className="min-w-0">
              <div className="text-xs font-medium uppercase tracking-wide text-orange-600">Shopee Orders</div>
              <h1 className="truncate text-lg font-bold tracking-tight text-slate-900 sm:text-xl">Quản lý đơn hàng</h1>
            </div>
          </div>
          <button
            onClick={() => {
              fetchOrders();
              fetchLiabilities();
            }}
            className="inline-flex shrink-0 items-center gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium shadow-sm transition hover:bg-slate-50 sm:px-4"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? "animate-spin" : ""}`} />
            <span className="hidden sm:inline">Tải lại</span>
          </button>
        </div>
      </header>

      <main className="mx-auto max-w-6xl space-y-3 px-4 py-4 sm:px-6">
        <OrderLiabilityBar
          liabilities={liabilities}
          selectedLiabilityId={selectedLiabilityId}
          onSelectLiability={setSelectedLiabilityId}
          onShowHistory={() => setHistoryLiabilityId(selectedLiabilityId)}
          autoEnabled={autoConfigEnabled}
          autoToggling={autoToggling || !autoLoaded}
          onToggleAuto={handleToggleAuto}
          autoConfigured={!autoLoaded || Boolean(autoConfig)}
          saving={saving}
          savedAt={savedAt}
        />

        <OrderStatsBar stats={stats} />

        <OrderToolbar
          query={query}
          onQuery={setQuery}
          sortBy={sortBy}
          onSortBy={setSortBy}
          showFilters={showFilters}
          onToggleFilters={() => setShowFilters((v) => !v)}
          sellers={sellers}
          sellerFilter={sellerFilter}
          onSellerFilter={setSellerFilter}
          dateFrom={dateFrom}
          onDateFrom={setDateFrom}
          dateTo={dateTo}
          onDateTo={setDateTo}
          minTotal={minTotal}
          onMinTotal={setMinTotal}
          maxTotal={maxTotal}
          onMaxTotal={setMaxTotal}
          statusFilter={statusFilter}
          onStatusFilter={setStatusFilter}
          statusCounts={statusCounts}
          activeFilterCount={activeFilterCount}
          onClear={clearFilters}
        />

        {loadError && !loading && (
          <div className="flex flex-col items-start gap-3 rounded-2xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700 sm:flex-row sm:items-center sm:justify-between">
            <span className="inline-flex items-center gap-2">
              <AlertTriangle className="h-4 w-4 shrink-0" /> {loadError}
            </span>
            <button
              onClick={fetchOrders}
              className="rounded-lg border border-rose-300 bg-white px-3 py-1.5 text-xs font-medium text-rose-700 hover:bg-rose-100"
            >
              Thử lại
            </button>
          </div>
        )}

        {loading && orders.length === 0 && (
          <div className="space-y-3" aria-busy="true" aria-label="Đang tải đơn hàng">
            {[0, 1, 2].map((i) => (
              <div key={i} className="animate-pulse overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <div className="flex items-center gap-3 border-b border-slate-100 bg-slate-50 px-4 py-3">
                  <div className="h-5 w-5 rounded-md bg-slate-200" />
                  <div className="h-3 w-40 rounded bg-slate-200" />
                  <div className="ml-auto h-3 w-20 rounded bg-slate-200" />
                </div>
                <div className="flex gap-3 p-3">
                  <div className="h-20 w-20 rounded-lg bg-slate-200" />
                  <div className="flex-1 space-y-2 pt-1">
                    <div className="h-3 w-3/4 rounded bg-slate-200" />
                    <div className="h-3 w-1/3 rounded bg-slate-200" />
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}

        {!loading && !loadError && filteredOrders.length === 0 && (
          <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center shadow-sm">
            <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-slate-100">
              {ordersView.length === 0 ? (
                <ShoppingBag className="h-6 w-6 text-slate-400" />
              ) : (
                <Search className="h-6 w-6 text-slate-400" />
              )}
            </div>
            <h2 className="mt-4 text-lg font-semibold text-slate-800">
              {ordersView.length === 0 ? "Chưa có đơn hàng" : "Không có đơn phù hợp bộ lọc"}
            </h2>
            <p className="mt-2 text-sm text-slate-500">
              {ordersView.length === 0
                ? "Đơn Shopee sẽ xuất hiện ở đây sau khi được lấy từ email."
                : "Hãy thử xóa bớt bộ lọc hoặc nhập từ khóa khác."}
            </p>
            {ordersView.length > 0 && hasAnyFilter && (
              <button
                onClick={clearFilters}
                className="mt-4 rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
              >
                Xóa lọc
              </button>
            )}
          </div>
        )}

        {filteredOrders.length > 0 && (
          <>
            <OrderBulkBar
              shownCount={filteredOrders.length}
              openCount={openCount}
              lockedCount={stats.lockedCount}
              selectedCount={selectedInView}
              hasLiability={Boolean(selectedLiabilityId)}
              saving={saving}
              onSelectAll={handleSelectAll}
              onDeselectAll={() => deselectAll(filteredOrders)}
            />
            <div className="space-y-3">
              {filteredOrders.map((order) => {
                const key = getOrderKey(order);
                return (
                  <OrderCard
                    key={key}
                    order={order}
                    status={order._status}
                    selectedLiabilityId={selectedLiabilityId}
                    saving={saving}
                    expanded={expandedOrders.has(key)}
                    onToggleExpanded={toggleOrderExpanded}
                    onToggleSelect={handleToggleSelect}
                  />
                );
              })}
            </div>
          </>
        )}
      </main>

      <Modal
        open={Boolean(confirmOrder)}
        title="Chuyển đơn sang khoản nợ khác?"
        subtitle={confirmOrder ? `Đơn #${confirmOrder.id} · ${money(confirmOrder.totalPayment)}` : undefined}
        onClose={() => setConfirmOrder(null)}
        maxWidth="sm:max-w-md"
      >
        <p className="text-sm text-slate-700">
          Đơn đang gắn <span className="font-semibold">{confirmOrder?.liabilityName || "khoản nợ khác"}</span>. Chuyển sang{" "}
          <span className="font-semibold">{selectedLiability?.name || "khoản nợ đang chọn"}</span>? Số nợ của cả hai khoản sẽ thay đổi.
        </p>
        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            onClick={() => setConfirmOrder(null)}
            className="rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
          >
            Hủy
          </button>
          <button
            type="button"
            onClick={confirmMove}
            className="rounded-xl bg-orange-500 px-4 py-2 text-sm font-semibold text-white shadow-sm hover:bg-orange-600"
          >
            Chuyển
          </button>
        </div>
      </Modal>

      <Modal
        open={Boolean(confirmBulk)}
        title="Chuyển đơn từ khoản nợ khác?"
        subtitle={confirmBulk ? `Sang ${selectedLiability?.name || "khoản nợ đang chọn"}` : undefined}
        onClose={() => setConfirmBulk(null)}
        maxWidth="sm:max-w-md"
      >
        <p className="text-sm text-slate-700">
          Trong danh sách có <span className="font-semibold">{confirmBulk?.moveCount} đơn</span> đang gắn khoản nợ khác.
          Chuyển cả các đơn này sang <span className="font-semibold">{selectedLiability?.name || "khoản nợ đang chọn"}</span>?
          Số nợ của các khoản liên quan sẽ thay đổi.
        </p>
        <div className="mt-5 flex flex-wrap justify-end gap-2">
          <button
            type="button"
            onClick={() => setConfirmBulk(null)}
            className="rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
          >
            Hủy
          </button>
          {confirmBulk?.attachCount > 0 && (
            <button
              type="button"
              onClick={() => runBulk("unattachedOnly")}
              className="rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
            >
              Chỉ gắn {confirmBulk.attachCount} đơn chưa gắn
            </button>
          )}
          <button
            type="button"
            onClick={() => runBulk("all")}
            className="rounded-xl bg-orange-500 px-4 py-2 text-sm font-semibold text-white shadow-sm hover:bg-orange-600"
          >
            Chuyển cả {confirmBulk?.moveCount} đơn
          </button>
        </div>
      </Modal>

      <LiabilityHistoryModal
        liability={
          liabilities.find((l) => String(l.id) === String(historyLiabilityId)) ||
          (historyLiabilityId ? { id: historyLiabilityId } : null)
        }
        onClose={() => setHistoryLiabilityId(null)}
      />
    </div>
  );
}
