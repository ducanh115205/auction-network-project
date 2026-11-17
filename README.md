# Gavel — Hệ thống đấu giá trực tuyến

> Network Programming (INT1433) · PTIT · Dr. Hung N. Dang
>
> Website cho phép người dùng tham gia đấu giá và quản trị viên quản lý vật phẩm, phiên đấu giá.

Yêu cầu bài tập: [INSTRUCTION.md](INSTRUCTION.md).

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

- **Problem:** Người tổ chức và người tham gia cần theo dõi và đặt giá từ xa, cập nhật kết quả nhất quán khi nhiều người cùng tham gia.
- **Our idea:** Website có tài khoản Admin/User, quản lý vật phẩm và đặt giá theo thời gian thực.
- **What makes it non-trivial:** Xử lý nhiều kết nối TCP, đóng khung message, gửi cập nhật đúng phòng và dọn kết nối lỗi.
- **Out of scope:** Thanh toán, ký quỹ, giao hàng, chat trực tiếp.

Chi tiết: [docs/proposal.md](docs/proposal.md).

## 3. Features

- [x] **Connection & session:** Đăng nhập, xác thực TCP bằng JWT và quản lý phiên kết nối.
- [x] **Custom protocol:** Length-prefix + JSON UTF-8; đặc tả tại [docs/protocol-design.md](docs/protocol-design.md).
- [x] **Concurrency:** Virtual threads phục vụ nhiều kết nối, bảo vệ dữ liệu dùng chung.
- [x] **Robustness:** Xử lý mất kết nối, message sai định dạng và read timeout/PING-PONG.
- [x] **Feature A:** Tham gia phòng, đặt giá và nhận cập nhật giá/trạng thái phiên.
- [x] **Feature B:** Quản lý vật phẩm, ảnh, phiên đấu giá, lịch sử, kho vật phẩm và thông báo.

## 4. Architecture

```mermaid
graph LR
    UI[React] -->|HTTP| API[REST API]
    UI <-->|WebSocket| GW[Gateway / TCP Client]
    GW <-->|TCP| TCP[TCP Auction Server]
    API --> DB[(MySQL)]
    TCP --> DB
```

| Aspect | Our choice | Why |
|--------|------------|-----|
| Language | Java 21; JavaScript/React | Backend và giao diện web |
| Transport | TCP | Tin cậy, đúng thứ tự |
| Framing | Length-prefix + JSON UTF-8 | Xác định ranh giới message |
| Concurrency model | Virtual thread per connection | Xử lý nhiều kết nối |

REST, Gateway và TCP Server hiện chạy chung ứng dụng Java; Gateway trao đổi với TCP Server bằng socket. Chi tiết: [docs/architecture.md](docs/architecture.md).

## 5. Quick Start

Yêu cầu Docker Desktop và MySQL trên máy. Lần đầu sao chép `.env.example` thành `.env`, đặt kết nối MySQL và `JWT_SIGNER_KEY` ít nhất 32 byte; không ghi đè `.env` đã có.

```bash
docker compose up --build -d --wait
docker compose down
```

Mở **http://localhost:5173**. Cổng mặc định: frontend 5173, HTTP 8080, TCP 5000.

Compose mặc định dùng MySQL trên máy qua `DOCKER_DB_URL` (`host.docker.internal:3306`), schema `ltm`; không tự sao chép dữ liệu vào MySQL Docker. Mật khẩu DB và khóa JWT chỉ đặt trong `.env`. Cloudinary là tùy chọn để upload ảnh.

Chạy native: [server/README.md](server/README.md), [client/README.md](client/README.md).

## 6. Demo & Test Evidence

Lệnh kiểm tra nhanh trên Windows:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/docker-smoke.ps1
```

Kết quả đã chạy và những phần còn cần kiểm tra: [docs/testing-guide.md](docs/testing-guide.md). Ảnh demo đặt trong `docs/asset/`.

## 7. Documentation

| Document | Content |
|----------|---------|
| [docs/proposal.md](docs/proposal.md) | Bài toán, ý tưởng, phạm vi |
| [docs/protocol-design.md](docs/protocol-design.md) | Framing, message, lệnh và luồng TCP |
| [docs/architecture.md](docs/architecture.md) | Thành phần, đồng thời và vòng đời kết nối |
| [docs/testing-guide.md](docs/testing-guide.md) | Cách chạy test và bằng chứng |
| [docs/ai-log.md](docs/ai-log.md) | Nhật ký sử dụng AI |

## 8. AI Disclosure (mandatory)

### 8.1 Summary

| Tool / model | Used by | Used for | Files / modules                                    | Level |
|--------------|---------|----------|----------------------------------------------------|-------|
| OpenAI Codex | Nguyễn Hữu Khánh Duy | Hỗ trợ phân chia package, gợi ý thiết kế, viết code và giải thích mã nguồn | REST + TCP module                                  | Generated |
| OpenAI Codex | Nguyễn Đức Anh | Tạo mã giao diện React, kết nối REST và tích hợp WebSocket cho phiên đấu giá | `client/src/`, `client/tests/` | Generated |
| OpenAI Codex | Nguyễn Đức Anh | Hỗ trợ xây dựng WebSocket Gateway, TCP client, codec, định tuyến và quản lý kết nối | `gateway/` | Generated |

**Assist:** Giải thích/gợi ý. **Co-write:** AI viết một phần, nhóm chỉnh sửa đáng kể. **Generated:** AI viết phần lớn, nhóm chịu trách nhiệm review, kiểm thử và giải thích.

### 8.2 Decisions we made ourselves

- Chọn TCP và length-prefix + JSON UTF-8.
- Dùng virtual threads cho các kết nối và khóa dữ liệu khi đặt giá.
- Xác thực TCP bằng JWT; gửi cập nhật sau khi lưu thành công.
- Dùng Gateway nối giao diện web với TCP Server.

### 8.3 Where AI was wrong — and how we found out

AI từng làm phức tạp luồng xác thực TCP và xử lý Gateway. Nhóm so sánh các phương án và chọn cách phù hợp với phạm vi dự án.

### 8.4 Full log

[docs/ai-log.md](docs/ai-log.md). Chính sách AI: [INSTRUCTION.md §7](INSTRUCTION.md#7-ai-usage-policy).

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
