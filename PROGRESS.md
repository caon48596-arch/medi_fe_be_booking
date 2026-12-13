# Tiến độ dự án — Phòng khám Đa khoa An Tâm (`feat/an-tam-clinic-upgrade`)

Cập nhật lần cuối: 2026-12-13

## Tổng quan các phần đã hoàn thành

| Phần | Nội dung chính | Trạng thái | Commit |
|---|---|---|---|
| **Phần 1** | Đổi thương hiệu Phòng khám Đa khoa An Tâm, giới hạn 2 chuyên khoa (Nội tổng quát & Nhi), vá lỗi bảo mật và UI | Hoàn tất | `659d06a` |
| **Phần 2** | Cây danh mục Khoa → Bệnh → Triệu chứng, API gợi ý khoa, trang quản trị danh mục | Hoàn tất | `afa7cda` |
| **Phần 3A** | Cố định khoa khám, gợi ý ưu tiên theo độ tuổi, đặt lịch bác sĩ/slot an toàn đồng thời | Hoàn tất | `b4facbf` |
| **Phần 3B** | Đăng ký/đăng nhập phụ huynh, hồ sơ bé (ngày sinh tự tính tuổi theo ngày khám), phân quyền 403 chặt chẽ & tối ưu OTP UI | Hoàn tất | `97d41e6`, `034bc25` |
| **Phần 4** | Khám lâm sàng gắn 1-1 lịch hẹn, đối chiếu dị ứng theo tên thuốc (bỏ qua cụm "không/không có/chưa rõ", không so lời dặn), lưu xác nhận override khi tạo/sửa đơn, ngày tái khám, phí khám/thuốc, in Đơn thuốc & Phiếu thu A4/A5 | Hoàn tất | `731aac6` |
| **Phần 5** | Tối ưu giao diện điện thoại (360–430px) cho menu, đặt lịch, chọn giờ, hồ sơ bé, bảng lịch hẹn, form khám/modal và in đơn; chạy toàn bộ test & build | Hoàn tất | `ea50139` |
| **Tài liệu** | Bổ sung `README.md` và `PROGRESS.md` | Hoàn tất | *(commit hiện tại)* |

## Chưa thực hiện / Phạm vi giữ nguyên

- **Phần 3C (nhắc lịch hẹn tự động):** Chưa triển khai theo yêu cầu hiện tại.
- **Git & Triển khai:** Chưa push, chưa merge vào `main`, chưa deploy lên EC2.
- **Database thật:** Container `emedical-postgres` (`emedical_db`) không bị chỉnh sửa trong quá trình kiểm thử.

## Kết quả kiểm thử & build đã xác minh

1. **Kiểm thử trên bản sao PostgreSQL cô lập có dữ liệu cũ (Phần 4):**
   - Tạo container tạm `emedical-postgres-test-copy` (`postgres:16-alpine`, cổng `55432`), restore schema từ bản dump của `emedical_db` và nạp dữ liệu mẫu cũ vào `users`, `doctors`, `doctor_slots`, `appoinments`, `medical_records`.
   - Chạy `ClinicalExamAndPrescriptionPart4Test` với `spring.jpa.hibernate.ddl-auto=update`: **3/3 test pass** (`0 failures, 0 errors, 0 skipped`), migration 9 bảng thành công và giữ nguyên dữ liệu cũ.
   - Đã xóa container tạm sau khi test và kiểm tra `emedical-postgres` vẫn nguyên vẹn (5 bảng, 0 bản ghi).
2. **Build trọn gói (`npm run build`):**
   - Vite build frontend sạch vào `src/main/resources/static` và đóng gói `target/booking-0.0.1-SNAPSHOT.jar` thành công.
3. **Toàn bộ bộ test Maven (`.\mvnw.cmd test` trên H2):**
   - **34/34 test pass** (`0 failures, 0 errors, 0 skipped`).
