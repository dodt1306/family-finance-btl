# 📘 Finance Family API Documentation

Base URL:
http://localhost:8088

---

# 🔐 Authentication

## Login

### Endpoint

POST /api/auth/login

### Request

```json
{
  "username": "admin",
  "password": "password1"
}
```

### Response

```json
{
  "token": "JWT_TOKEN"
}
```

### Description

* Đăng nhập hệ thống
* Trả về JWT token để sử dụng cho các API khác

---

## 🔑 Authorization

Tất cả API (trừ login) cần header:

```text
Authorization: Bearer <JWT>
```

---

# 📦 Order APIs

## 1. Get Orders

### Endpoint

GET /api/orders

### Headers

Authorization: Bearer {token}

### Response

```json
[
  {
    "id": 1,
    "orderId": "SPX123",
    "totalPayment": 500000,
    "liabilitiesId": null
  }
]
```

### Description

* Lấy danh sách đơn hàng
* Mỗi order có thể:

  * chưa có liability
  * hoặc đã gắn vào liability

---

# 🔗 Liability APIs

## 2. Attach Multiple Orders

### Endpoint

POST /api/liabilities/attach-multiple?liabilityId={uuid}

### Headers

Authorization: Bearer {token}

### Request Body

```json
[
  14,
  15,
  16
]
```

### Description

Gắn nhiều order vào một liability.

---

### Business Rules

* Mỗi order chỉ thuộc 1 liability
* Order phải chưa có liability trước khi attach
* Không attach trùng

---

### Side Effects

Sau khi attach:

* order.liabilitiesId = liabilityId
* liability.principalAmount tăng
* liability.remainingAmount tăng

---

## 3. Detach Multiple Orders

### Endpoint

POST /api/liabilities/detach-multiple?liabilityId={uuid}

### Headers

Authorization: Bearer {token}

### Request Body

```json
[
  14,
  15,
  16,
  17
]
```

### Description

Gỡ nhiều order khỏi liability.

---

### Business Rules

* Order phải đang thuộc liability
* Có thể detach nhiều order cùng lúc

---

### Side Effects

Sau khi detach:

* order.liabilitiesId = null
* liability.principalAmount giảm
* liability.remainingAmount giảm

---

# 🧠 Business Model

## Relationship

```text
Order (many) ---> Liability (one)
```

---

## Core Logic

* Liability = tổng tiền của tất cả order thuộc nó
* Order là nguồn dữ liệu chính (source of truth)

---

## Attach Flow

1. User chọn nhiều order
2. Chọn liability
3. Gọi API attach-multiple
4. Backend:

   * cập nhật order.liabilitiesId
   * cộng tiền vào liability

---

## Detach Flow

1. User chọn order
2. Gọi API detach-multiple
3. Backend:

   * set liabilitiesId = null
   * trừ tiền khỏi liability

---

# ⚠️ Invariant (QUAN TRỌNG)

```text
SUM(order.totalPayment WHERE liabilitiesId = X)
= liability.principalAmount
```

Nếu sai → hệ thống bị lệch tiền

---

# 🚨 Error Cases

* Token không hợp lệ
* Order không tồn tại
* Order đã attach
* Liability không tồn tại
* Attach trùng order

---

# 💡 Notes

* Không lưu danh sách order trong liability
* Quan hệ được quản lý qua order.liabilitiesId
* Batch API giúp tối ưu performance

---

# 🤖 AI Context (Quan trọng cho AI đọc)

System này:

* Quản lý đơn hàng (Order)
* Gom đơn hàng thành khoản nợ (Liability)

Key logic:

* attachMultiple = cộng tiền
* detachMultiple = trừ tiền
* 1 order chỉ thuộc 1 liability

Use case:

* Gom đơn Shopee vào nợ thẻ tín dụng
* Theo dõi chi tiêu theo tháng
