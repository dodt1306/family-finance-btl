package com.familyfinance.config;

import com.familyfinance.common.BusinessException;
import com.familyfinance.common.StoredProcedureErrors;
import com.familyfinance.dto.ApiResponse;
import jakarta.persistence.PersistenceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Đổi mọi ngoại lệ của controller thành phản hồi lỗi JSON thống nhất (status, code, message). */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 010 contracts/api.md §F: chưa đăng nhập / phiên không hợp lệ / sai thông tin đăng nhập. */
    private static final Set<String> UNAUTHORIZED_CODES = Set.of(
            "AUTH_REQUIRED", "AUTH_SESSION_EXPIRED", "AUTH_SESSION_REVOKED", "AUTH_001");

    private static final Set<String> FORBIDDEN_CODES = Set.of("FAMILY_REQUIRED", "FAMILY_ADMIN_REQUIRED");

    private static final Set<String> TOO_MANY_CODES = Set.of(
            "AUTH_LOCKED", "AUTH_RATE_LIMITED", "INVITATION_ATTEMPTS_LOCKED");

    private static final Set<String> CONFLICT_CODES = Set.of(
            "TX_VERSION_CONFLICT", "MONTH_ALREADY_CLOSED", "DUPLICATE_REQUEST", "DUPLICATE_RECURRING",
            "LOAN_TERMS_EXISTS", "ACCOUNT_VERSION_CONFLICT", "FUND_VERSION_CONFLICT", "LIABILITY_VERSION_CONFLICT",
            "DASHBOARD_CONFIG_CONFLICT",
            // 009 contracts/api.md §G
            "GMAIL_LINK_NEEDS_RECONNECT", "GMAIL_SYNC_RUNNING", "GMAIL_MESSAGE_NOT_FAILED",
            // 010 contracts/api.md §F
            "FAMILY_ALREADY_MEMBER", "FAMILY_ALREADY_IN_THIS_FAMILY", "FAMILY_LAST_ADMIN",
            "FAMILY_LAST_MEMBER_HAS_DATA", "FAMILY_NOT_EMPTY",
            "INVITATION_USED", "INVITATION_REVOKED", "INVITATION_EXPIRED", "INVITATION_LIMIT_REACHED",
            "RESET_TOKEN_EXPIRED", "RESET_TOKEN_USED", "RESET_TOKEN_SUPERSEDED",
            // 011 contracts/api.md §B
            "ADVANCE_ITEM_CHANGED", "ADVANCE_REPAY_IMMUTABLE", "ADVANCE_ITEM_OVERPAID", "ADVANCE_ALLOCATION_EXISTS",
            // 012: hoàn tác điều chỉnh (đã hoàn tác / không còn điều chỉnh hiệu lực)
            "ADJUSTMENT_NOT_FOUND");

    private static final Set<String> NOT_FOUND_CODES = Set.of("DASHBOARD_REVISION_NOT_FOUND",
            "GMAIL_LINK_NOT_FOUND", "GMAIL_RUN_NOT_FOUND", "GMAIL_MESSAGE_NOT_FOUND",
            // 011
            "ADVANCE_ACCOUNT_NOT_FOUND", "ADVANCE_ITEM_NOT_FOUND",
            // 010
            "FAMILY_MEMBER_NOT_FOUND", "INVITATION_NOT_FOUND", "RESET_TOKEN_NOT_FOUND");

    /** Tham số sai (IllegalArgumentException): trả 400 BAD_REQUEST. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Object>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity
                .badRequest()
                .body(ApiResponse.error("BAD_REQUEST", ex.getMessage()));
    }

    /** Lỗi nghiệp vụ: trả mã, thông báo và dữ liệu chi tiết nếu có. */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Object>> handleBusiness(BusinessException ex) {
        ResponseEntity<ApiResponse<Object>> res = business(ex.getCode(), ex.getMessage());
        if (ex.getDetails() != null && res.getBody() != null) {
            res.getBody().setData(ex.getDetails());
        }
        return res;
    }

    /**
     * Lỗi @Valid trên body: HTTP 400 với mã ổn định. Thiếu lý do (mở lại / điều chỉnh) trả
     * REASON_REQUIRED như stored procedure; các lỗi khác trả VALIDATION_ERROR kèm
     * data.fieldErrors (010 FR-002: form hiện lỗi đúng ô).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleValidation(MethodArgumentNotValidException ex) {
        FieldError reason = ex.getBindingResult().getFieldError("reason");
        if (reason != null) {
            return business("REASON_REQUIRED", reason.getDefaultMessage());
        }
        FieldError first = ex.getBindingResult().getFieldError();
        String message = first != null
                ? first.getField() + ": " + first.getDefaultMessage()
                : "Dữ liệu gửi lên không hợp lệ";
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        ResponseEntity<ApiResponse<Object>> res = business("VALIDATION_ERROR", message);
        if (!fieldErrors.isEmpty() && res.getBody() != null) {
            res.getBody().setData(Map.of("fieldErrors", fieldErrors));
        }
        return res;
    }

    /** Thân yêu cầu không đọc được (JSON sai định dạng hoặc sai kiểu). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnreadable(HttpMessageNotReadableException ex) {
        return business("VALIDATION_ERROR", "Dữ liệu gửi lên không hợp lệ");
    }

    /** Thiếu tham số hoặc tham số sai kiểu. */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Object>> handleBadParam(Exception ex) {
        return business("BAD_REQUEST", "Thiếu hoặc sai tham số");
    }

    /** Lỗi từ CSDL: tìm ràng buộc hoặc mã lỗi của stored procedure trong chuỗi nguyên nhân để trả đúng mã nghiệp vụ. */
    @ExceptionHandler({DataAccessException.class, PersistenceException.class})
    public ResponseEntity<ApiResponse<Object>> handleDataAccess(RuntimeException ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg == null) {
                continue;
            }
            if (msg.contains("uq_le_idempotency")) {
                return business("DUPLICATE_REQUEST", "Yêu cầu này đã được ghi trước đó");
            }
            if (msg.contains("uq_tx_recurring_active")) {
                return business("DUPLICATE_RECURRING", "Khoản định kỳ đã được ghi cho tháng này");
            }
            // 010: hai người đăng ký cùng lúc vượt qua kiểm tra trùng ở tầng ứng dụng (research R4).
            if (msg.contains("uq_users_username_lower") || msg.contains("users_username_key")) {
                return business("AUTH_003", "Tên đăng nhập đã được sử dụng");
            }
            if (msg.contains("uq_users_email_lower")) {
                return business("AUTH_EMAIL_TAKEN", "Email đã được sử dụng");
            }
        }
        return StoredProcedureErrors.find(ex)
                .map(b -> business(b.getCode(), b.getMessage()))
                .orElseGet(() -> handleGenericException(ex));
    }

    /** 010 FR-039: không trả chi tiết nội bộ cho người dùng; chi tiết chỉ ghi log. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleGenericException(Exception ex) {
        log.error("Lỗi không lường trước", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("INTERNAL_ERROR", "Có lỗi xảy ra, vui lòng thử lại"));
    }

    /** Chọn mã HTTP (401, 403, 429, 409, 404 hoặc 400) theo mã lỗi nghiệp vụ. */
    private ResponseEntity<ApiResponse<Object>> business(String code, String message) {
        HttpStatus status = UNAUTHORIZED_CODES.contains(code) ? HttpStatus.UNAUTHORIZED
                : FORBIDDEN_CODES.contains(code) ? HttpStatus.FORBIDDEN
                : TOO_MANY_CODES.contains(code) ? HttpStatus.TOO_MANY_REQUESTS
                : CONFLICT_CODES.contains(code) ? HttpStatus.CONFLICT
                : NOT_FOUND_CODES.contains(code) ? HttpStatus.NOT_FOUND
                : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).body(ApiResponse.error(code, message));
    }
}
