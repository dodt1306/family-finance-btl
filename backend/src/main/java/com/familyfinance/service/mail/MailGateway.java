package com.familyfinance.service.mail;

/** 010 research R12: cổng gửi thư. Cài đặt theo app.mail.mode: log (mặc định) hoặc smtp. */
public interface MailGateway {

    /** Ném exception khi gửi lỗi; MailService ghi nhận kết quả. */
    void send(String to, String subject, String text, String html);
}
