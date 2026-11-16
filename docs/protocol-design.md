# TCP Auction Protocol

Giao thức tầng ứng dụng giữa TCP Client và Java TCP Auction Server. Hai bên giao tiếp bằng raw TCP socket và tự triển khai codec theo tài liệu này.

## 1. Transport and framing

| Property | Value | Rationale |
|---|---|---|
| Transport | TCP | Truyền dữ liệu tin cậy, đúng thứ tự |
| Default port | `5000`, cấu hình bằng `SERVER_PORT` | Không cố định địa chỉ triển khai |
| Encoding | JSON UTF-8 | Dễ kiểm tra và hỗ trợ tiếng Việt |
| Framing | 4-byte big-endian length + body | Xử lý dữ liệu TCP bị chia nhỏ hoặc gộp |
| Maximum body | 65.536 byte | Giới hạn bộ nhớ cấp phát |

```text
+------------------------+------------------------------+
| N: 4 bytes, big-endian  | N bytes JSON UTF-8           |
+------------------------+------------------------------+
```

Receiver đọc độ dài bằng `readInt()`, kiểm tra `1 <= N <= 65_536`, rồi `readFully()` đủ N byte trước khi parse. N là số byte, không phải số ký tự.

Độ dài sai, JSON lỗi, body không phải object hoặc EOF giữa frame làm đóng kết nối; không bảo đảm có response lỗi. Request là object nhưng sai schema được dispatcher trả `INVALID_MESSAGE` và giữ kết nối. Encoder kiểm tra kích thước trước khi ghi; lỗi I/O khi ghi khiến caller đóng kết nối.

## 2. Envelope

Các JSON bên dưới minh họa body; khi truyền phải có prefix độ dài.

Request:

```json
{"type":"REQUEST","requestId":"550e8400-e29b-41d4-a716-446655440000","command":"PLACE_BID","payload":{"auctionId":101,"amount":7000000}}
```

Response thành công:

```json
{"type":"RESPONSE","requestId":"550e8400-e29b-41d4-a716-446655440000","status":"OK","payload":{"auctionId":101,"message":"Đặt giá thành công"}}
```

Response lỗi:

```json
{"type":"RESPONSE","requestId":"r1","status":"ERROR","error":{"code":"UNAUTHORIZED","message":"Authentication required or token expired"}}
```

Event:

```json
{"type":"EVENT","eventType":"BID_ACCEPTED","auctionId":101,"occurredAt":"2026-11-16T09:00:00Z","payload":{"currentPrice":7000000,"status":"ACTIVE","winningUserId":25,"endTime":"2026-11-16T17:00:00","cancelReason":null}}
```

- Request bắt buộc có `type: "REQUEST"`, `requestId` là chuỗi không rỗng, `command` đúng tên và `payload` là object, kể cả `{}`.
- Response giữ nguyên `requestId`; thiếu/sai kiểu/rỗng thì trả `requestId: null`. Thành công dùng `payload`, lỗi dùng `error`.
- Riêng PLACE_BID yêu cầu `requestId` là UUID dạng đầy đủ; retry cùng yêu cầu phải giữ nguyên ID.
- Event không có requestId hoặc eventId. Tên trường là `eventType`, tên sự kiện giá hiện tại là `BID_ACCEPTED`.
- `occurredAt` và `expiresAt` là thời gian UTC ISO-8601; thời gian phiên là `LocalDateTime`, không có offset. Jackson mặc định của ứng dụng serialize dạng chuỗi; codec không tự áp đặt định dạng thời gian.

## 3. Connection state

```mermaid
stateDiagram-v2
    [*] --> CONNECTED
    CONNECTED --> AUTHENTICATED : AUTH thành công
    CONNECTED --> CONNECTED : PING / AUTH thất bại
    AUTHENTICATED --> AUTHENTICATED : JOIN / LEAVE / PLACE_BID / PING
    AUTHENTICATED --> CONNECTED : JWT hết hạn / AUTH lại thất bại
    CONNECTED --> CLOSED : EOF / lỗi socket / frame lỗi
    AUTHENTICATED --> CLOSED : EOF / lỗi socket / frame lỗi
    CLOSED --> [*]
```

Không có HELLO bắt buộc. PING dùng được trước AUTH. JOIN/LEAVE/PLACE_BID yêu cầu danh tính còn hạn và có `ROLE_USER` hoặc `ROLE_ADMIN`; service đặt giá chỉ chấp nhận tài khoản active có role user.

Mỗi socket có một session riêng; một tài khoản có thể có nhiều kết nối. AUTH lại xóa danh tính và room cũ trước khi kiểm tra token mới. AUTH thất bại hoặc JWT hết hạn không tự đóng socket; client có thể AUTH lại rồi JOIN lại.

Hiện chưa có QUIT/LOGOUT, read timeout hoặc heartbeat chủ động. Client đóng socket để kết thúc; handler dọn session và toàn bộ room khi phát hiện EOF/lỗi. Mất mạng im lặng có thể chưa được phát hiện ngay.

## 4. Commands

Tất cả lệnh đi từ Client → Server; kết quả trả bằng RESPONSE với cùng requestId.

| Command | State | Payload | Payload khi thành công | Purpose |
|---|---|---|---|---|
| `AUTH` | Kết nối còn mở | `token` | `userId`, `roles`, `expiresAt` | Xác thực JWT cho session |
| `PING` | Kết nối còn mở | `{}` | `message: "PONG"` | Kiểm tra kết nối |
| `JOIN_AUCTION` | AUTHENTICATED | `auctionId` | `auctionId`, `snapshot` | Theo dõi phòng và lấy dữ liệu hiện tại |
| `LEAVE_AUCTION` | AUTHENTICATED | `auctionId` | `auctionId` | Rời phòng |
| `PLACE_BID` | AUTHENTICATED | `auctionId`, `amount` | `auctionId`, `message` | Đặt giá |

Validation và hành vi:

- `auctionId`, `amount`: số nguyên dương trong phạm vi Java Long; không nhận chuỗi hoặc số thập phân. Tiền tính bằng VND.
- JOIN lặp lại không tạo thành viên trùng; thêm membership trước khi đọc snapshot. Nếu lỗi, chỉ gỡ membership vừa tạo. LEAVE lặp lại vẫn thành công và không truy vấn phiên trong database.
- Snapshot gồm `id`, `item`, `currentPrice`, `step`, `winningUserId`, `winningUsername`, `startTime`, `endTime`, `status`. Item gồm `id`, `name`, `quantity`, `description`, `images`.
- PLACE_BID lấy userId từ session; không yêu cầu JOIN trước khi đặt giá. Muốn nhận event của phòng, client phải JOIN.
- Bid mới chỉ được nhận khi phiên ACTIVE, trong khoảng `startTime <= now < endTime` và `amount >= currentPrice + step`. Kiểm tra trong transaction có khóa hàng Auction.
- Retry bid đã thành công với cùng requestId, user, phiên và số tiền trả lại thành công, không tạo bid/event mới. Dùng lại ID với nội dung khác trả CONFLICT.

`PONG` có trong enum nhưng chưa có handler nhận riêng; không phải lệnh heartbeat cần gửi. `GET_AUCTION_STATE` và các lệnh quản trị qua TCP chưa được triển khai.

## 5. Events

| Event | Purpose |
|---|---|
| `BID_ACCEPTED` | Có lượt đặt giá mới thành công |
| `AUCTION_STARTED` | Phiên bắt đầu |
| `AUCTION_PAUSED` | Phiên tạm dừng |
| `AUCTION_RESUMED` | Phiên tiếp tục, cập nhật hạn kết thúc |
| `AUCTION_CANCELLED` | Phiên bị hủy |
| `AUCTION_ENDED` | Phiên kết thúc |

Mọi event gửi tới session còn xác thực, có role phù hợp và thuộc room của `auctionId`, gồm cả người đặt giá nếu đã JOIN. Payload chung gồm `currentPrice`, `status`, `winningUserId` (có thể null), `endTime`, `cancelReason` (có thể null).

Chỉ broadcast sau commit; rollback không phát event. Response và event dùng chung output stream được khóa trong lúc ghi cả frame để tránh trộn byte. Client phải phân biệt theo `type`: event có thể tới trước response, kể cả trong lúc chờ JOIN snapshot. Chưa có sequence/version hoặc replay để bảo đảm đồng bộ thứ tự giữa snapshot và các event đồng thời.

## 6. Status codes

`status` trong RESPONSE là chuỗi `OK` hoặc `ERROR`, không phải HTTP status. Khi ERROR, đọc `error.code`:

| Code | Meaning |
|---|---|
| `INVALID_MESSAGE` | Sai schema, thiếu field hoặc tham số không hợp lệ |
| `UNKNOWN_COMMAND` | Lệnh không hỗ trợ hoặc chưa có handler |
| `UNAUTHORIZED` | Chưa AUTH, token sai/hết hạn hoặc claim không hợp lệ |
| `FORBIDDEN` | Không có quyền hoặc tài khoản không được đặt giá |
| `AUCTION_NOT_FOUND` | Không tìm thấy phiên đấu giá |
| `CONFLICT` | Giá không đủ, phiên không cho đặt giá, requestId bị dùng khác nội dung hoặc xung đột lưu bid |
| `SERVER_ERROR` | Lỗi xử lý nghiệp vụ ngoài dự kiến |

Các lỗi trên do dispatcher trả và giữ kết nối. Lỗi framing/parse tại codec đóng kết nối, không gửi mã HTTP 400/413 hay đếm ba lần sai. Chưa có các mã riêng như BID_TOO_LOW hoặc AUCTION_PAUSED.

## 7. Main flow

```mermaid
sequenceDiagram
    participant C as TCP Client
    participant S as TCP Server
    participant D as Service / MySQL
    C->>S: TCP connect
    C->>S: AUTH {token}
    alt Token hợp lệ
        S-->>C: RESPONSE OK {userId, roles, expiresAt}
        C->>S: JOIN_AUCTION {auctionId}
        S->>D: Đọc snapshot
        S-->>C: RESPONSE OK {auctionId, snapshot}
        C->>S: PLACE_BID {auctionId, amount}, requestId UUID
        S->>D: Khóa Auction, kiểm tra và lưu bid
        D-->>S: Commit
        S-->>C: EVENT BID_ACCEPTED (nếu còn trong room)
        S-->>C: RESPONSE OK, cùng requestId
    else Token sai hoặc hết hạn
        S-->>C: RESPONSE ERROR UNAUTHORIZED
        Note over C,S: Giữ kết nối để có thể AUTH lại
    end
```

Sơ đồ thể hiện event của bid có thể tới trước response. Nếu bid bị từ chối, server trả response lỗi và không phát BID_ACCEPTED cho yêu cầu đó. Sau reconnect, client AUTH và JOIN lại để nhận snapshot; chưa có cơ chế phục hồi subscription tự động trong server.

## 8. Authentication decision

TCP dùng JWT qua AUTH để dùng lại danh tính từ luồng đăng nhập. Server xác minh chữ ký HS256, issuer và thời gian token; `userId` phải là số nguyên dương, `roles` là danh sách không rỗng chỉ gồm `ROLE_USER`/`ROLE_ADMIN`, `exp` bắt buộc và còn hạn.

Danh tính lưu theo socket; không tin userId/role tự khai trong payload. Secret lấy từ `JWT_SIGNER_KEY`, tối thiểu 32 byte UTF-8. AUTH chưa tra trạng thái tài khoản/thu hồi token trong database; service đặt giá kiểm tra lại quyền và trạng thái user. Token không xuất hiện trong response/event. Mật khẩu do luồng tài khoản băm bằng BCrypt, không dùng SHA-256 như tài liệu chat tham khảo.

### HTTP API upload ảnh vật phẩm

`POST /admin/uploads/images` yêu cầu Bearer JWT có `ROLE_ADMIN`.
Request là `multipart/form-data`, một file trong part tên `file` (không phải JSON).
Giới hạn mỗi ảnh 5 MiB, toàn request 6 MiB. Nhận JPG/PNG/WebP; kiểm tra header
file trước khi gửi, Cloudinary giải mã và giới hạn định dạng ảnh khi upload.
Backend dùng signed upload với thông tin Cloudinary trong biến môi trường.

Thành công: `201 Created`, JSON `{ "url": "https://res.cloudinary.com/...", "publicId": "auction-items/..." }`.
`400`: thiếu/rỗng file, header không hợp lệ hoặc không đọc được file; `401`: chưa xác thực;
`403`: không phải admin; `413`: quá giới hạn; `503`: thiếu cấu hình Cloudinary;
`502`: Cloudinary từ chối/lỗi kết nối hoặc response không hợp lệ. Không trả lỗi gốc của provider.

Upload chỉ tạo asset trên Cloudinary, chưa ghi database. Client đưa `url` vào mảng `images`
của `POST /admin/items`. `publicId` được trả về nhưng chưa được lưu trong schema hiện tại.
Không tự xóa asset: upload rồi bỏ form sẽ để lại ảnh cần dọn thủ công trên Cloudinary.
Đây là API REST độc lập với Gateway/TCP đặt giá.


## 9. WebSocket Gateway

React kết nối WebSocket text tại `/ws/auction` và gửi JSON object theo envelope request TCP ở mục 2, không thêm prefix độ dài. Gateway đóng gói/giải mã frame TCP và chuyển `RESPONSE` hoặc `EVENT` nguyên dạng về đúng WebSocket tương ứng. Một WebSocket dùng một TCP session. Client gửi `AUTH` với `payload.token`, sau đó `JOIN_AUCTION` với `payload.auctionId` và `PLACE_BID` với `payload.auctionId`, `payload.amount` và UUID `requestId`.

Gateway có thể trả lỗi `SERVER_UNAVAILABLE`, `CONNECTION_LOST`, `REQUEST_TIMEOUT`; mất kết nối hoặc timeout khi gửi bid có thể để kết quả chưa xác định. Client cần kiểm tra lịch sử trước khi quyết định gửi lại. Gateway/React chưa tự kết nối lại; tải lại trang để xác thực và tham gia phòng lại. Snapshot và event chưa có sequence/version để xác định thứ tự khi xảy ra đồng thời.
