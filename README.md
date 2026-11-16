# Project Name

> **Course:** Network Programming (INT1433) · PTIT · Instructor: Dr. Hung N. Dang
>
> *One-sentence pitch: what your system does and for whom.*

👋 **New here? Read first:** [`docs/student-guide.md`](docs/student-guide.md) · 📜 Brief & grading: [`INSTRUCTION.md`](INSTRUCTION.md) · 🚀 Workflow: [`GETTING_STARTED.md`](GETTING_STARTED.md)

> **Template note:** replace every *(italic placeholder)* below. Sections marked **(mandatory)** are required for grading.

---

## 1. Team (mandatory)

| # | Full name | Student ID | Class | GitHub | Role |
|:-:|-----------|:----------:|:-----:|--------|------|
| 1 | Nguyễn Hữu Khánh Duy| B23DCCN243 | | @youngboiseetinh-2602 | Backend Developer — TCP Auction Server |
| 2 | | | | @ | |
| 3 | | | | @ | |

**Topic:** *(e.g., Multi-room chat over TCP)*

---

## 2. Problem & Idea (mandatory)

- **Problem:** Người tổ chức và người tham gia đấu giá cần một hệ thống trực tuyến giúp cập nhật giá và trạng thái phiên kịp thời, xử lý nhất quán khi nhiều người cùng đặt giá.
- **Our idea:** Xây dựng website đấu giá cho Admin và User. REST phục vụ đăng nhập, quản lý vật phẩm và tra cứu; WebSocket Gateway kết nối TCP Auction Server để tham gia phòng, đặt giá và nhận cập nhật realtime.
- **What makes it non-trivial:** Tự thiết kế giao thức TCP, phục vụ nhiều kết nối đồng thời, xử lý các lượt đặt giá cạnh tranh, broadcast đúng phòng và dọn tài nguyên khi client mất kết nối.
- **Out of scope:** Thanh toán, ký quỹ, giao hàng, chat trực tiếp.

Full proposal: [`docs/proposal.md`](docs/proposal.md)

---

## 3. Features

Các dấu tích dưới đây thể hiện phần đã triển khai trong mã nguồn, không thay thế bằng chứng kiểm thử ở mục 6.

- [x] **Connection & session:** Kết nối TCP, xác thực JWT qua AUTH, quản lý session và dọn tài nguyên khi ngắt kết nối.
- [x] **Custom protocol:** Frame gồm 4 byte độ dài big-endian và JSON UTF-8, giới hạn payload 65.536 byte; mô tả tại [`docs/protocol-design.md`](docs/protocol-design.md).
- [x] **Concurrency:** Virtual threads phục vụ nhiều kết nối; bảo vệ session, room và thao tác ghi frame; khóa hàng database khi xử lý đặt giá đồng thời.
- [x] **Robustness:** abrupt disconnects, malformed messages
- [x] **Feature A:** Đặt giá qua TCP: JOIN/LEAVE phòng, trả snapshot, PLACE_BID kiểm tra bước giá và chống xử lý trùng requestId; broadcast sau commit.
- [x] **Feature B:** Quản lý phiên qua REST: Tạo phiên, bắt đầu, tạm dừng, tiếp tục và hủy phiên.

---

## 4. Architecture

```mermaid
graph LR
    subgraph Clients
        C1["TCP Client 1"]
        C2["TCP Client 2"]
    end
    subgraph Server Container
        S["TCP Auction Server<br/>SERVER_PORT: 5000 mặc định<br/>Virtual thread per connection"]
        ST[("Sessions / Auction rooms")]
        A["AuctionService"]
        B["AuctionBroadcaster"]
        S --- ST
        S --> A
        A -->|Sau commit| B
    end
    DB[("MySQL")]
    A --> DB
    C1 -->|TCP: 4-byte length + JSON UTF-8| S
    C2 -->|TCP: 4-byte length + JSON UTF-8| S
    B -->|EVENT tới thành viên room| C1
    B -->|EVENT tới thành viên room| C2
```

| Aspect | Our choice | Why (one line) |
|--------|-----------|----------------|
| Language | Java 21 | Hỗ trợ Socket và virtual threads |
| Transport | TCP | Truyền dữ liệu tin cậy, đúng thứ tự |
| Framing | Length-prefix | 4 byte độ dài big-endian + JSON UTF-8, tách message khi TCP chia nhỏ hoặc gộp dữ liệu |
| Concurrency model | Virtual thread per connection | Xử lý độc lập nhiều kết nối |

Details: [`docs/architecture.md`](docs/architecture.md)

---

## 5. Quick Start

```bash
cp .env.example .env          # or: make init
docker compose up --build -d  # start the server   (or: make up)
docker compose run --rm client  # start a client — repeat in more terminals (or: make client)
docker compose down           # stop everything    (or: make down)
```

*(Add any extra steps, e.g., running a GUI client natively.)*

---

## 6. Demo & Test Evidence

*(Screenshots or terminal output of: several clients at once, abrupt disconnect handling, your concurrency test.
Put images in `docs/asset/`. Full results: [`docs/testing-guide.md`](docs/testing-guide.md).)*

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

| Tool / model | Used by | Used for | Files / modules | Level |
|--------------|---------|----------|-----------------|-------|
| OpenAI Codex | Nguyễn Hữu Khánh Duy | Hỗ trợ phân chia package, gợi ý thiết kế, viết code và giải thích mã nguồn | REST + TCP module | Generated |

**Levels:** **Assist** — explanations, suggestions, review; we wrote the code. **Co-write** — AI drafted parts, we
substantially rewrote. **Generated** — AI wrote most of it; we reviewed, tested and can explain it.

### 8.2 Decisions we made ourselves

- Chọn TCP để truyền dữ liệu tin cậy, đúng thứ tự.
- Chọn length-prefix + JSON UTF-8 để phân biệt các message.
- Chọn virtual threads Java 21 để xử lý nhiều kết nối.
- Chọn khóa hàng database khi đặt giá để tránh cập nhật giá xung đột.
- Chọn broadcast sau commit để client chỉ nhận thay đổi đã lưu thành công.
- Chọn luồng xác thực cho TCP.

### 8.3 Where AI was wrong — and how we found out

- **AI đã làm sai:** Phức tạp hóa luồng xác thực bên TCP Server.
- **Cách phát hiện:** Liệt kê các phương án khác.
- **Cách sửa:** Chọn phương án thích hợp nhất.

### 8.4 Full log

See [`docs/ai-log.md`](docs/ai-log.md).

---

## 9. Contribution (mandatory)

| Member | Owns (modules / documents) | Key PRs / commits | AI-assisted parts | Contribution % |
|--------|----------------------------|-------------------|-------------------|:--------------:|
| Nguyễn Hữu Khánh Duy | REST module và TCP Auction Server (`server/src/main/java/com/javaweb/`) | #7 / `58f408a` — TCP Server 1.0; #6 / `4fb9ffb` — endpoint Admin bắt đầu phiên; #5 / `3b00709` — module đấu giá | REST + TCP module — Generated | 50% |
| | | | | |
| | | | | |

We confirm the table above is accurate and agreed by all members:

- [x] Member 1
- [x] Member 2
- [ ] Member 3

---

<sub>Based on the [network-programming-starter](https://github.com/hungdn1701/network-programming-starter) template by Hung N. Dang.</sub>
