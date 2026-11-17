# System Architecture

## 1. Concurrency Model

Server dùng **virtual thread per connection** trên Java 21: một thread nhận kết nối, mỗi kết nối được giao cho một handler riêng. Mô hình này giữ cách xử lý socket đơn giản khi phục vụ nhiều client; dữ liệu dùng chung vẫn cần khóa.

```mermaid
graph LR
    UI[React] -->|HTTP| REST[REST API]
    UI <-->|WebSocket| GW[Gateway / TCP Client]
    GW <-->|TCP| S[TCP Auction Server]
    REST --> SERVICE[Service]
    S --> SERVICE
    SERVICE --> DB[(MySQL)]
    SERVICE -->|Sau commit| B[Broadcast]
    B -->|Event TCP| GW
```

## 2. Components

| Thành phần | Trách nhiệm |
|------------|-------------|
| `client/` | Giao diện React, gọi REST và gửi/nhận WebSocket |
| `gateway/` | TCP client, chuyển request/response/event, theo dõi timeout request |
| `tcpserver/core` | Khởi động, nhận kết nối và chạy handler |
| `tcpserver/protocol` | Đọc/ghi frame TCP |
| `tcpserver/command` | Xác thực và xử lý lệnh |
| `tcpserver/session`, `room` | Quản lý kết nối và thành viên phòng |
| `tcpserver/event`, `broadcast` | Gửi cập nhật tới đúng phòng sau commit |
| Service / Repository | Quy tắc đấu giá và lưu dữ liệu |

REST, Gateway và TCP Server hiện chạy chung `DemoApplication`. Mỗi WebSocket tương ứng một kết nối TCP; hai phía có codec riêng và giao tiếp bằng protocol.

## 3. Shared State & Thread Safety

| Dữ liệu dùng chung | Cách bảo vệ |
|-------------------|-------------|
| Socket và registry session | Concurrent collections |
| Danh tính session | Record bất biến qua tham chiếu `volatile` |
| Thành viên room | `synchronized`, lấy snapshot trước khi gửi |
| Output stream mỗi kết nối | Khởi tạo và ghi toàn bộ frame dưới khóa |
| Giá và trạng thái Auction | Transaction và khóa hàng database |
| Request ID của bid | Kiểm tra yêu cầu cũ và UNIQUE trong database |
| Kết nối Gateway | Concurrent map, đồng bộ cleanup theo session |
| Request Gateway đang chờ | Các thao tác quản lý được đồng bộ |
| Ghi WebSocket | Khóa trên từng WebSocket khi gửi |

Không giữ khóa room khi ghi socket. Response và event dùng chung stream để không trộn frame.

## 4. Connection Lifecycle

1. Nhận TCP socket, tạo và đăng ký session chưa xác thực.
2. Client gửi AUTH; thành công mới được JOIN/LEAVE/PLACE_BID.
3. Handler đọc request, xử lý lệnh và gửi response; event được gửi tới room liên quan.
4. EOF/lỗi frame/lỗi socket hoặc heartbeat quá hạn: đóng socket, gỡ room, xóa session.

AUTH lại xóa danh tính và room cũ. JWT hết hạn làm các lệnh bảo vệ bị từ chối. Kết nối lại cần AUTH và JOIN lại; Gateway/React chưa tự reconnect.

Server đặt read timeout 600 giây; khi chưa nhận byte của frame mới mà timeout thì gửi PING và đổi read timeout sang 10 giây. Nhận đúng PONG thì khôi phục 600 giây; hết hạn đọc thì cleanup. Timeout giữa frame luôn đóng kết nối. Đây là timeout từng lần đọc, không phải deadline tổng.

## 5. Deployment

| Thành phần | Nơi chạy / cổng mặc định |
|------------|--------------------------|
| React/Nginx | Container `client`, cổng 5173 |
| REST + Gateway + TCP Server | Container `server`, HTTP 8080 và TCP 5000 |
| MySQL | Máy host, kết nối qua `DOCKER_DB_URL` |

Cấu hình trong `.env`; server container bind `0.0.0.0`. Khởi động bằng `docker compose up --build` hoặc `start-auction.cmd`.

## 6. Authentication

Client lấy JWT từ đăng nhập rồi gửi AUTH qua TCP. Server kiểm tra token và gắn userId/quyền/thời hạn vào session. Lệnh đặt giá lấy danh tính từ session; service kiểm tra lại tài khoản. Không lấy quyền từ dữ liệu client tự khai.

## 7. Design Decisions

- TCP và length-prefix: truyền tin cậy và đọc đúng ranh giới message.
- Virtual threads: phục vụ nhiều kết nối với luồng xử lý tuần tự cho từng client.
- Khóa hàng Auction: kiểm tra và cập nhật giá trên dữ liệu mới nhất.
- Event sau commit: chỉ thông báo thay đổi đã lưu thành công.

Giới hạn hiện tại: broadcast gửi tuần tự nên client chậm có thể trì hoãn các lượt gửi; chưa có sequence/replay cho event. Chi tiết message: [protocol-design.md](protocol-design.md).
