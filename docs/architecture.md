# System Architecture

## 1. Concurrency Model

**Our model:** Virtual thread per connection trên Java 21. Một platform thread chạy `ConnectionAcceptor`; mỗi socket được giao cho một `ClientHandler` qua `Executors.newVirtualThreadPerTaskExecutor()`.

Cách này giữ luồng xử lý mỗi client đơn giản và giảm chi phí thread khi nhiều kết nối chờ dữ liệu. Virtual threads không tự bảo vệ dữ liệu dùng chung hoặc giới hạn số kết nối.

```mermaid
graph TD
    A[ConnectionAcceptor] -->|accept| B[ClientHandler A - virtual thread]
    A -->|accept| C[ClientHandler B - virtual thread]
    B --> D[CommandDispatcher]
    C --> D
    D --> E[AuctionService]
    E --> F[(MySQL)]
    E -->|Sau commit| G[AuctionEventListener]
    G --> H[AuctionBroadcaster]
    H -->|EVENT| I[Client trong room]
```

## 2. Components

| Component | Responsibility |
|-----------|----------------|
| `TcpAuctionServer` | Khởi động listener, executor và đóng các socket khi dừng server |
| `ConnectionAcceptor` | Nhận kết nối và tạo handler |
| `ClientHandler` | Đọc request, dispatch, gửi response và dọn kết nối |
| `MessageDecoder` / `MessageEncoder` | Đọc/ghi frame 4 byte độ dài + JSON UTF-8; giới hạn payload 65.536 byte |
| `CommandDispatcher` | Kiểm tra request, quyền truy cập và chuyển lệnh tới handler |
| `AuthCommandHandler` | Xác thực JWT cho session TCP |
| `AuctionCommandHandler` | Xử lý JOIN, LEAVE và PLACE_BID qua service |
| `ClientSessionManager` / `AuctionRoomManager` | Quản lý session và thành viên phòng |
| `AuctionService` / Repository | Xử lý nghiệp vụ và lưu dữ liệu |
| `AuctionEventListener` / `AuctionBroadcaster` | Nhận sự kiện sau commit và gửi tới đúng phòng |

## 3. Shared State & Thread Safety

| Shared state | Protection |
|--------------|------------|
| Tập socket đang kết nối | `ConcurrentHashMap.newKeySet()` |
| Registry session | `ConcurrentHashMap<UUID, ClientSession>` |
| Danh tính trong session | Record bất biến qua tham chiếu `volatile`, gồm userId, roles và hạn JWT |
| Thành viên các room | Các phương thức `synchronized`; trả snapshot trước khi broadcast |
| Output stream mỗi session | Khởi tạo bằng phương thức `synchronized`; encoder khóa cùng stream khi ghi cả frame |
| Giá, người dẫn đầu và trạng thái Auction | Transaction và `PESSIMISTIC_WRITE` trên hàng Auction |
| Mã yêu cầu đặt giá | Kiểm tra bid cũ và ràng buộc UNIQUE cho `request_id` |

Không giữ khóa room trong lúc truy vấn database hoặc ghi socket. Response và event dùng chung output stream của session để tránh trộn byte. Mỗi kết nối có stream riêng.

## 4. Connection Lifecycle

```mermaid
stateDiagram-v2
    [*] --> Connected : TCP accepted
    Connected --> Authenticated : AUTH thành công
    Connected --> Connected : PING hoặc AUTH thất bại
    Authenticated --> Authenticated : JOIN / LEAVE / PLACE_BID / PING
    Authenticated --> Connected : JWT hết hạn hoặc AUTH lại thất bại
    Connected --> Closed : EOF / lỗi socket / frame lỗi / server dừng
    Authenticated --> Closed : EOF / lỗi socket / frame lỗi / server dừng
    Closed --> [*]
```

- Handler tạo và đăng ký session trước khi đọc request đầu tiên.
- `PING` và `AUTH` không yêu cầu đăng nhập; JOIN/LEAVE/PLACE_BID yêu cầu session đã xác thực và còn hạn.
- AUTH lại xóa danh tính và room cũ trước khi kiểm tra token mới. JWT hết hạn làm các lệnh được bảo vệ bị từ chối, socket vẫn có thể AUTH lại.
- EOF, lỗi socket hoặc frame/JSON không hợp lệ kết thúc handler. Trong `finally`, handler đóng session/socket, gỡ toàn bộ room rồi xóa session và socket khỏi registry.
- Request đọc được nhưng sai schema hoặc lệnh không hỗ trợ nhận response lỗi và giữ kết nối.
- Khi server dừng: đóng listener, đóng các socket, dừng executor và chờ acceptor kết thúc tối đa 2 giây.

Hiện chưa có read timeout/heartbeat chủ động; mất mạng im lặng có thể chưa được phát hiện ngay. Broadcast đang gửi tuần tự, nên client chậm có thể trì hoãn các lượt gửi tiếp theo.

## 5. Deployment

| Thành phần | Runtime / nơi chạy | Configuration |
|------------|-------------------|---------------|
| TCP Auction Server | Java 21 trong container `server`, cổng mặc định 5000 | `SERVER_HOST`, `SERVER_PORT` |
| MySQL | Database bên ngoài container server | `DB_URL`, `DOCKER_DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_DDL_AUTO` |
| TCP Client | Client độc lập; `client/` hiện còn là khung mẫu | `CLIENT_TARGET_HOST`, `CLIENT_TARGET_PORT` |

Khởi động server bằng `docker compose up --build` sau khi cấu hình `.env`, MySQL và JWT secret. Trong Docker, server bind `0.0.0.0`; client container kết nối bằng hostname `server`, client native dùng `localhost`. Compose hiện chưa tạo database hoặc Gateway.

## 6. Authentication

Client lấy JWT từ luồng đăng nhập rồi gửi `AUTH` qua TCP. Server kiểm tra chữ ký HS256, issuer, thời hạn và các claim `userId`/`roles`, sau đó lưu danh tính vào session của socket. Các lệnh tiếp theo lấy userId từ session, không lấy từ payload client.

`JWT_SIGNER_KEY` lấy từ môi trường và cần ít nhất 32 byte UTF-8. AUTH chưa kiểm tra thu hồi token hoặc trạng thái tài khoản trong database; riêng đặt giá kiểm tra lại tài khoản đang active và có vai trò user.

## 7. Design Decisions

| Decision | Why |
|----------|-----|
| TCP và length-prefix + JSON UTF-8 | Truyền tin cậy, tách message khi TCP chia nhỏ hoặc gộp dữ liệu |
| Virtual thread per connection | Xử lý độc lập nhiều kết nối với luồng code tuần tự |
| JWT qua AUTH, danh tính theo socket | Dùng danh tính đã xác thực cho các lệnh TCP |
| Khóa hàng Auction trong transaction | Xét các lượt đặt giá cạnh tranh trên dữ liệu mới nhất |
| Broadcast sau commit | Chỉ phát thay đổi đã lưu thành công; rollback không phát event |

Chi tiết message và lệnh nằm trong [protocol-design.md](protocol-design.md). Client/Gateway phải giao tiếp qua protocol này và tự triển khai codec, không import code mạng nội bộ của server.
