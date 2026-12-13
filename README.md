# Hệ thống Đặt lịch Khám bệnh — Phòng khám Đa khoa An Tâm

Ứng dụng web quản lý đặt lịch khám bệnh trực tuyến, hồ sơ bệnh nhi và phiếu khám lâm sàng cho **Phòng khám Đa khoa An Tâm**, tập trung cố định vào 2 chuyên khoa: **Nội tổng quát** và **Nhi**.

---

## Công nghệ sử dụng

- **Backend:** Java 21, Spring Boot 3.2.5, Spring Security (BCrypt, Session-based Auth), Spring Data JPA / Hibernate, Spring Session Data Redis, JavaMailSender.
- **Frontend:** React 18, Vite 5, Axios, Lucide React, QRCode.
- **Cơ sở dữ liệu & Bộ nhớ đệm:** PostgreSQL 16, Redis 7, H2 (môi trường test đơn vị/tích hợp mặc định).
- **Đóng gói & Triển khai:** Docker, Docker Compose, Nginx Reverse Proxy.

---

## Yêu cầu cài đặt

- **Java Development Kit (JDK) 21** (dùng kèm Maven Wrapper `mvnw` / `mvnw.cmd`).
- **Node.js & npm** (phiên bản hỗ trợ Vite 5 / React 18).
- **Docker & Docker Compose** (để chạy PostgreSQL 16 và Redis 7 ở local hoặc triển khai container).

---

## Biến môi trường

Sao chép `.env.example` thành `.env` rồi tự điền cấu hình phù hợp cho môi trường chạy. Không commit file `.env` hay thông tin nhạy cảm lên Git.

| Tên biến | Ý nghĩa |
|---|---|
| `HTTP_PORT` | Cổng HTTP công khai của Nginx Reverse Proxy |
| `BACKEND_PORT` | Cổng ánh xạ container backend |
| `SERVER_PORT` | Cổng lắng nghe của ứng dụng Spring Boot |
| `SERVER_ADDRESS` | Địa chỉ bind của máy chủ Spring Boot |
| `DB_HOST` | Địa chỉ máy chủ PostgreSQL |
| `DB_PORT` | Cổng kết nối PostgreSQL |
| `DB_NAME` | Tên database PostgreSQL |
| `DB_USER` | Tên người dùng kết nối PostgreSQL |
| `DB_PASSWORD` | Mật khẩu kết nối PostgreSQL |
| `SPRING_DATASOURCE_URL` | Chuỗi JDBC URL ghi đè nguồn dữ liệu Spring Boot |
| `SPRING_DATASOURCE_USERNAME` | Tên đăng nhập JDBC ghi đè |
| `SPRING_DATASOURCE_PASSWORD` | Mật khẩu JDBC ghi đè |
| `REDIS_HOST` | Địa chỉ máy chủ Redis |
| `REDIS_PORT` | Cổng kết nối Redis |
| `REDIS_PASSWORD` | Mật khẩu kết nối Redis (nếu có) |
| `SPRING_DATA_REDIS_HOST` | Địa chỉ Redis ghi đè cho Spring Data |
| `SPRING_DATA_REDIS_PORT` | Cổng Redis ghi đè cho Spring Data |
| `SPRING_DATA_REDIS_PASSWORD` | Mật khẩu Redis ghi đè cho Spring Data |
| `JPA_DDL_AUTO` | Chế độ tự động cập nhật schema của Hibernate |
| `JPA_SHOW_SQL` | Bật/tắt log câu lệnh SQL của Hibernate |
| `SESSION_STORE_TYPE` | Loại lưu trữ session của Spring Session (`redis` hoặc `none`) |
| `SESSION_COOKIE_SAME_SITE` | Thuộc tính `SameSite` cho session cookie |
| `SESSION_COOKIE_SECURE` | Bật cookie `Secure` khi chạy qua HTTPS |
| `CORS_ALLOWED_ORIGINS` | Danh sách origin được phép gọi API qua CORS |
| `MAIL_HOST` | Máy chủ SMTP gửi email OTP |
| `MAIL_PORT` | Cổng SMTP |
| `MAIL_USERNAME` | Tài khoản email gửi OTP |
| `MAIL_PASSWORD` | Mật khẩu ứng dụng (App Password) của email gửi OTP |
| `MAIL_SMTP_AUTH` | Bật xác thực SMTP |
| `MAIL_SMTP_STARTTLS` | Bật mã hóa STARTTLS cho kết nối SMTP |
| `MAIL_FROM` | Địa chỉ email hiển thị ở trường người gửi |
| `MAIL_FROM_NAME` | Tên hiển thị của phòng khám khi gửi email |
| `MAIL_ENABLED` | Bật/tắt tính năng gửi email SMTP |
| `MAIL_FALLBACK_ON_ERROR` | Cấp OTP dự phòng nếu chưa cấu hình SMTP hoặc gửi mail lỗi |
| `JAVA_OPTS` | Tham số bộ nhớ JVM khi chạy container backend |
| `VITE_API_URL` | URL API cơ sở cho frontend (để trống để dùng cùng origin) |
| `VITE_BACKEND_TARGET` | URL backend đích cho Vite Dev Proxy |

---

## Cách chạy và kiểm thử

### 1. Chuẩn bị file môi trường
```bash
cp .env.example .env
```
Chỉnh sửa các giá trị DB, Redis và Gmail App Password (nếu muốn gửi OTP qua email thật) trong `.env`.

### 2. Chạy môi trường lập trình (Local Dev)
```bash
# Khởi động PostgreSQL (5432) và Redis (6379)
docker compose up -d

# Cài dependencies (lần đầu)
npm install
npm --prefix frontend install

# Chạy song song Backend (8080) và Frontend Vite (5173)
npm run dev
```

### 3. Build trọn gói (Frontend gộp vào Spring Boot JAR)
```bash
npm run build
```

### 4. Chạy bằng Docker Compose đầy đủ (Frontend Nginx + Backend + Postgres + Redis)
```bash
docker compose -f docker-compose.ec2.yml up -d --build
```
Xem thêm hướng dẫn triển khai chi tiết tại [DEPLOY.md](DEPLOY.md).

### 5. Chạy bộ kiểm thử (Tests)
- **Chạy toàn bộ test tích hợp trên H2 (mặc định):**
  ```powershell
  .\mvnw.cmd test
  ```
  (Trên Linux/macOS dùng `./mvnw test`.)

- **Chạy test trên bản sao PostgreSQL cô lập (không đụng database thật):**
  Khởi tạo một container PostgreSQL tạm ở cổng khác (ví dụ `55432`), nạp schema/dữ liệu cần kiểm tra và truyền các biến môi trường `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_DRIVER_CLASS_NAME`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_JPA_DATABASE_PLATFORM=org.hibernate.dialect.PostgreSQLDialect`, `SPRING_JPA_HIBERNATE_DDL_AUTO=update` khi chạy `./mvnw test -Dtest=ClinicalExamAndPrescriptionPart4Test`.

---

## Các vai trò và chức năng

1. **Khách (không cần đăng nhập)**
   - Xem thông tin giới thiệu Phòng khám Đa khoa An Tâm (Nội tổng quát & Nhi).
   - Đặt lịch khám nhanh: nhập thông tin bệnh nhân (tuổi/tháng tuổi cho trẻ dưới 1 tuổi, cân nặng, tiền sử dị ứng), chọn triệu chứng; hệ thống ưu tiên gợi ý chuyên khoa theo độ tuổi trước khi đối chiếu triệu chứng và cảnh báo dấu hiệu nguy hiểm cần đi cấp cứu.
   - Chọn bác sĩ theo chuyên khoa và khung giờ trống (an toàn đồng thời khi đặt slot).
   - Tra cứu lịch hẹn, đổi giờ hoặc hủy lịch bằng mã lịch hẹn + số điện thoại, xem phiếu hẹn kèm mã QR.

2. **Phụ huynh / Bệnh nhân (`ROLE_USER`)**
   - Đăng ký và đăng nhập xác thực 2 bước bằng OTP.
   - Quản lý **Hồ sơ bé**: lưu ngày sinh (tự tính tuổi/tháng tuổi theo ngày khám), giới tính, cân nặng, tiền sử dị ứng, ghi chú tiêm chủng; quản lý **Lịch tiêm chủng của bé** (tự nhập các mũi tiêm dự kiến / đã tiêm, không tự bịa lịch); chỉ chủ sở hữu mới truy cập được hồ sơ của mình (`403 Forbidden` nếu truy cập trái phép).
   - **Theo dõi sức khỏe người lớn (Phần 3C):** tự ghi nhận chỉ số huyết áp (tâm thu / tâm trương), đường huyết (`mg/dL` hoặc `mmol/L`), bối cảnh đo và xem lại lịch sử.
   - **Lịch tái khám & Nhắc lịch tự động (Phần 3C):** xem danh sách ngày tái khám từ bác sĩ và trạng thái gửi email nhắc tự động (chỉ gửi 1 lần, không gửi trùng).
   - Đặt lịch nhanh từ hồ sơ bé, xem lịch sử đặt lịch và xem/in **Đơn thuốc** hoặc **Phiếu thu** (khổ A4/A5).

3. **Bác sĩ (`ROLE_DOCTOR`)**
   - Đăng nhập bằng OTP và quản lý khung giờ làm việc (tạo nhanh ca khám, khóa khung giờ bận).
   - Xem danh sách bệnh nhân trong ngày hoặc toàn bộ (hiển thị tuổi, cân nặng, tiền sử dị ứng, triệu chứng, ngày tái khám và cảnh báo dấu hiệu nguy hiểm).
   - Xem/nhập **Lịch tiêm chủng** của bé có lịch hẹn với mình và xem chỉ số **Huyết áp / Đường huyết** của bệnh nhân có lịch hẹn với mình (trả về `403 Forbidden` nếu không có lịch hẹn).
   - Xác nhận, từ chối hoặc hoàn thành lịch khám (hoàn thành xong tự mở lại slot).
   - Lập hoặc cập nhật phiếu khám gắn 1-1 với lịch hẹn: nhập chẩn đoán, đơn thuốc, lời dặn, ngày tái khám, phí khám và tiền thuốc; tự động đối chiếu tên thuốc với tiền sử dị ứng và yêu cầu bác sĩ xác nhận trước khi lưu đè; in Đơn thuốc và Phiếu thu (khổ A4/A5).

4. **Quản trị viên (`ROLE_ADMIN`)**
   - Quản lý danh sách bác sĩ (tạo mới, cập nhật thông tin, khóa/mở khóa, xóa; giới hạn 2 chuyên khoa Nội tổng quát và Nhi).
   - Theo dõi, xác nhận, hoàn tất hoặc hủy lịch hẹn toàn phòng khám.
   - Quản lý cây danh mục **Khoa → Bệnh → Triệu chứng** (bao gồm đánh dấu triệu chứng nguy hiểm).

---

## Cách tạo tài khoản demo

Hệ thống **không** tự tạo sẵn tài khoản demo với mật khẩu mặc định trong mã nguồn. Để tạo tài khoản dùng thử:

1. **Tài khoản Phụ huynh / Bệnh nhân (`ROLE_USER`):**
   - Mở giao diện **Đăng nhập / Đăng ký** → chọn tab đăng ký để tạo tài khoản mới (hoặc gọi `POST /api/user/register`).
2. **Tài khoản Quản trị viên (`ROLE_ADMIN`):**
   - Đăng ký một tài khoản qua giao diện/API với mật khẩu tự chọn, sau đó cập nhật cột `role` thành `ROLE_ADMIN` (và đảm bảo `active = true`) trực tiếp trong bảng `users` của PostgreSQL; hoặc `INSERT` bản ghi vào bảng `users` với mật khẩu đã băm bằng BCrypt (cost 12).
3. **Tài khoản Bác sĩ (`ROLE_DOCTOR`):**
   - Đăng nhập bằng tài khoản `ROLE_ADMIN` → vào trang **Quản trị hệ thống** → tạo tài khoản bác sĩ mới với chuyên khoa `Nội tổng quát` hoặc `Nhi` và mật khẩu tự chọn.

---

## Giới hạn hiện tại

- **Cảnh báo dị ứng mang tính hỗ trợ:** Hệ thống chỉ so khớp phần tên thuốc (trước dấu phân cách hướng dẫn) với danh sách dị ứng bệnh nhân đã khai; không thay thế việc bác sĩ kiểm tra lâm sàng và tiền sử dị ứng thực tế.
- **Email OTP & Nhắc lịch:** Khi chưa cấu hình SMTP hoặc SMTP lỗi (và `MAIL_FALLBACK_ON_ERROR=true`), hệ thống trả OTP dự phòng thay vì gửi email thật; các email nhắc lịch hẹn / nhắc tái khám cần cấu hình Gmail SMTP hợp lệ để gửi ra ngoài.
- **Kênh ngoài:** Chưa tích hợp cổng thanh toán trực tuyến hay gửi tin nhắn SMS.
