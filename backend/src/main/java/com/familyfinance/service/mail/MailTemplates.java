package com.familyfinance.service.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 010 research R12 (FR-039, FR-040): mẫu thư tiếng Việt. Luôn ghi tên đăng nhập; escape tên hiển thị trong HTML;
 * không bao giờ chứa mật khẩu. Lớp thuần.
 */
public final class MailTemplates {

    /** Nội dung thư: tiêu đề, bản chữ và bản HTML. */
    public record Mail(String subject, String text, String html) {
    }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private MailTemplates() {
    }

    /** Thư chứa liên kết đặt lại mật khẩu. */
    public static Mail passwordReset(String displayName, String username, String link, int minutes) {
        String subject = "Đặt lại mật khẩu Family Finance";
        String text = """
                Xin chào %s,

                Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu cho tài khoản Family Finance.
                Tên đăng nhập: %s

                Mở liên kết sau để đặt mật khẩu mới:
                %s

                Liên kết dùng được một lần trong %d phút.
                Nếu bạn không yêu cầu, hãy bỏ qua thư này: mật khẩu của bạn không thay đổi.
                """.formatted(displayName, username, link, minutes);
        String html = """
                <p>Xin chào %s,</p>
                <p>Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu cho tài khoản Family Finance.<br>
                Tên đăng nhập: <strong>%s</strong></p>
                <p><a href="%s" style="display:inline-block;padding:10px 16px;background:#4f46e5;color:#fff;border-radius:8px;text-decoration:none">Đặt mật khẩu mới</a></p>
                <p>Hoặc mở liên kết: <br><a href="%s">%s</a></p>
                <p>Liên kết dùng được một lần trong %d phút.<br>
                Nếu bạn không yêu cầu, hãy bỏ qua thư này: mật khẩu của bạn không thay đổi.</p>
                """.formatted(esc(displayName), esc(username), esc(link), esc(link), esc(link), minutes);
        return new Mail(subject, text, html);
    }

    /** Thư báo mật khẩu vừa đổi. */
    public static Mail passwordChanged(String displayName, String username, Instant when) {
        String subject = "Mật khẩu của bạn vừa được thay đổi";
        String at = WHEN.format(when);
        String text = """
                Xin chào %s,

                Mật khẩu tài khoản Family Finance (tên đăng nhập: %s) vừa được thay đổi lúc %s.
                Các thiết bị khác đã được đăng xuất.

                Nếu không phải bạn, hãy dùng "Quên mật khẩu?" ở màn hình đăng nhập để đặt lại ngay.
                """.formatted(displayName, username, at);
        String html = """
                <p>Xin chào %s,</p>
                <p>Mật khẩu tài khoản Family Finance (tên đăng nhập: <strong>%s</strong>) vừa được thay đổi lúc %s.
                Các thiết bị khác đã được đăng xuất.</p>
                <p>Nếu không phải bạn, hãy dùng <strong>"Quên mật khẩu?"</strong> ở màn hình đăng nhập để đặt lại ngay.</p>
                """.formatted(esc(displayName), esc(username), esc(at));
        return new Mail(subject, text, html);
    }

    /** Gửi tới email CŨ (FR-038). Email mới được che bớt. */
    public static Mail emailChanged(String displayName, String username, String newEmailMasked, Instant when) {
        String subject = "Email tài khoản Family Finance vừa được thay đổi";
        String at = WHEN.format(when);
        String text = """
                Xin chào %s,

                Email của tài khoản Family Finance (tên đăng nhập: %s) vừa được đổi thành %s lúc %s.
                Thư khôi phục mật khẩu từ nay sẽ gửi tới email mới.

                Nếu không phải bạn, hãy đăng nhập và đổi mật khẩu ngay, hoặc liên hệ Quản trị gia đình.
                """.formatted(displayName, username, newEmailMasked, at);
        String html = """
                <p>Xin chào %s,</p>
                <p>Email của tài khoản Family Finance (tên đăng nhập: <strong>%s</strong>) vừa được đổi thành
                <strong>%s</strong> lúc %s. Thư khôi phục mật khẩu từ nay sẽ gửi tới email mới.</p>
                <p>Nếu không phải bạn, hãy đăng nhập và đổi mật khẩu ngay, hoặc liên hệ Quản trị gia đình.</p>
                """.formatted(esc(displayName), esc(username), esc(newEmailMasked), esc(at));
        return new Mail(subject, text, html);
    }

    /** do***@example.com */
    public static String maskEmail(String email) {
        if (email == null) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        String local = email.substring(0, at);
        String keep = local.substring(0, Math.min(2, local.length()));
        return keep + "***" + email.substring(at);
    }

    /** Thoát ký tự HTML để tránh chèn mã vào thư. */
    static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
