# Gavel — Hệ thống đấu giá trực tuyến

> **Course:** Network Programming (INT1433) · PTIT · Instructor: Dr. Hung N. Dang
>
> Website cho phép người dùng theo dõi phiên đấu giá và gửi giá; quản trị viên quản lý vật phẩm và phiên đấu giá.

👋 **New here? Read first:** [`docs/student-guide.md`](docs/student-guide.md) · 📜 Brief & grading: [`INSTRUCTION.md`](INSTRUCTION.md) · 🚀 Workflow: [`GETTING_STARTED.md`](GETTING_STARTED.md)

---

## 1. Team (mandatory)

| # | Full name | Student ID | Class | GitHub | Role |
|:-:|-----------|:----------:|:-----:|--------|------|
| 1 | Nguyễn Hữu Khánh Duy| B23DCCN243 | | @youngboiseetinh-2602 | Backend Developer — TCP Auction Server |
| 2 | Nguyễn Đức Anh | B23DCCN033 | | @ducanh115205 | Frontend & Gateway Developer |
| 3 | | | | @ | |

**Topic:** Website đấu giá trực tuyến với giao thức TCP tự thiết kế.

---

## 2. Problem & Idea (mandatory)

- **Problem:** Người tổ chức và người tham gia đấu giá cần một hệ thống trực tuyến giúp cập nhật giá và trạng thái phiên kịp thời, xử lý nhất quán khi nhiều người cùng đặt giá.
- **Our idea:** Xây dựng website đấu giá cho Admin và User. REST phục vụ đăng nhập, quản lý vật phẩm và tra cứu; WebSocket Gateway kết nối TCP Auction Server để tham gia phòng, đặt giá và nhận cập nhật realtime.
- **What makes it non-trivial:** Tự thiết kế giao thức TCP, phục vụ nhiều kết nối đồng thời, xử lý các lượt đặt giá cạnh tranh, broadcast đúng phòng và dọn tài nguyên khi client mất kết nối.
- **Out of scope:** Thanh toán, ký quỹ, giao hàng, chat trực tiếp.

Full proposal: [`docs/proposal.md`](docs/proposal.md)

---

## 3. Features

- **Người dùng:** Đăng ký, đăng nhập, xem và tìm kiếm phiên đấu giá, xem chi tiết vật phẩm, lịch sử đặt giá, kho vật phẩm và thông báo.
- **Quản trị viên:** Tạo vật phẩm và tải ảnh, tạo phiên đấu giá, bắt đầu, tạm dừng, tiếp tục hoặc hủy phiên; gửi thông báo.
- **Đặt giá:** Giao diện gửi yêu cầu đặt giá qua WebSocket Gateway; TCP server kiểm tra phiên và mức giá trước khi xử lý.
- **Kết nối và phiên:** Gateway quản lý kết nối WebSocket và chuyển yêu cầu tới TCP server; xác thực bằng JWT qua lệnh `AUTH`.
- **Giao thức TCP:** Dùng frame gồm 4 byte độ dài và nội dung JSON UTF-8; lệnh và message được mô tả trong [`docs/protocol-design.md`](docs/protocol-design.md).
- **Xử lý đồng thời:** Server dùng virtual thread cho các kết nối và khóa dữ liệu phiên khi xử lý các lượt đặt giá cạnh tranh.
- **Xử lý lỗi:** Có xử lý message sai định dạng, mất kết nối và timeout request tại gateway.

Luồng đặt giá từ React qua Gateway đến TCP Server đã có mã triển khai; kết quả kiểm thử đầu cuối được ghi tại [`docs/testing-guide.md`](docs/testing-guide.md) khi có.

---

## 4. Architecture

```mermaid
graph LR
    UI["React trong trình duyệt"]

    subgraph App["Ứng dụng Java — DemoApplication"]
        REST["REST API"]
        GW["WebSocket Gateway"]
        TCP["TCP Auction Server"]
        SERVICE["Service"]
        ROOMS[("Sessions / Auction rooms")]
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

| Aspect | Our choice | Why (one line) |
|--------|-----------|----------------|
| Language | Java 21 | Hỗ trợ Socket và virtual threads |
| Transport | TCP | Truyền dữ liệu tin cậy, đúng thứ tự |
| Framing | Length-prefix | 4 byte độ dài big-endian + JSON UTF-8, tách message khi TCP chia nhỏ hoặc gộp dữ liệu |
| Concurrency model | Virtual thread per connection | Xử lý độc lập nhiều kết nối |

Details: [`docs/architecture.md`](docs/architecture.md)

Gateway và TCP server được cấu hình khởi động cùng `DemoApplication`; gateway vẫn giao tiếp với TCP server qua socket. Chi tiết các thành phần và vòng đời kết nối được mô tả trong tài liệu kiến trúc.

---

## 5. Quick Start

### Chạy frontend và backend trên máy

Yêu cầu Java 21, Maven, Node.js 22.12 trở lên và MySQL. Sao chép `.env.example` thành `.env` rồi cấu hình kết nối database và khóa JWT trên máy; không commit `.env`.

1. Mở dự án ở thư mục gốc bằng IntelliJ, tải lại Maven để nhận cả module `gateway` và `server`.
2. Khởi động MySQL, sau đó chạy `server/src/main/java/com/javaweb/DemoApplication.java`. HTTP mặc định dùng cổng `8080`, TCP mặc định dùng `5000`.
3. Mở terminal mới tại thư mục gốc:

```powershell
cd client
npm install
npm run dev
```

Mở địa chỉ Vite hiển thị trong terminal, thường là `http://127.0.0.1:5173`. Vite chuyển `/api` và `/ws` đến backend; thay `BACKEND_URL` trong cấu hình frontend nếu backend dùng địa chỉ khác. Xem [`client/README.md`](client/README.md) để biết thêm chi tiết.


### Docker

Cấu hình Docker hiện chưa được xác nhận hoạt động; các lệnh dự kiến:

```bash
cp .env.example .env          # or: make init
docker compose up --build -d  # start the server   (or: make up)
docker compose run --rm client  # start a client — repeat in more terminals (or: make client)
docker compose down           # stop everything    (or: make down)
```

---

## 6. Demo & Test Evidence

Kết quả kiểm thử được cập nhật trong [`docs/testing-guide.md`](docs/testing-guide.md), bao gồm khởi động hệ thống, đăng nhập, tham gia phiên và đặt giá, nhiều client đồng thời, ngắt kết nối và dữ liệu sai định dạng. Ảnh minh chứng được lưu tại `docs/asset/` khi có.

Lệnh kiểm tra frontend (chạy trong `client/`):

```powershell
npm test
npm run build
```

Các lệnh này không thay thế kiểm thử toàn bộ React → Gateway → TCP Server.

---

## 7. Documentation

| Document | Content |
|----------|---------|
| [`docs/proposal.md`](docs/proposal.md) | M1 — problem, idea, scope, plan |
| [`docs/protocol-design.md`](docs/protocol-design.md) | Application-layer protocol specification |
| [`docs/architecture.md`](docs/architecture.md) | Concurrency model, components, connection lifecycle |
| [`docs/testing-guide.md`](docs/testing-guide.md) | Test methods and our test evidence |
| [`docs/ai-log.md`](docs/ai-log.md) | AI usage log |

---

## 8. AI Disclosure (mandatory)

> Policy: [`INSTRUCTION.md` §7](INSTRUCTION.md#7-ai-usage-policy). Disclosing AI use never lowers your score — hiding it does.

### 8.1 Summary

| Tool / model | Used by | Used for | Files / modules                                    | Level |
|--------------|---------|----------|----------------------------------------------------|-------|
| OpenAI Codex | Nguyễn Hữu Khánh Duy | Hỗ trợ phân chia package, gợi ý thiết kế, viết code và giải thích mã nguồn | REST + TCP module                                  | Generated |
| OpenAI Codex | Nguyễn Đức Anh | Tạo mã giao diện React, kết nối REST và tích hợp WebSocket cho phiên đấu giá | `client/src/`, `client/tests/` | Generated |
| OpenAI Codex | Nguyễn Đức Anh | Hỗ trợ xây dựng WebSocket Gateway, TCP client, codec, định tuyến và quản lý kết nối | `gateway/` | Generated |

**Levels:** **Assist** — explanations, suggestions, review; we wrote the code. **Co-write** — AI drafted parts, we
substantially rewrote. **Generated** — AI wrote most of it; we reviewed, tested and can explain it.

Chi tiết quá trình sử dụng AI nằm trong [`docs/ai-log.md`](docs/ai-log.md).

### 8.2 Decisions we made ourselves

- Chọn TCP để truyền dữ liệu tin cậy, đúng thứ tự.
- Chọn length-prefix + JSON UTF-8 để phân biệt các message.
- Chọn virtual threads Java 21 để xử lý nhiều kết nối.
- Chọn khóa hàng database khi đặt giá để tránh cập nhật giá xung đột.
- Chọn broadcast sau commit để client chỉ nhận thay đổi đã lưu thành công.
- Chọn luồng xác thực cho TCP.
- Sử dụng WebSocket Gateway để kết nối giao diện React với TCP Auction Server: trình duyệt gửi JSON qua WebSocket, gateway đóng gói và chuyển tiếp qua TCP.
- Khởi động gateway cùng REST API và TCP server bằng `DemoApplication`; gateway vẫn sử dụng TCP socket để giao tiếp với server.
- Chưa triển khai heartbeat và tự kết nối lại trong phạm vi hiện tại; khi mất kết nối, người dùng tải lại trang để tham gia lại phiên.

### 8.3 Where AI was wrong — and how we found out

- **AI đã làm sai:** Phức tạp hóa luồng xác thực bên TCP Server, Phức tạp cac quá trình xử lý trong gateway.

- **Cách phát hiện:** Liệt kê các phương án khác.
- **Cách sửa:** Chọn phương án thích hợp nhất.

### 8.4 Full log

See [`docs/ai-log.md`](docs/ai-log.md).

---

## 9. Contribution (mandatory)

| Member | Owns (modules / documents) | Key PRs / commits | AI-assisted parts | Contribution % |
|--------|----------------------------|-------------------|-------------------|:--------------:|
| Nguyễn Hữu Khánh Duy | REST module và TCP Auction Server (`server/src/main/java/com/javaweb/`) | #7 / `58f408a` — TCP Server 1.0; #6 / `4fb9ffb` — endpoint Admin bắt đầu phiên; #5 / `3b00709` — module đấu giá | REST + TCP module — Generated |      50%       |
| Nguyễn Đức Anh | Giao diện React và WebSocket Gateway (`client/`, `gateway/`) | #9 / `20d262b` — React và tải ảnh; `53fe95e` — kết nối React với gateway | React, gateway và tích hợp WebSocket — Generated |      50%       |
| | | | |                |

We confirm the table above is accurate and agreed by all members:

- [x] Member 1
- [x] Member 2
- [ ] Member 3

---

<sub>Based on the [network-programming-starter](https://github.com/hungdn1701/network-programming-starter) template by Hung N. Dang.</sub>
