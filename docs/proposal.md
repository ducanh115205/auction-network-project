# Project Proposal — Milestone M1

> Keep it to **1–2 pages**. This document is the main evidence for rubric criterion **A1 — Problem & Idea**.
> AI may help you brainstorm or critique — log it in [`ai-log.md`](ai-log.md) — but the problem, the choices and
> the reasoning must be the team's own. Expect to be asked about this document in the oral defense.

---

## 1. Team & Topic

- **Team:** Nhóm 0014 — Nguyễn Hữu Khánh Duy (B23DCCN243, GitHub: @youngboiseetinh-2602).
- **Topic:** Hệ thống đấu giá trực tuyến.

## 2. Problem

- What problem are you solving, and **who** has it?

  Người tổ chức và người tham gia đấu giá cần quản lý phiên, theo dõi giá và đặt giá từ xa. Khi nhiều người cùng đặt giá, hệ thống cần kiểm tra giá hợp lệ, cập nhật người dẫn đầu nhất quán và thông báo kịp thời cho những người đang theo dõi phiên.

- How is it solved today (existing solutions)? Why is that not good enough for your scenario?

  Có thể tổ chức đấu giá qua nhóm chat hoặc ghi nhận thủ công, nhưng các cách này khó theo dõi giá hợp lệ và trạng thái phiên khi nhiều người đặt giá cùng lúc. Dự án xây dựng một hệ thống tập trung để server kiểm tra yêu cầu đặt giá, quản lý trạng thái và xác định kết quả theo quy tắc thống nhất.

## 3. Idea

- Your solution in 3–5 sentences.

  Xây dựng hệ thống đấu giá trực tuyến cho người tổ chức và người tham gia. Người tổ chức tạo vật phẩm, tạo phiên và điều khiển trạng thái đấu giá. Người tham gia theo dõi phiên, đặt giá và nhận cập nhật giá cùng người đang dẫn đầu theo thời gian thực. Khi phiên kết thúc, hệ thống xác định người thắng và cập nhật quyền sở hữu vật phẩm.

- What is **interesting or new** about it compared with existing solutions?

  So với tổ chức đấu giá qua nhóm chat hoặc ghi nhận thủ công, hệ thống tập trung thông tin vật phẩm, giá hiện tại, người dẫn đầu và trạng thái phiên tại một nơi. Người tham gia có thể theo dõi lịch sử đặt giá và các vật phẩm mình sở hữu; người tổ chức có thể tạm dừng, tiếp tục hoặc hủy phiên khi cần.

## 4. Scope

| Must have (M3) | Nice to have | Out of scope |
|----------------|--------------|--------------|
| Đăng ký, đăng nhập và phân quyền Admin/User | Chưa xác định | Thanh toán |
| Quản lý vật phẩm, ảnh và tạo phiên đấu giá | | Ký quỹ |
| Theo dõi phiên, tham gia/rời phòng, đặt giá và nhận cập nhật realtime | | Giao hàng |
| Bắt đầu, tạm dừng, tiếp tục, hủy và kết thúc phiên; xác định người thắng | | Chat trực tiếp |
| Xem lịch sử đặt giá, kho vật phẩm và thông báo | | |
| Phục vụ nhiều client đồng thời, xử lý dữ liệu lỗi và ngắt kết nối đột ngột; chạy server bằng Docker Compose | | |

## 5. Key Networking Challenge

What is the hardest networking problem in your project, and how do you plan to tackle it?
*(E.g., message framing for binary file chunks, keeping game state consistent between players, detecting dead
clients, fairness when 100 clients send at once, resuming an interrupted transfer.)*

- **Xử lý nhiều client cùng lúc.**

  **Hướng xử lý:** Mỗi kết nối được xử lý bằng một virtual thread Java 21. Bảo vệ dữ liệu session/room dùng chung và thao tác ghi frame trên cùng socket; dùng transaction có khóa hàng database khi nhiều client cùng đặt giá vào một phiên.

- **Xử lý khi client mất kết nối.**

  **Hướng xử lý:** Bắt EOF và lỗi socket trong ClientHandler; đóng socket, xóa session và gỡ client khỏi các phòng trong khối finally để các client khác tiếp tục hoạt động. Với trường hợp mất mạng nhưng chưa phát sinh EOF/lỗi socket, cần bổ sung read timeout hoặc heartbeat để phát hiện kết nối không còn hoạt động.

## 6. Initial Design Sketch

- **Transport:** TCP — truyền dữ liệu tin cậy, đúng thứ tự, phù hợp với yêu cầu đặt giá và cập nhật trạng thái phiên.
- **Message framing & format:** Length-prefix gồm 4 byte độ dài big-endian và JSON UTF-8, giới hạn payload 65.536 byte. Request gồm `type`, `requestId`, `command`, `payload`; server trả RESPONSE theo `requestId` và gửi EVENT để cập nhật realtime.
- **First 3–5 commands:**

  | Command | Direction | Purpose |
  |---------|-----------|---------|
  | `AUTH` | Client → Server | Xác thực JWT và gắn danh tính vào session TCP |
  | `JOIN_AUCTION` | Client → Server | Tham gia phòng đấu giá và nhận snapshot hiện tại |
  | `LEAVE_AUCTION` | Client → Server | Rời phòng đấu giá |
  | `PLACE_BID` | Client → Server | Gửi yêu cầu đặt giá vào một phiên |
  | `PING` | Client → Server | Kiểm tra kết nối; server phản hồi PONG |

- **Concurrency model:** Virtual thread per connection — mỗi kết nối được xử lý bằng một virtual thread; bảo vệ dữ liệu session/room dùng chung và thao tác ghi frame trên cùng socket.
- **Language(s):** Java 21.

## 7. Alternatives Considered

| Option | Chosen? | Why / why not |
|--------|:-------:|---------------|
| TCP | Yes | Truyền dữ liệu tin cậy, đúng thứ tự; phù hợp với yêu cầu đặt giá và cập nhật trạng thái phiên |
| UDP | No | Cần tự bổ sung xác nhận, truyền lại và sắp xếp thông điệp để đáp ứng luồng đấu giá |
| Length-prefix + JSON UTF-8 | Yes | Đọc đúng ranh giới message khi TCP chia nhỏ hoặc gộp dữ liệu; JSON dễ kiểm tra khi debug |
| Delimiter | No | Cần thống nhất ký tự kết thúc và quy tắc escape; nhóm chọn đọc theo độ dài payload |
| Fixed-length | No | Các lệnh và sự kiện có độ dài khác nhau, kích thước cố định dễ gây lãng phí hoặc giới hạn nội dung |
| Virtual thread per connection | Yes | Giữ cách xử lý socket đơn giản, giảm chi phí thread cho nhiều kết nối chủ yếu chờ I/O; vẫn cần kiểm soát tài nguyên |
| Fixed thread pool | No | Với handler giữ kết nối lâu dài, mỗi client chiếm một worker; client mới phải chờ khi hết worker |
| NIO / event loop | No | Có thể phục vụ nhiều kết nối nhưng quản lý buffer và trạng thái đọc/ghi phức tạp hơn |

## 8. Ownership Plan

| Member | Will own (modules / documents) |
|--------|--------------------------------|
| Nguyễn Hữu Khánh Duy | REST module và TCP Auction Server (`server/src/main/java/com/javaweb/`) |

> Split by **vertical slices or components** (e.g., protocol + parser, session manager, client), not "one person
> writes code, another writes docs". Everyone is examined individually on what they own.

## 9. Risks

| Risk | Mitigation |
|------|------------|
| Xung đột khi nhiều client cùng đặt giá | Dùng transaction và khóa hàng Auction |
| Đọc sai message khi TCP chia nhỏ hoặc gộp dữ liệu | Dùng length-prefix, đọc đủ prefix và payload |
| Client ngắt đột ngột để lại tài nguyên | Dọn socket, session và room trong finally |

## 10. Instructor Feedback

*(Filled in after M1 review.)*
