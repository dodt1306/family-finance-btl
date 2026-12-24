package com.familyfinance.service.family;

import java.security.SecureRandom;
import java.util.Locale;

/** 010 research R8: mã mời 8 ký tự, bảng chữ bỏ 0 O 1 I L (dễ nhầm khi đọc qua điện thoại). Lớp thuần. */
public final class InvitationCodes {

    public static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    public static final int LENGTH = 8;

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private InvitationCodes() {
    }

    /** Sinh mã mời ngẫu nhiên. */
    public static String generate(SecureRandom random) {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Bỏ khoảng trắng và gạch nối, viết hoa (FR-023). */
    public static String normalize(String raw) {
        return raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    /** Mã đúng độ dài và chỉ dùng ký tự cho phép. */
    public static boolean isValid(String code) {
        if (code == null || code.length() != LENGTH) {
            return false;
        }
        for (int i = 0; i < code.length(); i++) {
            if (ALPHABET.indexOf(code.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }
}
