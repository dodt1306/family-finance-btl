package com.familyfinance.common;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Đọc mã lỗi nghiệp vụ do fn_raise trong stored procedure ném ra:
 * thông điệp dạng "CODE_WITH_UNDERSCORE: message", nằm đâu đó trong chuỗi cause.
 */
public final class StoredProcedureErrors {

    private static final Pattern SP_ERROR = Pattern.compile("\\b([A-Z]+_[A-Z_]+): ([^\\n]+)");

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private StoredProcedureErrors() {
    }

    /** Mã + thông điệp đầu tiên tìm thấy trong chuỗi cause, nếu có. */
    public static Optional<BusinessException> find(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg == null) {
                continue;
            }
            Matcher m = SP_ERROR.matcher(msg);
            if (m.find()) {
                return Optional.of(new BusinessException(m.group(1), m.group(2).trim()));
            }
        }
        return Optional.empty();
    }

    /** Chỉ lấy mã lỗi nghiệp vụ trong chuỗi nguyên nhân của ngoại lệ, rỗng nếu không có. */
    public static Optional<String> code(Throwable ex) {
        return find(ex).map(BusinessException::getCode);
    }
}
