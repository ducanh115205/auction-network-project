# AI Usage Log

> **Mandatory** — see [`INSTRUCTION.md` §7](../INSTRUCTION.md#7-ai-usage-policy).
> Record the AI interactions that **mattered** — ones that produced or shaped design, code, tests or documentation
> that ended up in this repository. A few lines each is enough; you do not need to log every prompt.
>
> Write entries **as you go** (right after the session). The AI assistant configuration in this repo asks your
> assistant to remind you and to suggest a draft entry — but the "what we kept / verified" column must be yours.

---

## Log theo module

| # | Date | Member | Tool / model | Task — what you asked | What AI produced | What you kept, changed or rejected — and how you verified it | Files |
|:-:|------|--------|--------------|-----------------------|------------------|---------------------------------------------------------------|-------|
| 1 | 2026-10-29 | Nguyễn Hữu Khánh Duy | Codex | **Hạ tầng và networking:** xây dựng khung server, cấu hình Docker, biến môi trường và TCP walking skeleton | Khung Spring server, Docker Compose, cấu hình host/port từ môi trường và tài liệu protocol ban đầu | Kiểm tra thủ công | `server/`, `docker-compose.yml`, `.env.example`, `docs/architecture.md`, `docs/protocol-design.md` |
| 2 | 2026-11-03 | Nguyễn Hữu Khánh Duy | Codex | **Authentication và phân quyền:** chuẩn hóa URL auth, lấy user hiện tại từ JWT và bảo vệ API theo role | Chuẩn hóa `/auth/login`, `/auth/register`, `/me/**`, `/admin/**`; tích hợp `SecurityContextCurrentUserProvider`; cập nhật rule Spring Security và method security | Đã kiểm thử các API liên quan qua Postman | `server/src/main/java/com/javaweb/controller/publicController.java`, `server/src/main/java/com/javaweb/config/WebSecurityConfig.java`, `server/src/main/java/com/javaweb/security/`, `server/src/main/java/com/javaweb/service/impl/UserServiceImpl.java`, `server/src/test/java/com/javaweb/security/`, `server/src/test/java/com/javaweb/service/UserServiceImplTest.java` |
| 3 | 2026-11-03 | Nguyễn Hữu Khánh Duy | Codex | **Item và inventory:** tạo item kèm quantity/ảnh và lấy kho đồ của user hiện tại | Tạo `ItemRequest`, `ItemService`, `ItemServiceImpl`, `ItemController`; lưu `ItemImage` bằng JPA cascade; owner lấy từ JWT; chuyển `getItem()` về đúng item module; thêm unit test và cập nhật protocol | Đã kiểm thử các API liên quan qua Postman | `server/src/main/java/com/javaweb/entity/Item.java`, `server/src/main/java/com/javaweb/entity/ItemImage.java`, `server/src/main/java/com/javaweb/model/request/ItemRequest.java`, `server/src/main/java/com/javaweb/model/response/ItemResponse.java`, `server/src/main/java/com/javaweb/repository/ItemRepository.java`, `server/src/main/java/com/javaweb/service/ItemService.java`, `server/src/main/java/com/javaweb/service/impl/ItemServiceImpl.java`, `server/src/main/java/com/javaweb/controller/ItemController.java`, `server/src/test/java/com/javaweb/service/ItemServiceImplTest.java`, `docs/protocol-design.md` |
| 4 | 2026-11-02–2026-11-03 | Nguyễn Hữu Khánh Duy | Codex | **Notification:** xem thông báo của user và cho admin gửi thông báo riêng hoặc toàn hệ thống | Tạo request/response DTO, repository query, service và controller; `createNotification` trả chuỗi thành công; bảo vệ POST `/notifications` bằng `@PreAuthorize`; thêm unit test và cập nhật protocol | Đã kiểm thử các API liên quan qua Postman | `server/src/main/java/com/javaweb/entity/Notification.java`, `server/src/main/java/com/javaweb/model/request/NotificationRequest.java`, `server/src/main/java/com/javaweb/model/response/NotificationResponse.java`, `server/src/main/java/com/javaweb/repository/NotificationRepository.java`, `server/src/main/java/com/javaweb/service/NotificationService.java`, `server/src/main/java/com/javaweb/service/impl/NotificationServiceImpl.java`, `server/src/main/java/com/javaweb/controller/NotificationController.java`, `server/src/test/java/com/javaweb/service/NotificationServiceImplTest.java`, `docs/protocol-design.md` |
| 5 | 2026-11-07 | Nguyễn Hữu Khánh Duy | Codex | **User method — login, register và API `/me` (trừ `/me/notifications` đã ghi ở mục 4):** xử lý đăng nhập/đăng ký và lấy dữ liệu bids, inventory của user hiện tại | Tạo/cập nhật request DTO cho login/register và response DTO cho bids/inventory; triển khai logic trong user/auction service và các repository cần thiết; kết nối API trong controller; lấy user hiện tại từ JWT và cấu hình xác thực/phân quyền | Giữ các API login, register, `/me/bids` và `/me/inventory`; đã kiểm thử các request tương ứng qua Postman | `server/src/main/java/com/javaweb/controller/publicController.java`, `server/src/main/java/com/javaweb/controller/AuctionController.java`, `server/src/main/java/com/javaweb/config/WebSecurityConfig.java`, `server/src/main/java/com/javaweb/security/JwtProvider.java`, `server/src/main/java/com/javaweb/security/SecurityContextCurrentUserProvider.java`, `server/src/main/java/com/javaweb/model/request/UserLoginRequest.java`, `server/src/main/java/com/javaweb/model/request/UserRequest.java`, `server/src/main/java/com/javaweb/model/response/BidResponse.java`, `server/src/main/java/com/javaweb/model/response/ItemResponse.java`, `server/src/main/java/com/javaweb/service/UserService.java`, `server/src/main/java/com/javaweb/service/impl/UserServiceImpl.java`, `server/src/main/java/com/javaweb/service/AuctionService.java`, `server/src/main/java/com/javaweb/service/impl/AuctionServiceImpl.java`, `server/src/main/java/com/javaweb/repository/UserRepository.java`, `server/src/main/java/com/javaweb/repository/BidRepository.java`, `server/src/main/java/com/javaweb/repository/ItemRepository.java`, `server/src/test/java/com/javaweb/service/UserServiceImplTest.java`, `server/src/test/java/com/javaweb/service/AuctionServiceImplTest.java`, `docs/protocol-design.md` |
| 6 | 2026-11-07 | Nguyễn Hữu Khánh Duy | Codex | **Auction API:** xem danh sách/chi tiết phiên đấu giá; admin tạo phiên và gửi lệnh điều khiển phiên đấu giá | Tạo request/response DTO cho phiên đấu giá và lệnh điều khiển; triển khai xử lý trong `AuctionService`/`AuctionServiceImpl`, kết nối các endpoint trong `AuctionController`, kiểm tra dữ liệu đầu vào và giới hạn API tạo/điều khiển cho admin; cập nhật protocol và unit test service | Đã kiểm thử các API liên quan qua Postman | `server/src/main/java/com/javaweb/controller/AuctionController.java`, `server/src/main/java/com/javaweb/model/request/AuctionRequest.java`, `server/src/main/java/com/javaweb/model/request/AuctionCmdRequest.java`, `server/src/main/java/com/javaweb/model/response/AuctionResponse.java`, `server/src/main/java/com/javaweb/entity/Auction.java`, `server/src/main/java/com/javaweb/enums/AuctionCommand.java`, `server/src/main/java/com/javaweb/enums/AuctionStatus.java`, `server/src/main/java/com/javaweb/service/AuctionService.java`, `server/src/main/java/com/javaweb/service/impl/AuctionServiceImpl.java`, `server/src/main/java/com/javaweb/repository/AuctionRepository.java`, `server/src/test/java/com/javaweb/service/AuctionServiceImplTest.java`, `docs/protocol-design.md` |

---

## Notable Interactions

Describe **2–5 interactions that shaped the project** (a design decision, a hard bug, a rejected suggestion).
These are likely oral-defense topics.

### N1. Item ownership và lưu ảnh

- **Member / date / tool:** Nguyễn Hữu Khánh Duy / 2026-11-03 / Codex
- **Prompt (key excerpt):** Tạo DTO, service và controller cho item; lưu ảnh; method tạo trả về chuỗi.
- **What the AI suggested:** Không nhận `ownerId` từ request; lấy user từ JWT. Gắn hai chiều `Item`–`ItemImage` và lưu ảnh qua `CascadeType.ALL`.
- **What we decided and why:** Đã kiểm thử các API liên quan qua Postman.
- **What the AI got wrong or missed (if anything):** Ban đầu đặt `getItem()` trong `UserService`; sau khi sinh viên phản biện, method và test được chuyển sang `ItemService`.

### N2. Quy ước URL và phân quyền notification

- **Member / date / tool:** Nguyễn Hữu Khánh Duy / 2026-11-03 / Codex
- **Prompt (key excerpt):** Chuẩn hóa tên API, không dùng prefix `/api`, và chỉ cho admin tạo thông báo.
- **What the AI suggested:** Dùng `/auth/**`, `/me/**`, `/admin/**`; với POST `/notifications` thì bảo vệ trực tiếp bằng `@PreAuthorize("hasRole('ADMIN')")`.
- **What we decided and why:** Đã kiểm thử các API liên quan qua Postman.
- **What the AI got wrong or missed (if anything):** Gợi ý ban đầu giả định có prefix `/api`; sinh viên chọn bỏ prefix và yêu cầu đồng bộ lại URL/security.
