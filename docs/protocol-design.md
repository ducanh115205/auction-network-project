# Application Protocol Specification

## TCP codec hiện tại

`MessageDecoder` và `MessageEncoder` triển khai framing JSON theo thiết kế đấu giá.
`MessageDecoder` được Spring inject vào `TcpAuctionServer`, truyền qua `ConnectionAcceptor`
đến từng `ClientHandler`. Handler dùng `DataInputStream` và gọi `decode()` mỗi lượt lặp
để nhận một JSON object hoàn chỉnh. EOF, JSON lỗi hoặc frame lỗi kết thúc handler và dọn socket.
Mỗi handler tạo một `ClientSession` trước khi đọc request, rồi chạy luồng
decode → `dispatch(session, request)` → encode response trên chính socket đó.
Handler dùng một `DataOutputStream` xuyên suốt kết nối và đóng session trong `finally`.
`ClientSessionManager` giữ registry dùng chung: handler đăng ký session trước frame đầu tiên
và xóa entry trong `finally`, kể cả khi EOF, frame lỗi hay lỗi đọc/ghi.
Registry dùng sessionId làm khóa để không gộp các kết nối của cùng user;
entry tồn tại trong registry không thay thế kiểm tra AUTH/quyền.
Các phần mẫu phía dưới chưa phải contract đấu giá hoàn chỉnh.

### CommandDispatcher hiện tại

`command/CommandDispatcher.dispatch(ClientSession, JsonNode)` nhận session gắn với socket,
JSON đã decode và trả JSON response.
Request phải có `type: "REQUEST"`, `requestId` và `command` là chuỗi không rỗng,
`payload` là JSON object. Tên command phân biệt hoa/thường.
Hiện dispatcher hỗ trợ `PING` và `AUTH`. `PING` được phép trước AUTH và trả `PONG`.
`AUTH` chuyển tới `AuthCommandHandler` để kiểm tra JWT bằng `JwtProvider.getJwtDecoder()`.
Các command khác trong enum yêu cầu session đã xác thực, JWT chưa hết hạn và có `ROLE_USER` hoặc `ROLE_ADMIN`.
Chưa có room/bid handler: khi qua bước xác thực, các command này vẫn trả `UNKNOWN_COMMAND`
với message `Command is not implemented yet`; không giả lập kết quả nghiệp vụ thành công.

Tên lệnh TCP được định nghĩa tại `tcpserver/command/TcpCommand.java`:
`AUTH`, `JOIN_AUCTION`, `LEAVE_AUCTION`, `PLACE_BID`, `GET_AUCTION_STATE`, `PING`, `PONG`.
Quyết định ngày 2026-11-10: giữ `PAUSE`/`RESUME`/`CANCEL` qua REST endpoint hiện có
`PATCH /admin/auctions/{id}/command`, thay cho phương án command TCP Admin bổ sung trong PDF.
Vì vậy enum TCP bỏ `PAUSE_AUCTION`, `RESUME_AUCTION`, `CANCEL_AUCTION` để tránh thêm một đường điều khiển trùng REST.
Sau khi transaction nghiệp vụ commit, cần tích hợp phát `AUCTION_PAUSED`, `AUCTION_RESUMED`,
`AUCTION_CANCELLED` tới đúng room TCP; phần broadcast này chưa triển khai.
Dispatcher chuyển tên command thành `TcpCommand` bằng `valueOf()`; tên ngoài enum trả `UNKNOWN_COMMAND`.
Enum liệt kê tên lệnh dự kiến, không đồng nghĩa các handler đã được triển khai.
`PONG` dành cho phản hồi heartbeat; hướng gửi và cách ghép heartbeat sẽ được chốt khi triển khai heartbeat.

```json
{"type":"REQUEST","requestId":"r1","command":"PING","payload":{}}
```

Response tương ứng:

```json
{"type":"RESPONSE","requestId":"r1","status":"OK","payload":{"message":"PONG"}}
```

Request sai schema trả `status: "ERROR"`, `error.code: "INVALID_MESSAGE"`.
Command chưa hỗ trợ trả `error.code: "UNKNOWN_COMMAND"`.
Response giữ nguyên `requestId` dạng chuỗi của request; nếu thiếu/sai kiểu/rỗng thì trả `requestId: null`.
Lỗi dùng trường `error: {"code": "...", "message": "..."}` thay cho `payload`.
Dispatcher không tự ghi socket; caller sẽ dùng `MessageEncoder` để gửi response.

### AUTH và session TCP (tích hợp ngày 2026-11-11)

AUTH request:

```json
{"type":"REQUEST","requestId":"auth-1","command":"AUTH","payload":{"token":"<JWT từ REST login>"}}
```

Server kiểm tra chữ ký HS256, issuer và thời gian JWT bằng decoder hiện có.
Claim `userId` phải là số nguyên dương trong phạm vi Long, `roles` là danh sách không rỗng
chỉ gồm `ROLE_USER`/`ROLE_ADMIN`, `exp` bắt buộc và phải nằm trong tương lai.
Không lấy userId/roles từ các field tự khai trong request.
Response thành công có dạng (giá trị minh họa):

```json
{"type":"RESPONSE","requestId":"auth-1","status":"OK","payload":{"userId":25,"roles":["ROLE_USER"],"expiresAt":"2026-11-11T16:00:00Z"}}
```

Request AUTH đúng schema nhưng thiếu token/token sai kiểu, chữ ký sai, sai issuer,
token hết hạn hoặc claim không hợp lệ trả `UNAUTHORIZED`; không gửi chi tiết token/lỗi chữ ký cho client.
Mỗi lần xử lý AUTH, danh tính cũ bị xóa trước khi kiểm tra token. AUTH thất bại không giữ quyền cũ;
client có thể gửi AUTH lại trên cùng kết nối. Lỗi cấu trúc request được kiểm tra trước bước này và trả `INVALID_MESSAGE`.
Session ID do server tạo, không phải bearer credential và không cần client gửi lại.
Danh tính được lấy từ session của socket cho request tiếp theo. Các request bảo vệ sau khi JWT hết hạn
trả `UNAUTHORIZED`, nhưng socket chưa tự đóng; client có thể AUTH lại bằng JWT mới hoặc reconnect.
`UNAUTHORIZED`/`FORBIDDEN` trả JSON response và giữ kết nối; frame/JSON không đọc được thì đóng kết nối như phần codec bên dưới.

Hiện AUTH tin các claim đã ký đến hạn JWT; chưa truy vấn lại trạng thái tài khoản/thu hồi token trong database.
Kiểm tra nghiệp vụ, trạng thái tài khoản khi đặt giá và chính sách đổi danh tính khi đã JOIN room
sẽ được bổ sung cùng service/room handler. Heartbeat chủ động và theo dõi `PONG` chưa triển khai.

| Thuộc tính | Lựa chọn hiện tại | Lý do |
|---|---|---|
| Transport | TCP | Bảo đảm thứ tự và không mất byte |
| Cổng | `SERVER_PORT`, mặc định `5000` | Không hard-code khi triển khai |
| Framing | 4 byte độ dài `N` big-endian + đúng `N` byte JSON | Tách message ngay cả khi TCP chia nhỏ hoặc gộp dữ liệu |
| Encoding | UTF-8 | Hỗ trợ tiếng Việt |
| Giới hạn | `1 <= N <= 65_536` byte payload; không tính 4 byte prefix | Giới hạn bộ nhớ và thống nhất kích thước gửi/nhận |

- Payload phải là một JSON object; encoder nhận `JsonNode` cho response/event và ghi JSON UTF-8.
- Decoder đọc đủ prefix và payload trước khi parse JSON. EOF giữa frame gây `EOFException`.
- Độ dài không hợp lệ gây `IOException("FRAME_TOO_LARGE_OR_INVALID")`; JSON lỗi hoặc không phải object gây `IOException("INVALID_MESSAGE")`.
  Đây là lỗi nội bộ codec, chưa phải response error trên mạng. Khi tích hợp, caller phải đóng kết nối nếu prefix không hợp lệ hoặc frame bị cắt để tránh đọc sai ranh giới.
- Encoder kiểm tra message và kích thước trước khi ghi. Nếu lỗi I/O xảy ra giữa lúc ghi frame, caller phải đóng kết nối.
- Mọi nơi gửi response/event trên cùng kết nối phải dùng chung một `DataOutputStream`.
  Encoder khóa instance này trong lúc ghi cả prefix, payload và flush để tránh trộn frame.
  Mỗi kết nối có stream riêng, nên khóa này không chặn thao tác ghi của các kết nối khác.

Greeting text `200 CONNECTED` và các lệnh text `PING`/`QUIT` của skeleton cũ không còn là mô tả hành vi hiện tại.

EOF, connection reset hoặc lỗi đọc chỉ kết thúc session của client tương ứng; listener và các client khác tiếp tục chạy.

### HTTP API tạo thông báo

`GET /me/notifications` yêu cầu JWT có `ROLE_USER` hoặc `ROLE_ADMIN` và trả về danh sách thông báo
gửi riêng cho người dùng hiện tại cùng các thông báo chung, sắp xếp mới nhất trước.

`POST /notifications?receiverId=12` yêu cầu JWT có `ROLE_ADMIN` qua `@PreAuthorize`. Server luôn lấy người gửi từ
JWT hiện tại; client không được truyền `senderId`. Query parameter `receiverId` là tùy chọn: có giá trị thì
gửi riêng cho người dùng đó, còn không truyền thì tạo thông báo chung cho mọi người dùng.

```json
{
  "title": "Auction ended",
  "content": "You won the auction"
}
```

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Tạo thành công | `201 Created` | Chuỗi `Tạo thông báo thành công` |
| Request sai/rỗng/quá giới hạn | `400 Bad Request` | Lỗi validation theo từng trường |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |
| JWT không có vai trò admin | `403 Forbidden` | Lỗi phân quyền |
| Không tìm thấy `receiverId` | `404 Not Found` | `Không tìm thấy người nhận` |

### HTTP API tạo item

`POST /admin/items` yêu cầu JWT có `ROLE_ADMIN`. Server lấy chủ sở hữu ban đầu từ claim `userId`
của JWT; request không nhận `ownerId` để client không thể tạo item thay người khác. Danh sách `images` là
tùy chọn và có tối đa 20 phần tử.

```json
{
  "name": "Mechanical keyboard",
  "quantity": 3,
  "description": "New, sealed",
  "images": ["https://example.test/keyboard.jpg"]
}
```

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Tạo thành công | `201 Created` | Chuỗi `Tạo item thành công` |
| Tên rỗng, quantity không dương hoặc quá 20 ảnh | `400 Bad Request` | Lỗi validation theo từng trường |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |
| JWT không có vai trò admin | `403 Forbidden` | Lỗi phân quyền |
| Không tìm thấy user trong claim `userId` | `404 Not Found` | `Không tìm thấy người tạo item` |

### HTTP API lấy danh sách phiên đấu giá

`GET /api/auctions` yêu cầu JWT hợp lệ và trả về snapshot của các phiên đấu giá, sắp xếp theo
`startTime` mới nhất trước. Mỗi phần tử gồm thông tin phiên (`id`, `currentPrice`, `step`,
`winningUserId`, `winningUsername`, `startTime`, `endTime`, `status`) và thông tin item kèm danh
sách ảnh. `winningUserId` và `winningUsername` bằng `null` khi chưa có lượt đặt giá thành công. Endpoint
không nhúng lịch sử bid để giữ payload danh sách nhỏ; lịch sử bid được cung cấp bởi endpoint riêng.

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Lấy danh sách thành công | `200 OK` | Mảng snapshot; trả về `[]` nếu chưa có phiên nào |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |

### HTTP API lấy chi tiết phiên đấu giá

`GET /api/auctions/{id}` yêu cầu JWT hợp lệ và trả về snapshot hiện tại của một phiên đấu giá.
Response dùng cùng cấu trúc `AuctionResponse` với API danh sách, bao gồm thông tin item, giá hiện tại,
bước giá, người đang dẫn đầu, thời gian và trạng thái. Lịch sử bid không được nhúng trong response.

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Lấy snapshot thành công | `200 OK` | Snapshot của phiên đấu giá |
| Không tồn tại phiên | `404 Not Found` | `Không tìm thấy phiên đấu giá` |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |

### HTTP API tạo và lên lịch phiên đấu giá

`POST /api/admin/auctions` yêu cầu JWT có `ROLE_ADMIN`. Mỗi item chỉ được gắn với một phiên đấu
giá. Phiên mới có trạng thái `SCHEDULED`, `currentPrice` bằng `startingPrice` và chưa có người dẫn đầu.

```json
{
  "itemId": 10,
  "startingPrice": 1000000,
  "step": 100000,
  "startTime": "2026-11-05T09:00:00",
  "endTime": "2026-11-05T11:00:00"
}
```

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Tạo thành công | `201 Created` | Chuỗi thông báo `Tạo phiên đấu giá thành công` |
| Request thiếu, giá không dương hoặc thời gian không hợp lệ | `400 Bad Request` | Lỗi validation |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |
| JWT không có vai trò admin | `403 Forbidden` | Lỗi phân quyền |
| Không tìm thấy item | `404 Not Found` | `Không tìm thấy item` |
| Item đã có phiên đấu giá | `409 Conflict` | `Item đã có phiên đấu giá` |

### HTTP API bắt đầu phiên đấu giá

`PATCH /admin/auctions/{id}/start` yêu cầu JWT có `ROLE_ADMIN`, không cần request body.
Server tìm phiên theo `id`, đặt trạng thái `ACTIVE` và lưu vào database bằng `startAution(Long id)`.
Hiện thao tác này đặt `ACTIVE` bất kể trạng thái trước đó.
Thành công trả `200 OK` với chuỗi `Bắt đầu phiên đấu giá thành công`; không tìm thấy phiên trả `404 Not Found`.
Thiếu/sai JWT trả `401 Unauthorized`; tài khoản không có vai trò admin trả `403 Forbidden`.

Các URL tạo và quản lí hiện tại trong controller (không có prefix `/api`) đều chỉ dành cho admin:
`POST /admin/items`, `POST /admin/auctions`, `PATCH /admin/auctions/{id}/start`,
`PATCH /admin/auctions/{id}/command`. Chúng được bảo vệ bởi matcher `/admin/**` và `@PreAuthorize("hasRole('ADMIN')")`.

### HTTP API lệnh quản lí phiên đấu giá

`PATCH /api/admin/auctions/{id}/command` yêu cầu JWT có `ROLE_ADMIN`. Request chỉ chứa một lệnh
để không tạo ra các tổ hợp boolean mâu thuẫn.

```json
{
  "command": "CANCEL",
  "reason": "Thông tin item không chính xác"
}
```

- `PAUSE` chỉ áp dụng cho phiên `ACTIVE`, chuyển sang `PAUSED` và ghi `pausedAt`.
- `RESUME` chỉ áp dụng cho phiên `PAUSED`, chuyển về `ACTIVE` và cộng thời gian đã pause vào `endTime`.
- `CANCEL` áp dụng cho phiên chưa kết thúc/chưa hủy, yêu cầu `reason`, chuyển sang `CANCELLED` và xóa người dẫn đầu.
- Việc phát sự kiện tương ứng tới các client đang tham gia sẽ do giao thức TCP đảm nhiệm.

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Thực hiện thành công | `200 OK` | Chuỗi thông báo `Thực hiện lệnh đấu giá thành công` |
| Thiếu command hoặc thiếu lý do hủy | `400 Bad Request` | Lỗi validation/nghiệp vụ |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |
| JWT không có vai trò admin | `403 Forbidden` | Lỗi phân quyền |
| Không tìm thấy phiên | `404 Not Found` | `Không tìm thấy phiên đấu giá` |
| Chuyển trạng thái không hợp lệ | `409 Conflict` | Trạng thái hiện tại không cho phép command |

### HTTP API lấy lịch sử đặt giá của người dùng

`GET /api/me/bids?page=0&size=20` yêu cầu JWT có `ROLE_USER` hoặc `ROLE_ADMIN`. Server luôn lấy
`userId` từ JWT, không nhận user ID từ query parameter. Kết quả được phân trang, sắp xếp theo
`createdAt` giảm dần; `size` mặc định là 20 và tối đa là 100.

Mỗi `BidResponse` gồm `id`, `auctionId`, `itemName`, `amount`, `status`, `createdAt` và `requestId`.
Database có index `(user_id, created_at)` để tránh quét toàn bộ bảng khi lịch sử lớn.

| Kết quả | HTTP status | Nội dung |
|---|:---:|---|
| Lấy lịch sử thành công | `200 OK` | Một trang `BidResponse`; `content` rỗng nếu chưa đặt giá |
| `page < 0`, `size < 1` hoặc `size > 100` | `400 Bad Request` | Lỗi phân trang |
| Thiếu hoặc sai JWT | `401 Unauthorized` | Lỗi xác thực |
| JWT không có role phù hợp | `403 Forbidden` | Lỗi phân quyền |

> Complete this document **before** implementing a command (Milestone M2), and keep it in sync with the code.
> It is graded under **A2 — Protocol Design**: completeness *and* the reasoning behind your choices.
> The examples below are illustrations — replace them with your own protocol.

---

## 1. Overview

| Property | Our choice | Why |
|----------|-----------|-----|
| **Protocol name / version** | *(e.g., SimpleChatProtocol — SCP/1.0)* | |
| **Transport** | `TCP` / `UDP` / both | *(reliable & ordered vs. low latency & loss-tolerant)* |
| **Default port** | `5000` | |
| **Message framing** | delimiter / length-prefixed / fixed-length | *(how the receiver finds message boundaries)* |
| **Data format** | JSON / text / binary | |
| **Session model** | stateful / stateless | *(does the server remember login/session per connection?)* |
| **Character encoding** | UTF-8 | |

---

## 2. Message Framing

TCP is a **byte stream**: one `send()` may arrive as several `recv()` results, and several sends may arrive in one.
Your receiver must reassemble complete messages. Choose and describe one approach:

**Option A — Delimiter-based** (common for text/JSON): each message ends with `\n` (or `\r\n`).
The payload must never contain the delimiter (escape it, or use a format where it cannot appear).

```text
<MESSAGE>\n
```

**Option B — Length-prefixed** (works for any payload, including binary): a 4-byte big-endian length, then the payload.

```text
+-------------------+------------------------------------------+
| Length (4 bytes)  | Payload (JSON / binary / UTF-8 text)     |
+-------------------+------------------------------------------+
```

**Our framing:** *(describe it, including the maximum message size and what happens when it is exceeded)*

---

## 3. Message Format

### 3.1 Example: JSON

Request:

```json
{ "command": "ACTION_NAME", "requestId": "42", "payload": { "key": "value" } }
```

Response:

```json
{ "command": "ACTION_NAME_RESPONSE", "requestId": "42", "status": "OK", "code": 200, "message": "...", "data": {} }
```

### 3.2 Example: Plain text (SMTP / Redis style)

```text
COMMAND [ARG1] [ARG2] ...\r\n
```

e.g. `LOGIN alice secret\r\n`, `SEND bob Hello there\r\n`, `QUIT\r\n`

**Our format:** *(describe it)*

---

## 4. Command Reference

| Command | Direction | Parameters / payload | Response(s) | Description |
|---------|:---------:|----------------------|-------------|-------------|
| `HELLO` | C → S | `{"clientVersion": "1.0"}` | `HELLO_RESPONSE` | Start a session, negotiate version |
| `AUTH` | C → S | `{"username": "...", "password": "..."}` | `AUTH_RESPONSE` 200 / 401 | Log in |
| `LIST_USERS` | C → S | `{}` | `LIST_USERS_RESPONSE` | Users currently online |
| `SEND_MSG` | C → S | `{"to": "...", "content": "..."}` | 200 / 404 | Message to a user or room |
| `NOTIFY_MSG` | S → C | `{"from": "...", "content": "..."}` | — | Server pushes an incoming message |
| `PING` / `PONG` | both | `{}` | — | Keep-alive / liveness check |
| `QUIT` | C → S | `{"reason": "..."}` | `QUIT_ACK` | Close the session gracefully |

---

## 5. Status Codes & Errors

| Code | Name | Meaning |
|:----:|------|---------|
| 200 | `OK` | Success |
| 201 | `CREATED` | Resource created |
| 400 | `BAD_REQUEST` | Malformed message or missing field |
| 401 | `UNAUTHORIZED` | Not logged in / wrong credentials |
| 403 | `FORBIDDEN` | Not allowed |
| 404 | `NOT_FOUND` | Target user/resource does not exist |
| 409 | `CONFLICT` | e.g., username already online |
| 413 | `TOO_LARGE` | Message exceeds the maximum size |
| 500 | `INTERNAL_ERROR` | Unexpected server error |

**What does the server do on a malformed message?** *(reply 400 and keep the connection? close it? count strikes?)*

---

## 6. Sequence Diagrams

### 6.1 Handshake & Authentication

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant S as Server
    C->>S: TCP connect (SYN, SYN-ACK, ACK)
    C->>S: HELLO {"clientVersion": "1.0"}
    S-->>C: HELLO_RESPONSE {"code": 200}
    C->>S: AUTH {"username": "alice", "password": "..."}
    alt valid credentials
        S-->>C: AUTH_RESPONSE {"code": 200, "token": "..."}
    else invalid
        S-->>C: AUTH_RESPONSE {"code": 401}
    end
```

### 6.2 Message Exchange & Disconnect

```mermaid
sequenceDiagram
    autonumber
    actor C1 as Client 1
    participant S as Server
    actor C2 as Client 2
    C1->>S: SEND_MSG {"to": "client2", "content": "Hello!"}
    S-->>C1: SEND_MSG_RESPONSE {"code": 200}
    S->>C2: NOTIFY_MSG {"from": "client1", "content": "Hello!"}
    C1->>S: QUIT
    S-->>C1: QUIT_ACK
    S->>S: release client 1 socket & handler
    S->>C2: NOTIFY_USER_OFFLINE {"user": "client1"}
```

*(Add a diagram for each important flow, including at least one error/abnormal flow.)*

---

## 7. Limits, Timeouts & Safety

| Rule | Our value | Why |
|------|-----------|-----|
| Max message size | *(e.g., 64 KB)* | Prevent memory exhaustion from garbage streams |
| Idle / read timeout | *(e.g., 90 s)* | Detect dead clients |
| Keep-alive | *(e.g., PING every 30 s)* | |
| Max clients | | |
| Authentication of sensitive commands | | |

---

## HTTP register endpoint

`POST /auth/register` and `POST /public/register` share the same registration request and do not require a JWT. The `/public/register` route is retained for compatibility with existing Postman requests.

## 8. Design Rationale

*(The most important section for grading. For each major choice — transport, framing, format, session model —
explain why you chose it, what alternative you rejected, and what the trade-off is.)*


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
