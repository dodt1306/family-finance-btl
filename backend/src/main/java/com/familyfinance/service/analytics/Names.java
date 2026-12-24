package com.familyfinance.service.analytics;

import com.familyfinance.repository.AnalyticsRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Tên hiển thị của tài khoản / quỹ / khoản vay / khoản cố định và nhãn các mã cố định. */
@Component
@RequiredArgsConstructor
public class Names {

    public static final Map<String, String> OWNER = Map.of(
            "HUSBAND", "Chồng", "WIFE", "Vợ", "FAMILY", "Chung gia đình");

    public static final Map<String, String> EXPENSE_GROUP = Map.of(
            "FIXED", "Cố định", "MANUAL", "Phát sinh", "DEBT", "Trả nợ", "ADVANCE", "Trả tạm ứng");

    public static final Map<String, String> ACCOUNT_TYPE = Map.of(
            "CASH", "Chi tiêu", "BANK", "Ngân hàng", "SAVINGS", "Tiết kiệm", "FUND", "Quỹ",
            "ADVANCE", "Tạm ứng", "SALARY", "Lương");

    public static final Map<String, String> FUND_TYPE = Map.of(
            "GENERAL", "Chung", "YEARLY", "Năm", "DEBT", "Trả nợ", "PARENTS", "Bố mẹ");

    public static final String NONE = "NONE";

    private final AnalyticsRepo repo;

    /** Thông tin một tài khoản. */
    public record AccountInfo(String name, String type, boolean closed) {
    }

    /** Thông tin một quỹ. */
    public record FundInfo(String name, String type, UUID accountId, boolean closed) {
    }

    /** Tên tài khoản theo mã. */
    public Map<UUID, AccountInfo> accounts(QueryContext ctx) {
        return ctx.cached("names.accounts", () -> {
            Map<UUID, AccountInfo> m = new HashMap<>();
            for (Object[] r : repo.accounts(ctx.familyId())) {
                m.put((UUID) r[0], new AccountInfo((String) r[1], (String) r[2], Boolean.TRUE.equals(r[3])));
            }
            return m;
        });
    }

    /** Tên quỹ theo mã. */
    public Map<UUID, FundInfo> funds(QueryContext ctx) {
        return ctx.cached("names.funds", () -> {
            Map<UUID, FundInfo> m = new HashMap<>();
            for (Object[] r : repo.funds(ctx.familyId())) {
                m.put((UUID) r[0], new FundInfo((String) r[1], (String) r[2], (UUID) r[3], Boolean.TRUE.equals(r[4])));
            }
            return m;
        });
    }

    /** Tên khoản nợ theo mã. */
    public Map<UUID, String> liabilities(QueryContext ctx) {
        return ctx.cached("names.liabilities", () -> {
            Map<UUID, String> m = new HashMap<>();
            for (Object[] r : repo.liabilities(ctx.familyId())) {
                m.put((UUID) r[0], (String) r[1]);
            }
            return m;
        });
    }

    /** Tên khoản định kỳ theo mã. */
    public Map<UUID, String> recurringItems(QueryContext ctx) {
        return ctx.cached("names.recurring", () -> {
            Map<UUID, String> m = new HashMap<>();
            for (Object[] r : repo.recurringItems(ctx.familyId())) {
                m.put((UUID) r[0], (String) r[1]);
            }
            return m;
        });
    }

    /** Nhãn của một khóa nhóm theo chiều. */
    public String label(QueryContext ctx, String dimension, String group) {
        if (group == null) {
            return null;
        }
        switch (dimension) {
            case "owner":
                return OWNER.getOrDefault(group, group);
            case "expense_group":
                return EXPENSE_GROUP.getOrDefault(group, group);
            case "account_type":
                return ACCOUNT_TYPE.getOrDefault(group, group);
            case "fund_type":
                return FUND_TYPE.getOrDefault(group, group);
            case "fund":
                if (NONE.equals(group)) return "Không gắn quỹ";
                return byId(group, id -> {
                    FundInfo f = funds(ctx).get(id);
                    return f == null ? null : f.name();
                });
            case "account":
                if (NONE.equals(group)) return "Không rõ tài khoản";
                return byId(group, id -> {
                    AccountInfo a = accounts(ctx).get(id);
                    return a == null ? null : a.name();
                });
            case "liability":
                return byId(group, id -> liabilities(ctx).get(id));
            case "recurring_item":
                if (NONE.equals(group)) return "Không phải khoản cố định";
                return byId(group, id -> recurringItems(ctx).get(id));
            default:
                return group;
        }
    }

    /** Tên theo mã dạng chuỗi; không tra được thì giữ nguyên. */
    private static String byId(String group, java.util.function.Function<UUID, String> f) {
        try {
            String name = f.apply(UUID.fromString(group));
            return name != null ? name : group;
        } catch (IllegalArgumentException e) {
            return group;
        }
    }
}
