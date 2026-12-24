# Family Finance – Quản lý tài chính gia đình

Bài tập lớn – Đỗ Thanh Đô, mã sinh viên B23DTCN019.

Ứng dụng web ghi thu chi, quỹ, khoản nợ, đơn hàng Shopee và chốt sổ theo tháng cho một gia đình.

## Thư mục

| Thư mục | Nội dung |
|---|---|
| `backend/` | API Spring Boot 3.5, Java 21 |
| `backend/sql/` | Script CSDL và dữ liệu mẫu, xem [README](backend/sql/README.md) |
| `fontend/` | Giao diện React 18 + Vite |
| `docs/` | Giải thích CSDL |

## Cài đặt

Cần Java 21, Node.js 20 trở lên và PostgreSQL 16.

1. Dựng CSDL theo mục "Dựng database mới (nhanh)" trong [backend/sql/README.md](backend/sql/README.md).
2. Chép `backend/application-local.example.yml` thành `backend/application-local.yml` và điền giá trị của bạn.
3. Chạy backend (cổng 8088): trong `backend/`, chạy `./mvnw spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=Asia/Ho_Chi_Minh"`.
4. Chép `fontend/.env.example` thành `fontend/.env.local`. Trong `fontend/`, chạy `npm ci` rồi `npm run dev` (cổng 5173).

## Kiểm thử

Test tích hợp tự dựng PostgreSQL bằng Testcontainers nên cần Docker đang chạy. Trong `backend/`:

```
./mvnw test "-DargLine=-Dapi.version=1.44 -Duser.timezone=Asia/Ho_Chi_Minh"
```

Thiếu `-Dapi.version=1.44` trên Docker 29, các test tích hợp sẽ bị bỏ qua. Dữ liệu test là dữ liệu giả.

Chú thích trong code có nhắc tới `specs/`: đó là tài liệu thiết kế nội bộ, không kèm trong repo này.
