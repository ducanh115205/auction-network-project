# Gavel — React client

Giao diện tiếng Việt cho backend Spring Boot hiện có. React + Vite + React Router, dữ liệu thật qua REST; không có dữ liệu mẫu hoặc chế độ giả lập đăng nhập.

## Chạy local

1. Chạy `DemoApplication` trong IntelliJ, HTTP mặc định cổng 8080.
2. Mở Terminal ở `client`:

```powershell
npm.cmd install
npm.cmd run dev
```

Mở http://localhost:5173. Yêu cầu Node 22.12+ (đã khai báo trong package.json).

Vite chuyển `/api/*` tới backend và bỏ tiền tố `/api`. Ví dụ `/api/login` được chuyển thành `/login`, không yêu cầu sửa CORS phía Spring. Đổi backend bằng cách sao chép `.env.example` thành `.env.local` và sửa `BACKEND_URL`, rồi khởi động lại Vite. Không đưa thông tin MySQL hoặc khóa JWT vào frontend.

## Các màn hình

- Đăng ký `/register`, đăng nhập `/login`, đăng xuất.
- User: `/auctions`, `/auctions/:id`, `/me/inventory`, `/me/bids`, `/me/notifications`.
- Admin: `/admin`, `/admin/items/new`, `/admin/auctions/new`, `/admin/notifications/new`.
- Tạo phiên dùng kho của admin, loại các item đã có phiên dựa trên danh sách phiên. Server vẫn là nơi kiểm tra cuối cùng.
- Tạm dừng, tiếp tục, hủy có hộp thoại xác nhận. Hủy bắt buộc nhập lý do.
- Lịch sử bid phân trang phía server; tìm kiếm/lọc phiên dùng snapshot đã tải phía client.

## Giới hạn backend được giữ nguyên

- Trang chi tiết gửi đặt giá qua WebSocket Gateway; cần chạy server kèm module gateway và kiểm tra kết nối trước khi đặt giá.
- Giá và trạng thái phiên nhận qua WebSocket; đồng hồ là hiển thị và frontend không tự kết thúc phiên.
- NotificationResponse không có receiverId/readAt, nên không phân loại riêng/chung hoặc giả lập đánh dấu đã đọc.
- Không có ví, thanh toán, chỉnh tài khoản hoặc thống kê doanh thu. Tải ảnh vật phẩm đã được hỗ trợ qua API Cloudinary dành cho admin.
- AuctionResponse không có cancelReason, nên không hiển thị lý do hủy đã lưu.

## Kiến trúc và điều cần giải thích khi bảo vệ

- `src/api.js`: một nơi gửi request, gắn JWT, xử lý text/JSON, lỗi 401/403/500. Không đưa stack trace backend lên giao diện.
- `src/auth.jsx`: sessionStorage giữ token theo tab, đọc claims để trình bày menu; backend vẫn xác minh chữ ký/quyền. Token hết hạn hoặc HTTP 401 đưa về đăng nhập.
- `src/hooks.js`: AbortController hủy request cũ khi rời trang, tránh dữ liệu cũ ghi đè trang mới.
- `src/lib.js`: parse LocalDateTime theo UTC+7. Backend phải chạy theo giờ Việt Nam hoặc quy ước UTC+7 cho các trường chưa có offset.
- `src/components.jsx`: component dùng chung, modal bằng native dialog để có focus trap/Escape.
- `src/pages/`: auth, người dùng và quản trị. Các thao tác ghi chỉ chạy khi người dùng submit/xác nhận, nút khóa trong lúc gửi.
- Giao diện sáng: thẻ sản phẩm cho danh sách, ảnh + thông tin hai cột cho chi tiết, bảng cho Admin; responsive cho điện thoại. Font Google có fallback system khi offline.

## Tự kiểm chứng

```powershell
npm.cmd test
npm.cmd run build
npm.cmd run preview
```

Preview ở http://localhost:4173, vẫn dùng proxy đến backend. `dist` chỉ là static frontend; khi triển khai ngoài Vite cần reverse proxy `/api` tương đương, không chỉ mở index.html bằng file://.

Checklist để nhóm tự chạy và ghi kết quả thực tế: đăng ký/đăng nhập sai/đúng; reload và hết hạn phiên; User không vào Admin; mở danh sách/chi tiết; lọc rỗng; ảnh lỗi; lịch sử phân trang; tạo vật phẩm; tạo phiên; xác nhận và hủy hộp thoại lệnh; gửi thông báo chung/riêng; backend mất kết nối; màn hình điện thoại.

## Docker client độc lập

```powershell
docker build -t gavel-client .
docker run --rm -p 5173:80 -e BACKEND_URL=http://host.docker.internal:8080 gavel-client
```

Hoặc từ repository root, với backend Compose đã chạy:

```powershell
docker compose run --rm -p 5173:80 -e BACKEND_URL=http://server:8080 client
```

Container Nginx phục vụ SPA và proxy REST. Không kết nối trực tiếp TCP 5000 từ trình duyệt.

## AI disclosure

Nhắc nhóm bổ sung `docs/ai-log.md`: 2026-11-10 — Codex hỗ trợ xây dựng giao diện React, kết nối API hiện có, responsive CSS và test các hàm xử lý token/thời gian/validation; file thuộc `client/`. Sinh viên tự ghi những phần đã đọc, giữ/sửa và kết quả tự kiểm chứng. Không điền thay Contribution.


## Frontend auction flow — 2026-11-12

- Admin: Start action is visible for SCHEDULED only. It confirms the existing fixed endTime,
  refreshes the auction and sends PATCH /admin/auctions/{id}/start without a body.
  Expired schedules are blocked in the UI. Backend must still enforce state transitions atomically.
- Scheduled cards wait for admin rather than suggesting automatic opening.
- BidPanel shows draft amount controls, waiting/paused/expired/cancelled states and server-confirmed results.
  This section describes the earlier frontend before Gateway integration.
- AuctionActivity explicitly shows unavailable history; /me/bids remains the user's real REST history.
- Gateway integration was added later; see the section below.

Manual checks: admin Start/cancel dialog; expired schedules; refresh after start; detail on narrow screen;
draft +/- controls on ACTIVE; ENDED result (with/without winner); real history link; logout.
Add this session to docs/ai-log.md after reviewing the changes and recording your own verification.


## Chọn ảnh từ máy

Trang Tạo vật phẩm gửi từng file qua POST /admin/uploads/images bằng FormData (part file)
và JWT admin; trình duyệt tự tạo Content-Type/boundary. JPG/PNG/WebP <= 5 MiB,
tổng tối đa 20 ảnh bao gồm URL nhập tay. Có xem trước, trạng thái tải, thử lại và bỏ ảnh.
Chặn tạo vật phẩm khi còn ảnh đang tải hoặc lỗi. Khi tạo, chỉ gửi các URL đã upload thành công
cùng URL nhập tay vào images. Bỏ ảnh/hủy form không xóa asset trên Cloudinary.
Test: chọn nhiều ảnh, thử file quá lớn/sai loại, lỗi backend và thử lại, bỏ ảnh đang tải,
tạo vật phẩm rồi kiểm tra kho. Upload thật sẽ tạo asset trên tài khoản Cloudinary.

## Kết nối đấu giá realtime

Chạy `DemoApplication` với Maven module `gateway` trên classpath và frontend như hướng dẫn trên. Vite chuyển `/ws` tới `BACKEND_URL` (mặc định `http://127.0.0.1:8080`). Sau khi đăng nhập, mở chi tiết phiên: trình duyệt mở WebSocket, gửi `AUTH` với JWT, sau đó `JOIN_AUCTION` và dùng snapshot để hiển thị. `PLACE_BID` dùng UUID riêng cho từng request; phản hồi được ghép bằng `requestId`, còn `EVENT` cập nhật giá và trạng thái.

Khi mất kết nối, tải lại trang để tham gia lại; không tự reconnect. Nếu request hết thời gian hoặc mất kết nối khi gửi, kết quả chưa xác định: kiểm tra lịch sử đặt giá trước khi gửi lại. TCP protocol hiện chưa có sequence/version, nên chưa đảm bảo thứ tự giữa snapshot và event đồng thời; cần kiểm thử thêm với server thật. `npm test` chỉ kiểm thử cục bộ, không thay thế kiểm thử toàn hệ thống.
