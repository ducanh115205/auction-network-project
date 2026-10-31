# Server Module

Một ứng dụng Spring Boot chứa hai source tree ngang cấp dưới `src`:

```text
src/
├── main/
│   ├── java/com/javaweb/            # Spring REST và nghiệp vụ
│   │   └── DemoApplication.java     # Điểm khởi động Spring Boot
│   └── resources/static/            # Giao diện HTML/CSS/JS
└── tcp_server/
    └── ServerApplication.java       # TCP server thủ công
```

`src/main` là source tree chuẩn của Maven. `src/tcp_server` được thêm vào quá trình
biên dịch bằng `build-helper-maven-plugin`; nhờ vậy mã giao thức không bị trộn vào cây nghiệp vụ.

- Spring web: `WEB_PORT` (mặc định `8080`); hiện mới có lớp khởi động, chưa có controller nghiệp vụ.
- TCP server: `SERVER_HOST` và `SERVER_PORT` (mặc định `0.0.0.0:5000`).
- TCP hiện hỗ trợ `PING` và `QUIT`; mỗi frame kết thúc bằng `CRLF`.

Chạy native từ thư mục `server`:

```bash
mvn spring-boot:run
```

Hoặc chạy toàn hệ thống từ thư mục gốc:

```bash
docker compose up --build
```

## MySQL

Mặc định ứng dụng kết nối schema `ltm` tại `localhost:3306` khi chạy native. Cấu hình
qua `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và `DB_DDL_AUTO`. Docker Compose ánh xạ
`DOCKER_DB_URL` thành `DB_URL`; host mặc định là `host.docker.internal` để kết nối MySQL trên máy host.

Sao chép `.env.example` thành `.env`, rồi sửa giá trị trong `.env`. Spring có thể đọc
`.env` khi chạy native; Docker Compose cũng tự đọc file này. `.env.example` chỉ là mẫu
được đưa lên Git và không tự đồng bộ với `.env`.

Không ghi mật khẩu thật vào `application.properties` hoặc `.env.example`. File `.env`
đã được Git bỏ qua và là nơi đặt `DB_PASSWORD`. `DB_DDL_AUTO=update` cho phép Hibernate
tạo hoặc cập nhật bảng mà không xóa dữ liệu hiện có; đổi thành `validate` khi chỉ muốn kiểm tra schema.
