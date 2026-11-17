# Gavel — React Client

Giao diện đấu giá cho User/Admin. REST phục vụ đăng nhập và quản lý; WebSocket kết nối Gateway để đặt giá và nhận cập nhật.

## Chạy cùng Docker

Từ repo root, cấu hình `.env` và MySQL trên máy:

```bash
docker compose up --build -d --wait
```

Mở http://localhost:5173, hoặc double-click `start-auction.cmd` trên Windows. Nginx chuyển `/api` và `/ws` tới backend.

## Chạy native

Khởi động backend trước, rồi từ `client/`:

```bash
npm ci
npm run dev
```

Yêu cầu Node.js 22.12 trở lên. Nếu backend khác địa chỉ mặc định, đặt `BACKEND_URL` trong `client/.env.local` theo `.env.example`.

## Chức năng

- Đăng ký, đăng nhập; xem phiên, đặt giá, lịch sử, kho vật phẩm và thông báo.
- Admin quản lý vật phẩm/ảnh và phiên; bắt đầu, pause/resume/cancel; gửi thông báo.
- Mỗi tab có một WebSocket, qua Gateway thành một TCP session. Luồng chính: AUTH → JOIN → PLACE_BID → nhận event.

Khi mất kết nối, tải lại trang để tham gia lại. Nếu đặt giá bị timeout, kiểm tra lịch sử trước khi gửi lại. Backend là nơi xác nhận kết quả; bộ đếm thời gian chỉ phục vụ hiển thị.

Upload ảnh cần backend được cấu hình Cloudinary. Bỏ ảnh khỏi form không tự xóa asset đã upload.

## Kiểm tra

```bash
npm test
npm run build
```

Các lệnh này kiểm tra frontend; kiểm thử toàn hệ thống xem [docs/testing-guide.md](../docs/testing-guide.md).
