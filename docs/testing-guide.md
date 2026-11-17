# Testing Guide & Test Evidence

## Part 1 — How to Test

### 1.1 Kiểm tra hệ thống Docker

Từ repo root, cấu hình `.env` và MySQL theo [README](../README.md#5-quick-start), sau đó:

```powershell
docker compose up --build -d --wait
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/docker-smoke.ps1
```

Script kiểm tra React/Nginx, REST proxy, TCP PING/PONG và WebSocket → Gateway → TCP. TCP dùng length-prefix; không gửi JSON thuần bằng telnet hoặc netcat.

### 1.2 Kiểm thử tự động

Chạy từ repo root; yêu cầu Java 21 và Maven:

```powershell
mvn -pl server -am "-Dtest=TcpAuthenticationTest,TcpHeartbeatTest,GatewayHeartbeatTest,PlaceBidPersistenceTest,AuctionSchedulingTest,AuthApiSecurityTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

Các test database trên dùng H2, không thay đổi dữ liệu MySQL đang chạy. Kiểm tra frontend từ `client/`:

```powershell
npm ci
npm test
npm run build
```

### 1.3 Kiểm tra trực tiếp

| Tình huống | Kết quả cần quan sát |
|------------|---------------------|
| Hai người cùng theo dõi một phiên và đặt giá | Giá hợp lệ được lưu; các thành viên room nhận cập nhật |
| Đóng tab/ngắt client | Session và room được dọn; client khác vẫn sử dụng được |
| Frame sai độ dài hoặc JSON lỗi | Đóng kết nối đó; server tiếp tục phục vụ |
| Không trả PONG sau PING của server | Read timeout và dọn kết nối |
| Phiên ACTIVE hết giờ | Scheduler chuyển ENDED và cập nhật kết quả |

## Part 2 — Our Test Evidence

Báo cáo Surefire đang có trong workspace ghi nhận các kết quả dưới đây. Không chạy lại test trong lần rút gọn tài liệu này.

| Test | Nội dung chính | Kết quả |
|------|----------------|---------|
| `TcpAuthenticationTest` | AUTH, phân quyền, đăng ký/xóa session | 7 đạt |
| `TcpHeartbeatTest` | PING/PONG, timeout, cleanup và Gateway thật | 7 đạt |
| `GatewayHeartbeatTest` | Trả PONG và kiểm tra message heartbeat | 2 đạt |
| `PlaceBidPersistenceTest` | Bid đồng thời, retry, transaction và event sau commit | 13 đạt |
| `AuctionSchedulingTest` | Scheduler đóng phiên hết hạn | 1 đạt |
| `AuthApiSecurityTest` | Đăng ký/đăng nhập và quyền truy cập REST | 2 đạt |

Các báo cáo trên có 0 failures, 0 errors. Báo cáo đầy đủ nằm trong `server/target/surefire-reports/` và `gateway/target/surefire-reports/`, được tạo lại khi chạy Maven.

Chưa có bằng chứng tải nhiều client hoặc toàn bộ luồng đấu giá trên nhiều trình duyệt trong tài liệu này. Khi thực hiện, lưu output/ảnh thực tế tại `docs/asset/`; không coi test H2 là bằng chứng tải MySQL.
