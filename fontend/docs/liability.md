
---

# 📄 2. `liability.md`

```md id="liability001"
# Liability (Khoản nợ)

## Definition

Liability đại diện cho khoản nợ:

Ví dụ:
- Thẻ tín dụng tháng 4
- Nợ cá nhân

---

## Fields

- id: UUID
- principalAmount: tổng nợ
- remainingAmount: còn lại
- status: ACTIVE | PAID_OFF

---

## Business Logic

### 1. Attach Order

- Input: orderIds, liabilityId
- Điều kiện:
  - Order chưa có liability
- Hành động:
  - set order.liabilityId
  - cộng tiền

---

### 2. Detach Order

- Input: orderIds
- Điều kiện:
  - Order đang có liability
- Hành động:
  - set liabilityId = null
  - trừ tiền

---

### 3. Payment

- Trả tiền → giảm remainingAmount

---

## Important Notes

- Không lưu list order trong liability
- Source of truth là bảng Order