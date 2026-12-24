package com.familyfinance.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rút gọn email xác nhận đơn hàng Shopee thành văn bản ngắn trước khi gửi cho Gemini. */
public class ShopeeParser {

   public static String optimizeForAiFromFile(String filePath) throws IOException {
        File input = new File(filePath);
        Document doc = Jsoup.parse(input, "UTF-8");

        // 1. Chuyển đổi và dọn dẹp HTML
        String fullCleanText = processDocument(doc);

        // 2. Cắt bỏ râu ria phần đuôi (hướng dẫn khiếu nại, địa chỉ...)
        return extractCoreOrderInfo(fullCleanText);
    }
    /** Làm sạch HTML của email rồi cắt phần cuối thư; trả về văn bản chỉ còn thông tin đơn hàng. */
    public static String optimizeForAi(String input) throws IOException {
        Document doc = Jsoup.parse(input, "UTF-8");

        // 1. Chuyển đổi và dọn dẹp HTML
        String fullCleanText = processDocument(doc);

        // 2. Cắt bỏ râu ria phần đuôi (hướng dẫn khiếu nại, địa chỉ...)
        return extractCoreOrderInfo(fullCleanText);
    }


    /** Bỏ toàn bộ nội dung từ mục "BƯỚC TIẾP THEO" trở đi. */
    private static String extractCoreOrderInfo(String cleanText) {
        // Cắt bỏ mọi thứ từ "BƯỚC TIẾP THEO" trở đi
        String endMarker = "BƯỚC TIẾP THEO";
        int endIndex = cleanText.indexOf(endMarker);

        if (endIndex != -1) {
            // Bắt đầu lấy từ vị trí 0 (chứa lời chào và ngày giao) đến trước BƯỚC TIẾP THEO
            return cleanText.substring(0, endIndex).trim();
        }

        return cleanText;
    }

    /** Xóa thẻ không cần thiết, lọc ảnh rác, giữ liên kết ảnh sản phẩm và trả về văn bản thuần. */
    private static String processDocument(Document doc) {
        // Xóa phần đầu trang và script
        doc.select("head, style, script, meta, link, noscript").remove();

        // XỬ LÝ HÌNH ẢNH: Lọc rác và giữ lại Link Ảnh Sản Phẩm
        Elements images = doc.select("img");
        for (Element img : images) {
            String src = img.attr("src");
            String width = img.attr("width");

            // Xóa ảnh pixel ẩn (width=1), icon FB/Insta (width=40), icon tải App (width=130)
            if ("1".equals(width) || "40".equals(width) || "130".equals(width) || src.contains("tracking")) {
                img.remove();
            } else {
                // Với ảnh sản phẩm, biến thẻ <img src="..."> thành dạng Text Link [Ảnh sản phẩm](url)
                img.replaceWith(new TextNode(" [Ảnh Sản Phẩm](" + src + ") "));
            }
        }

        // XỬ LÝ LINK: Biến thẻ <a> thành dạng Markdown
        Elements links = doc.select("a[href]");
        for (Element link : links) {
            String url = link.attr("href");
            String text = link.text().trim();
            if (!text.isEmpty()) {
                link.text("[" + text + "](" + url + ")");
            }
        }

        // Định dạng cấu trúc cho Text (xuống dòng, ngăn cách bảng)
        doc.select("br").append("\\n");
        doc.select("p, div, tr, li, h1, h2, h3").prepend("\\n");
        doc.select("td, th").append(" | ");

        // Trích xuất text
        String plainText = doc.text();

        // Dọn dẹp ký tự thừa và căn chỉnh lại khoảng trắng
        plainText = plainText.replace("\\n", "\n");
        plainText = plainText.replace("&nbsp;", " ");
        plainText = plainText.replaceAll("[ \\t]{2,}", " ");
        plainText = plainText.replaceAll("(?m)^[ \\t]*\\r?\\n", "");
        plainText = plainText.replaceAll("(?m)^ \\| | \\|$", "");

        return plainText.trim();
    }

    /** Chạy thử bộ lọc với một file trên máy phát triển; ứng dụng không gọi hàm này. */
    public static void main(String[] args) {
        String filePath = "C:\\a\\pt\\Pasted text.txt"; // Thay bằng đường dẫn của bạn

        try {
            String finalData = optimizeForAiFromFile(filePath);
            System.out.println("====== KẾT QUẢ ĐÃ LỌC CHO AI ======\n");
            System.out.println(finalData);
        } catch (IOException e) {
            System.err.println("Lỗi khi đọc file: " + e.getMessage());
        }
    }
    }
