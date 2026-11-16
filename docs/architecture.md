# System Architecture

## 1. Concurrency Model

**Our model:** Virtual thread per connection trên Java 21. Một platform thread chạy `ConnectionAcceptor`; mỗi socket được giao cho một `ClientHandler` qua `Executors.newVirtualThreadPerTaskExecutor()`.

Cách này giữ luồng xử lý mỗi client đơn giản và giảm chi phí thread khi nhiều kết nối chờ dữ liệu. Virtual threads không tự bảo vệ dữ liệu dùng chung hoặc giới hạn số kết nối.

```mermaid
graph LR
    UI["React trong trình duyệt"]
    subgraph App["Ứng dụng Java — DemoApplication"]
        REST["REST API"]
        GW["WebSocket Gateway"]
        TCP["TCP Auction Server"]
        ROOMS[("Sessions / Auction rooms")]
        SERVICE["Service"]
        BROADCAST["AuctionBroadcaster"]
    end
    DB[("MySQL")]
    UI -->|HTTP| REST
    REST --> SERVICE
    UI <-->|WebSocket: JSON| GW
    GW <-->|TCP: 4-byte length + JSON UTF-8| TCP
    TCP --- ROOMS
    TCP --> SERVICE
    SERVICE --> DB
    SERVICE -->|Sau commit| BROADCAST
    ROOMS -->|Thành viên phòng| BROADCAST
    BROADCAST -->|Event qua TCP| GW
```

React chạy trong trình duyệt. `DemoApplication` khởi động ứng dụng Spring chứa REST API, gateway và TCP server; gateway kết nối tới TCP server qua socket. Mỗi kết nối WebSocket được gateway gắn với một kết nối TCP riêng. Vite là công cụ phục vụ frontend khi phát triển, không chạy bên trong trình duyệt.

## 2. Components

| Component | Responsibility |
|-----------|----------------|
| React (`client/`) | Hiển thị giao diện, gọi REST API và gửi/nhận message WebSocket |
| `GatewayWebSocketHandler` | Nhận sự kiện WebSocket và chuyển cho bộ quản lý kết nối |
| `GatewayConnectionManager` | Tạo và dọn kết nối TCP tương ứng với mỗi WebSocket; đọc response/event và chuyển về trình duyệt |
| `GatewayRequestHandler` / `PendingRequestManager` | Kiểm tra request, theo dõi `requestId` đang chờ và timeout |
| `MessageRouter` | Phân biệt `RESPONSE` với `EVENT` để định tuyến message |
| `TcpMessageEncoder` / `TcpMessageDecoder` | Mã hóa và giải mã frame TCP độc lập theo protocol |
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
| Kết nối gateway | `ConcurrentHashMap` lưu kết nối theo ID WebSocket; các thao tác dọn kết nối phối hợp theo session |
| Request gateway đang chờ | `PendingRequestManager` đồng bộ việc đăng ký, hoàn tất và kiểm tra timeout |
| Ghi WebSocket / TCP tại gateway | Đồng bộ trên WebSocket khi gửi; encoder đồng bộ trên output stream khi ghi frame |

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

Ở phía trình duyệt, trang chi tiết mở WebSocket và gửi `AUTH` với JWT, sau đó gửi `JOIN_AUCTION` để nhận snapshot. Gateway chuyển request qua TCP; response được ghép theo `requestId`, còn event được chuyển tới WebSocket tương ứng. Khi đóng WebSocket, gateway đóng TCP socket; khi TCP lỗi hoặc request quá hạn, gateway dọn kết nối và đóng WebSocket. React không tự kết nối lại: người dùng tải lại trang để tham gia lại. Nếu mất kết nối hoặc timeout khi đang gửi giá, kết quả có thể chưa xác định; cần kiểm tra lịch sử trước khi gửi lại.

Protocol hiện chưa có sequence/version hoặc replay để đảm bảo thứ tự giữa snapshot và event xảy ra đồng thời.

Hiện chưa có read timeout/heartbeat chủ động; mất mạng im lặng có thể chưa được phát hiện ngay. Broadcast đang gửi tuần tự, nên client chậm có thể trì hoãn các lượt gửi tiếp theo.

## 5. Deployment

| Thành phần | Runtime / nơi chạy | Configuration |
|------------|-------------------|---------------|
| React | Trình duyệt; Vite phục vụ frontend khi phát triển | `BACKEND_URL` cho proxy `/api` và `/ws` |
| REST API, WebSocket Gateway và TCP server | Ứng dụng Spring chạy bằng `DemoApplication`; HTTP mặc định 8080, TCP mặc định 5000 | `WEB_HOST`, `WEB_PORT`, `SERVER_HOST`, `SERVER_PORT`, `GATEWAY_TCP_HOST`, `GATEWAY_TCP_PORT`, `GATEWAY_ALLOWED_ORIGINS` |
| MySQL | Database được cấu hình cho server | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_DDL_AUTO` |

Trong cấu hình hiện tại, `server` khai báo dependency tới module `gateway`. Khi chạy trong IntelliJ cần nhận cả hai Maven module. Gateway mặc định kết nối tới `127.0.0.1` và cổng TCP server; các giá trị có thể thay bằng biến môi trường. Các lệnh chạy frontend nằm trong [`client/README.md`](../client/README.md).

Cấu hình Docker Compose và cách chạy từ bản clone sạch chưa được xác nhận hoàn chỉnh.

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
