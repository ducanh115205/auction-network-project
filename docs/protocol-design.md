# TCP Auction Protocol

Giao thức giữa Gateway/TCP Client và TCP Auction Server. Gateway nhận JSON qua WebSocket `/ws/auction`, đóng frame để gửi TCP và chuyển RESPONSE/EVENT về trình duyệt.

## 1. Transport and framing

| Property | Value | Rationale |
|----------|-------|-----------|
| Transport | TCP | Tin cậy, đúng thứ tự |
| Default port | `SERVER_PORT`, mặc định 5000 | Cấu hình qua môi trường |
| Encoding | JSON UTF-8 | Dễ kiểm tra, hỗ trợ tiếng Việt |
| Framing | 4 byte độ dài big-endian + N byte JSON | Tách message trên luồng TCP |
| Maximum body | 65.536 byte | Giới hạn cấp phát bộ nhớ |

```text
[ N: 4 byte big-endian ][ N byte JSON UTF-8 ]
```

Bên nhận đọc đủ prefix, kiểm tra `1 <= N <= 65_536`, đọc đủ N byte rồi parse. Frame sai độ dài, JSON lỗi hoặc không phải object làm đóng kết nối. Request là object nhưng sai schema được trả lỗi và giữ kết nối.

## 2. Envelope

Các ví dụ là JSON body; TCP cần thêm prefix độ dài, WebSocket không cần prefix.

Request:

```json
{"type":"REQUEST","requestId":"550e8400-e29b-41d4-a716-446655440000","command":"PLACE_BID","payload":{"auctionId":101,"amount":7000000}}
```

Response:

```json
{"type":"RESPONSE","requestId":"550e8400-e29b-41d4-a716-446655440000","status":"OK","payload":{"auctionId":101,"message":"Đặt giá thành công"}}
```

Lỗi:

```json
{"type":"RESPONSE","requestId":"r1","status":"ERROR","error":{"code":"UNAUTHORIZED","message":"Authentication required or token expired"}}
```

Event:

```json
{"type":"EVENT","eventType":"BID_ACCEPTED","auctionId":101,"occurredAt":"2026-11-17T02:00:00Z","payload":{"currentPrice":7000000,"status":"ACTIVE","winningUserId":25,"endTime":"2026-11-17T17:00:00","cancelReason":null}}
```

- Request có `type`, `requestId`, `command`, `payload`; payload luôn là object.
- `requestId` là chuỗi không rỗng; riêng PLACE_BID dùng UUID đầy đủ. Response giữ nguyên ID; ID thiếu/sai thì trả null.
- `status` là `OK` hoặc `ERROR`. Thành công dùng `payload`, lỗi dùng `error`.
- Event không có requestId. `occurredAt`/`expiresAt` dùng UTC; thời gian phiên là chuỗi LocalDateTime không có offset, giao diện hiện hiểu theo UTC+7.

## 3. Connection state

```mermaid
stateDiagram-v2
    [*] --> CONNECTED
    CONNECTED --> AUTHENTICATED : AUTH OK
    CONNECTED --> CONNECTED : PING / AUTH thất bại
    AUTHENTICATED --> AUTHENTICATED : JOIN / LEAVE / PLACE_BID / PING
    AUTHENTICATED --> CONNECTED : AUTH thất bại / JWT hết hạn
    CONNECTED --> CLOSED : EOF / lỗi / timeout
    AUTHENTICATED --> CLOSED : EOF / lỗi / timeout
    CLOSED --> [*]
```

Mỗi socket có session riêng. AUTH lại xóa danh tính và room cũ. JWT hết hạn làm các lệnh bảo vệ bị từ chối nhưng không tự đóng socket. Kết nối lại cần AUTH và JOIN lại. Chưa có HELLO, QUIT hoặc tự reconnect.

## 4. Commands

| Command | Direction | Payload | Kết quả / mục đích |
|---------|-----------|---------|-------------------|
| `AUTH` | Client → Server | `token` | RESPONSE gồm userId, roles, expiresAt |
| `JOIN_AUCTION` | Client → Server | `auctionId` | RESPONSE gồm auctionId và snapshot |
| `LEAVE_AUCTION` | Client → Server | `auctionId` | Gỡ membership; RESPONSE gồm auctionId |
| `PLACE_BID` | Client → Server | `auctionId`, `amount` | RESPONSE gồm auctionId và message |
| `PING` | Client → Server | `{}` | RESPONSE có `payload.message: "PONG"` |

- AUTH và PING dùng được trước đăng nhập; JOIN/LEAVE/PLACE_BID yêu cầu JWT còn hạn và role USER/ADMIN. Service đặt giá chỉ nhận tài khoản user đang active.
- `auctionId`/`amount` là số nguyên dương trong phạm vi Long, tiền tính bằng VND. Bid mới cần phiên ACTIVE, trong giờ đặt giá và `amount >= currentPrice + step`.
- UserId lấy từ session. JOIN để nhận event; không bắt buộc JOIN trước khi đặt giá. JOIN/LEAVE lặp không tạo membership trùng.
- Snapshot gồm id, item, currentPrice, step, winningUserId, winningUsername, startTime, endTime, status. Item gồm id, name, quantity, description, images.
- Retry cùng UUID, user, phiên và số tiền trả lại thành công cũ, không tạo bid/event mới. Dùng lại ID với nội dung khác trả CONFLICT.

**Heartbeat nội bộ:** Server gửi `REQUEST/PING`; Gateway trả `REQUEST/PONG` cùng ID, payload `{}`. Không chuyển lên React, không đăng ký pending request và không có RESPONSE xác nhận PONG.

```json
{"type":"REQUEST","requestId":"hb-1","command":"PING","payload":{}}
```

```json
{"type":"REQUEST","requestId":"hb-1","command":"PONG","payload":{}}
```

Server dùng read timeout `TCP_IDLE_TIMEOUT_MS=600000`. Timeout trước frame mới thì gửi PING, đổi read timeout sang `TCP_PONG_TIMEOUT_MS=10000`. PONG đúng ID/type/payload object khôi phục timeout; sai PONG hoặc hết hạn đọc làm đóng kết nối. Timeout giữa frame luôn đóng kết nối. Đây là timeout từng lần đọc: dữ liệu tiếp tục đến có thể kéo dài tổng thời gian chờ PONG.

## 5. Events

| Event | Ý nghĩa |
|-------|---------|
| `BID_ACCEPTED` | Bid mới được chấp nhận |
| `AUCTION_STARTED` | Bắt đầu phiên |
| `AUCTION_PAUSED` | Tạm dừng |
| `AUCTION_RESUMED` | Tiếp tục và cập nhật giờ kết thúc |
| `AUCTION_CANCELLED` | Hủy phiên |
| `AUCTION_ENDED` | Kết thúc phiên |

Event gửi sau commit tới các session còn xác thực và thuộc đúng room, gồm người đặt giá nếu đã JOIN. Payload chung: currentPrice, status, winningUserId, endTime, cancelReason; hai trường winningUserId/cancelReason có thể null.

Event có thể đến trước response hoặc JOIN snapshot. Chưa có sequence/replay để xác định thứ tự tuyệt đối; response và event dùng chung khóa ghi frame.

## 6. Status codes

| error.code | Ý nghĩa |
|------------|---------|
| `INVALID_MESSAGE` | Sai schema hoặc tham số |
| `UNKNOWN_COMMAND` | Lệnh chưa hỗ trợ |
| `UNAUTHORIZED` | Chưa xác thực, token sai hoặc hết hạn |
| `FORBIDDEN` | Không có quyền |
| `AUCTION_NOT_FOUND` | Không có phiên |
| `CONFLICT` | Giá/trạng thái không hợp lệ hoặc requestId xung đột |
| `SERVER_ERROR` | Lỗi xử lý nội bộ |

Lỗi dispatcher trả RESPONSE và giữ kết nối. Lỗi framing/JSON hoặc timeout giữa frame đóng socket, không bảo đảm có response. Gateway có thêm SERVER_UNAVAILABLE, CONNECTION_LOST, REQUEST_TIMEOUT; nếu mất kết nối khi đặt giá, kiểm tra lịch sử trước khi gửi lại.

## 7. Main flow

```mermaid
sequenceDiagram
    participant C as Gateway / TCP Client
    participant S as TCP Server
    C->>S: AUTH {token}
    alt Token hợp lệ
        S-->>C: RESPONSE OK
        C->>S: JOIN_AUCTION {auctionId}
        S-->>C: RESPONSE OK {snapshot}
        C->>S: PLACE_BID {auctionId, amount}
        S->>S: Kiểm tra, lưu và commit
        S-->>C: EVENT BID_ACCEPTED tới room
        S-->>C: RESPONSE OK, cùng requestId
    else Token không hợp lệ
        S-->>C: RESPONSE ERROR UNAUTHORIZED
    end
```

## 8. Authentication decision

Client lấy JWT từ REST login rồi gửi AUTH. Server xác minh chữ ký HS256, issuer, thời hạn, userId nguyên dương và roles chỉ gồm ROLE_USER/ROLE_ADMIN. Danh tính lưu theo socket; không tin userId/role tự khai trong payload.

Khóa JWT lấy từ môi trường; mật khẩu dùng BCrypt. AUTH chưa kiểm tra thu hồi token trong database; service đặt giá kiểm tra lại tài khoản. API upload ảnh là REST riêng, xem [server/README.md](../server/README.md).

## 9. WebSocket Gateway

Gateway kết nối giao diện web với TCP Auction Server. Trình duyệt gửi và nhận message text chứa JSON qua WebSocket tại `/ws/auction`; gateway tự đóng và đọc frame length-prefix khi trao đổi với TCP server. Mỗi WebSocket được gắn với một TCP connection và session gateway riêng. Host, port và thời gian chờ TCP được cấu hình qua môi trường.

### Luồng gửi request

1. Trình duyệt mở WebSocket, gửi `AUTH` với JWT và chờ response thành công.
2. Client gửi `JOIN_AUCTION` để tham gia phòng và nhận snapshot. Sau đó có thể gửi `PLACE_BID` theo quy tắc tại mục 4.
3. Gateway parse JSON, kiểm tra kích thước và các trường cơ bản; với các lệnh được bảo vệ, gateway kiểm tra trạng thái xác thực của session. Server tiếp tục kiểm tra schema, JWT, quyền và nghiệp vụ.
4. Với request hợp lệ, gateway đăng ký `requestId` và thời điểm bắt đầu chờ trong `PendingRequestManager`, rồi `TcpAuctionClient` dùng encoder ghi frame TCP. ID đang được sử dụng trong cùng connection bị từ chối với `CONFLICT`.

### Response, event và đóng kết nối

Gateway đọc frame từ TCP server và phân biệt theo `type`: `RESPONSE` được ghép với request đang chờ theo `requestId`; `EVENT` được chuyển về WebSocket tương ứng. Khi `AUTH` trả thành công, gateway cập nhật trạng thái xác thực của session. Trước một `AUTH` mới hợp lệ, gateway xóa trạng thái xác thực cũ và chờ kết quả mới.

Khi WebSocket đóng, gateway dọn trạng thái và đóng TCP connection tương ứng. Nếu TCP lỗi hoặc request quá hạn, gateway dọn các request đang chờ và đóng kết nối; gateway có thể gửi lỗi `CONNECTION_LOST` hoặc `REQUEST_TIMEOUT` nếu WebSocket còn gửi được. `SERVER_UNAVAILABLE` được dùng khi không kết nối được TCP server. Timeout khi gửi đặt giá không chứng minh server chưa xử lý; cần kiểm tra lịch sử trước khi gửi lại. Client hiện không tự kết nối lại.

Khi server gửi heartbeat `REQUEST/PING`, gateway xử lý nội bộ và trả `REQUEST/PONG` theo mục 4, không đưa message heartbeat lên trình duyệt hoặc vào danh sách request chờ. Event có thể tới trong lúc chờ snapshot; protocol hiện chưa có sequence/version hoặc replay để đảm bảo thứ tự tuyệt đối.
