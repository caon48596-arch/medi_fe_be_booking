# HƯỚNG DẪN TRIỂN KHAI VÀ CHẠY DỰ ÁN (EC2 & LOCAL DEPLOYMENT GUIDE)

Dự án gồm **Spring Boot 3.2.5 / Java 21 (Backend)** + **ReactJS Vite (Frontend)** + **PostgreSQL 16 & Redis 7** + **Nginx Reverse Proxy**.

Hệ thống được chuẩn hóa **không phụ thuộc IP cố định**: tự động hoạt động trên mọi **AWS EC2 Public IPv4**, **Elastic IP**, **EC2 Public DNS (`ec2-*.compute.amazonaws.com`)**, **ALB**, hoặc **Custom Domain** ngay cả khi Stop/Start máy chủ làm đổi IP.

---

## 🚀 Cách 1: Triển khai lên máy chủ AWS EC2 bằng Docker Compose (Khuyên dùng)

Chỉ cần mở cổng **80 (HTTP)** (và **443** nếu dùng SSL) trong **EC2 Security Group** (Inbound), và đảm bảo Outbound cho phép cổng **587 / 465** nếu gửi mail Gmail SMTP:

```bash
# 0. (Khuyên dùng cho EC2 t2.micro / t3.micro 1GB RAM) Tạo Swap 2GB để build Docker không bị tràn RAM (OOM)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile

# 1. Tạo file cấu hình môi trường (tùy chỉnh mật khẩu DB/Mail nếu cần)
cp .env.example .env

# 2. Khởi chạy toàn bộ Postgres + Redis + Backend + Frontend (Nginx cổng 80)
docker compose -f docker-compose.ec2.yml up -d --build
# Hoặc dùng profile trên file mặc định:
# docker compose --profile ec2 up -d --build
```

- Truy cập ngay tại: **`http://<EC2_PUBLIC_IP>`**
- Kiểm tra trạng thái Backend qua Reverse Proxy: **`http://<EC2_PUBLIC_IP>/api/health`**

### 📧 Lưu ý cấu hình Gmail OTP trên EC2 (tránh lỗi `Authentication failed`)
- **Không dùng mật khẩu đăng nhập Gmail thông thường** cho `MAIL_PASSWORD`. Google yêu cầu:
  1. Bật **Xác minh 2 bước (2-Step Verification)** trên tài khoản Gmail gửi OTP.
  2. Tạo **Mật khẩu ứng dụng (App Password 16 ký tự)** tại `https://myaccount.google.com/apppasswords` và điền vào `MAIL_PASSWORD` trong `.env`.
- Hệ thống mặc định bật `MAIL_FALLBACK_ON_ERROR=true`: nếu chưa cấu hình Gmail hoặc SMTP trên EC2 gặp sự cố tạm thời, đăng nhập vẫn không bị chặn mà tự động cấp OTP dự phòng. Khi cần chế độ chặt (chỉ cho phép gửi qua email), đặt `MAIL_FALLBACK_ON_ERROR=false`.

---

## ⚡ Cách 2: Triển khai trên EC2 bằng File JAR + Host Nginx (Không dùng Docker cho App)

### Bước 1: Build trọn gói (Frontend gộp sẵn vào `src/main/resources/static` + JAR)
```bash
npm run build
# Hoặc chạy từng bước:
# cd frontend && npm install && npm run build:backend && cd ..
# ./mvnw clean package -DskipTests
```

### Bước 2: Chạy Backend Spring Boot trên EC2
```bash
export DB_HOST=127.0.0.1 DB_USER=postgres DB_PASSWORD=postgres REDIS_HOST=127.0.0.1
nohup java -Xms256m -Xmx512m -jar target/booking-0.0.1-SNAPSHOT.jar > backend.log 2>&1 &
```
- Nếu truy cập trực tiếp qua cổng 8080: mở Inbound Rule port `8080` và vào **`http://<EC2_PUBLIC_IP>:8080`**.
- Nếu đi qua **Host Nginx cổng 80**: sao chép `deploy/nginx-ec2.conf` vào `/etc/nginx/conf.d/emedical.conf` (xóa `default` cũ nếu trùng `default_server`), kiểm tra `sudo nginx -t && sudo systemctl reload nginx`, rồi truy cập **`http://<EC2_PUBLIC_IP>`**.

---

## 💻 Cách 3: Chạy môi trường Lập trình (Local Dev Mode)

```bash
# 1. Khởi động Postgres (5432) & Redis (6379)
docker compose up -d

# 2. Khởi chạy song song Backend (8080) & Frontend Vite (5173)
npm run dev
```

---

## 🔧 Điểm nổi bật tương thích mọi máy chủ EC2
1. **Hỗ trợ kép `/*` và `/api/*`**: Toàn bộ Controller và `SecurityConfig` hỗ trợ đồng thời cả đường dẫn gốc và tiền tố `/api/*`, tương thích tuyệt đối với mọi cấu hình Nginx / AWS ALB Reverse Proxy.
2. **Frontend API động thông minh**: Mặc định gọi tương đối cùng Origin (`/api/...`), tự động bỏ qua cấu hình `localhost` cũ khi chạy trên IP/Domain máy chủ thực tế, đồng thời hỗ trợ đổi URL nóng và kiểm tra `/api/health` ngay trên nút **Cài đặt (Bánh răng)**.
3. **Biến môi trường toàn diện**: Hỗ trợ cấu hình `DB_*`, `REDIS_*`, `CORS_ALLOWED_ORIGINS`, `SESSION_COOKIE_*`, `MAIL_*`, `JAVA_OPTS` qua biến môi trường EC2 hoặc `.env`.
