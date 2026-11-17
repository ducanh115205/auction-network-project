# Server Module

Java 21, Spring Boot và MySQL. Điểm khởi động: `com.javaweb.DemoApplication`.

| Package | Nội dung |
|---------|----------|
| `controller`, `service`, `repository`, `entity` | REST, nghiệp vụ và database |
| `config`, `security` | Cấu hình và xác thực |
| `tcpserver` | TCP server, protocol, session, room và broadcast |

## Chạy

Từ repo root, cấu hình MySQL và JWT trong `.env`, sau đó:

```bash
docker compose up --build -d --wait
```

Hoặc build native từ repo root:

```bash
mvn -pl server -am -DskipTests install
```

Sau đó chạy `DemoApplication` trong IDE đã import POM gốc. HTTP mặc định 8080, TCP 5000.

Dockerfile cần context ở repo root để build cả dependency `gateway`. Compose mặc định dùng MySQL trên máy qua `DOCKER_DB_URL`; biến `DB_URL` dành cho chạy native. Mật khẩu và khóa JWT chỉ lưu trong `.env`.

## Chức năng chính

- Đăng ký/đăng nhập, quản lý vật phẩm và phiên đấu giá.
- TCP AUTH, JOIN/LEAVE, PLACE_BID, PING/PONG; gửi event tới room.
- Tự đóng phiên ACTIVE hết hạn; bỏ qua PAUSED/CANCELLED/SCHEDULED.
- Upload ảnh qua Cloudinary là tùy chọn. Cấu hình ba biến `CLOUDINARY_*`; API `POST /admin/uploads/images` yêu cầu quyền Admin, part `file`, nhận JPG/PNG/WebP tối đa 5 MiB.

Giao thức: [docs/protocol-design.md](../docs/protocol-design.md). Kiểm thử: [docs/testing-guide.md](../docs/testing-guide.md).
