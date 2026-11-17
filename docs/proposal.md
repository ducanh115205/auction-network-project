# Project Proposal — Milestone M1

> Đề xuất dự án M1 — tiêu chí A1. Nhật ký AI: [ai-log.md](ai-log.md).

---

## 1. Team & Topic

- **Team:** Nhóm 0014 — Nguyễn Hữu Khánh Duy (B23DCCN243, GitHub: @youngboiseetinh-2602) và Nguyễn Đức Anh (B23DCCN033, GitHub: @ducanh115205).
- **Topic:** Hệ thống đấu giá trực tuyến.

## 2. Problem

- What problem are you solving, and **who** has it?

  Người tổ chức và người tham gia cần đấu giá từ xa, theo dõi giá và kết quả thống nhất khi nhiều người cùng đặt giá.

- How is it solved today (existing solutions)? Why is that not good enough for your scenario?

  Đấu giá trực tiếp yêu cầu có mặt tại địa điểm tổ chức; ghi nhận thủ công khó theo dõi khi nhiều người cùng đặt giá. Hệ thống trực tuyến giúp quản lý giá và kết quả tại một nơi.

## 3. Idea

- Your solution in 3–5 sentences.

  Xây dựng website đấu giá trực tuyến. Quản trị viên tạo vật phẩm và quản lý phiên; người dùng theo dõi, đặt giá và nhận cập nhật. Khi phiên kết thúc, hệ thống xác định người thắng và cập nhật quyền sở hữu vật phẩm.

- What is **interesting or new** about it compared with existing solutions?

  Giá, người dẫn đầu và trạng thái phiên được cập nhật cho người đang theo dõi. Người dùng có thể xem lại lịch sử đặt giá và kho vật phẩm.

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

- **Xử lý nhiều client cùng lúc.**

  **Hướng xử lý:** Mỗi kết nối dùng một virtual thread. Khóa dữ liệu dùng chung và khóa hàng Auction khi cập nhật giá.

- **Xử lý khi client mất kết nối.**

  **Hướng xử lý:** Bắt EOF/lỗi socket và dùng PING/PONG khi read timeout; đóng socket, xóa session và gỡ khỏi room trong finally.

- **Kết nối trình duyệt với TCP server.**

  **Hướng xử lý:** React trao đổi JSON với WebSocket Gateway. Với mỗi WebSocket, gateway tạo một TCP connection tương ứng, đóng và đọc frame theo giao thức, chuyển request đến server và đưa response/event về đúng kết nối trình duyệt.

## 6. Initial Design Sketch

- **Transport:** TCP — truyền dữ liệu tin cậy, đúng thứ tự, phù hợp với yêu cầu đặt giá và cập nhật trạng thái phiên.
- **Message framing & format:** 4 byte độ dài big-endian + JSON UTF-8, tối đa 65.536 byte. Có REQUEST, RESPONSE và EVENT; chi tiết tại [protocol-design.md](protocol-design.md).
- **First 3–5 commands:**

  | Command | Direction | Purpose |
  |---------|-----------|---------|
  | `AUTH` | Client → Server | Xác thực JWT và gắn danh tính vào session TCP |
  | `JOIN_AUCTION` | Client → Server | Tham gia phòng đấu giá và nhận snapshot hiện tại |
  | `LEAVE_AUCTION` | Client → Server | Rời phòng đấu giá |
  | `PLACE_BID` | Client → Server | Gửi yêu cầu đặt giá vào một phiên |
  | `PING` | Client → Server | Kiểm tra kết nối; server phản hồi PONG |

- **Concurrency model:** Virtual thread per connection; khóa session/room và ghi frame khi cần.
- **Language(s):** Java 21 và JavaScript/React; giao diện web kết nối TCP qua WebSocket Gateway.
- **Gateway:** Theo dõi request đang chờ theo `requestId`; xử lý dữ liệu sai định dạng, timeout và đóng kết nối. Khi mất kết nối trong lúc đặt giá, kết quả có thể chưa xác định và cần kiểm tra lịch sử trước khi gửi lại.

## 7. Alternatives Considered

| Option | Chosen? | Why / why not |
|--------|:-------:|---------------|
| TCP | Yes | Tin cậy, đúng thứ tự |
| UDP | No | Cần tự xử lý mất gói và thứ tự |
| Length-prefix + JSON UTF-8 | Yes | Xác định ranh giới message, dễ kiểm tra |
| Delimiter | No | Cần quy tắc ký tự kết thúc và escape |
| Fixed-length | No | Message có kích thước khác nhau |
| Virtual thread per connection | Yes | Xử lý nhiều socket theo cách đơn giản |
| Fixed thread pool | No | Kết nối lâu dài chiếm worker |
| NIO / event loop | No | Quản lý trạng thái đọc/ghi phức tạp hơn |

## 8. Ownership Plan

| Member | Will own (modules / documents) |
|--------|--------------------------------|
| Nguyễn Hữu Khánh Duy | REST module và TCP Auction Server (`server/src/main/java/com/javaweb/`) |
| Nguyễn Đức Anh | Giao diện React (`client/`) và WebSocket Gateway/TCP client (`gateway/`): kết nối, đóng/đọc frame, định tuyến message và theo dõi request đang chờ |

## 9. Risks

| Risk | Mitigation |
|------|------------|
| Xung đột khi nhiều client cùng đặt giá | Dùng transaction và khóa hàng Auction |
| Đọc sai message khi TCP chia nhỏ hoặc gộp dữ liệu | Dùng length-prefix, đọc đủ prefix và payload |
| Client ngắt đột ngột để lại tài nguyên | Dọn socket, session và room trong finally |
| Không xác định được kết quả khi mất kết nối lúc đặt giá | Thông báo kết quả chưa xác định và kiểm tra lịch sử trước khi gửi lại |

## 10. Instructor Feedback

*(Filled in after M1 review.)*
