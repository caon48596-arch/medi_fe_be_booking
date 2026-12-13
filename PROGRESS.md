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
| **Lịch tiêm & Phần 3C** | Lịch tiêm chủng của bé (nhập tay theo quyền Phụ huynh/Bác sĩ/Admin, không tự bịa lịch); bệnh nhân người lớn ghi huyết áp & đường huyết; bác sĩ chỉ xem bệnh nhân có lịch hẹn (`403` nếu trái phép); hiển thị ngày tái khám & scheduler gửi email nhắc tái khám không trùng lặp | Hoàn tất | `58a702d` |
| **Tài liệu** | Cập nhật `README.md` và `PROGRESS.md` | Hoàn tất | `b4180ac`, `58a702d` |
| **Bàn khám HIS Bác sĩ** | Nâng cấp giao diện bàn khám ngoại trú 1 màn hình (Split-View hàng đợi + Khối A/B/C/D/E), trạng thái `IN_PROGRESS` & 3 mốc thời gian, sinh hiệu, ICD/CLS, bảng kê liệu trình thuốc Sáng/Trưa/Chiều/Tối, Modal Lịch sử khám & Dùng toa cũ (`GET /api/medical-records/patient-history`), bản in A5/A4 nâng cấp | Hoàn tất (chờ user test tay & xác nhận commit) | *(chưa commit)* |
| **Dual Web HIS + Mobile PWA** | Cấu hình PWA (`manifest.webmanifest`, icon 192/512, safe-area), điều hướng kép (`Navbar` + `MobileBottomNav` theo vai trò), nút gạt mật độ `Gọn (HIS) | Thoáng` cho Bác sĩ & Admin (`localStorage`), sub-tab 3 bước bàn khám trên mobile (`< 768px`), tab `Tổng quan` & `Bệnh nhân` cho Admin, full-screen sheet & `font-size >= 16px` chống zoom iOS | Hoàn tất (chờ user test tay & xác nhận commit) | *(chưa commit)* |
| **Tinh gọn Auth, Tự động phân bổ BS & Ca 07:30–20:00** | Tách riêng cổng **Dành cho Bác sĩ (Đăng nhập)** (chỉ đăng nhập `ROLE_DOCTOR`/`ROLE_ADMIN`, khóa đăng ký bác sĩ công khai); tinh gọn đăng ký Bệnh nhân (chỉ Tên đăng nhập, SĐT bắt buộc, Email không bắt buộc nullable/đăng nhập thẳng không chặn OTP, Mật khẩu); gỡ bỏ UI dấu hiệu nguy hiểm/cấp cứu 115; bỏ bước chọn Bác sĩ khi đặt lịch (gộp khung giờ trống theo buổi Sáng/Chiều/Tối qua `GET /api/doctor-slots/available` & tự động phân bổ bác sĩ ít ca nhất trong ngày); nâng cấp quản lý khung giờ bác sĩ `07:30 – 20:00` theo thời lượng `15/30/45/60` phút, chọn nhanh Buổi & lưới checkbox `POST /api/doctor-slots/batch-sync` (giữ nguyên ca đã đặt) | Hoàn tất (42/42 test H2 pass, frontend build sạch) | *(chưa commit)* |

## Phạm vi giữ nguyên (chưa thực hiện theo yêu cầu)

- **Git & Triển khai:** Chưa push, chưa merge vào `main`, chưa deploy lên EC2.
- **Database thật:** Container `emedical-postgres` (`emedical_db`) không bị chỉnh sửa trong quá trình kiểm thử.

## Kết quả kiểm thử & đối chiếu bản sao PostgreSQL

1. **Kiểm thử trên bản sao PostgreSQL cô lập có dữ liệu cũ (trước/sau):**
   - Tạo container tạm `emedical-postgres-test-copy` (`postgres:16-alpine`, cổng `55432`), restore schema từ bản dump của `emedical_db` và nạp dữ liệu mẫu cũ (`legacy_user_before`, `legacy_doc_before`, `Benh Nhan Cu Before`) vào 5 bảng (`users`, `doctors`, `doctor_slots`, `appoinments`, `medical_records`).
   - Đếm **TRƯỚC** khi chạy test: mỗi bảng có đúng `1` bản ghi dữ liệu cũ.
   - Chạy `ClinicalExamAndPrescriptionPart4Test` + `VaccinationAndAdultHealthPart3CTest` với `spring.jpa.hibernate.ddl-auto=update`: **6/6 test pass** (`0 failures, 0 errors, 0 skipped`).
   - Đếm **SAU** khi chạy test: cả 5 bản ghi dữ liệu cũ đều còn nguyên (`1/1` ở mỗi bảng); schema nâng cấp đầy đủ 11 bảng gồm `child_vaccinations`, `patient_health_metrics` và các cột `follow_up_reminder_sent`, `follow_up_reminder_sent_at` trên `medical_records`.
   - Đã xóa container tạm `emedical-postgres-test-copy` và xác nhận `emedical-postgres` vẫn nguyên vẹn (5 bảng, 0 bản ghi).
2. **Build trọn gói (`npm run build`):**
   - Vite build frontend sạch vào `src/main/resources/static` và đóng gói `target/booking-0.0.1-SNAPSHOT.jar` thành công.
3. **Toàn bộ bộ test Maven (`.\mvnw.cmd test` trên H2):**
   - **42/42 test pass** (`0 failures, 0 errors, 0 skipped`), bao gồm `DoctorHisWorkbenchTest` và `StreamlinedAuthAutoAssignAndShiftsTest` (đăng ký bệnh nhân không email + đăng nhập thẳng bằng username/SĐT, chặn `ROLE_USER` vào cổng bác sĩ & khóa `/doctor/register`, sync khung giờ `07:30–20:00` theo `15/30/45/60` phút giữ nguyên slot `BOOKED`, gộp slot trống `GET /api/doctor-slots/available` và tự động phân bổ bác sĩ ít ca nhất trong ngày).
