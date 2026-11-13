# Buwin Patch App

Monorepo tổng hợp một bundle Morphe (`.mpp`) duy nhất cho **TikTok**, **Facebook**, **Instagram**, **Messenger**, **Telegram** và **Buwin Keyboard**. Mỗi ứng dụng giữ ranh giới package/version, namespace và runtime riêng nhưng được đóng gói chung để cài đặt thuận tiện qua Morphe.

## Ứng dụng hỗ trợ

| Ứng dụng | Nguồn nền tảng | Phiên bản mục tiêu | Ghi chú |
|---|---|---|---|
| **TikTok** | [SysAdminDoc/HushFeed](https://github.com/SysAdminDoc/HushFeed) | `47.7.3` | Fill của HushFeed + thanh Buwin Liquid Glass nền đen ([chi tiết](docs/tiktok-upstream.md)) |
| **Facebook** | Buwin hiện có | `584.0.0.51.56` | Liquid Glass Compose/Kyant |
| **Instagram** | [SysAdminDoc/HushGram](https://github.com/SysAdminDoc/HushGram) | `453.0.0.55.79` | Dùng chung renderer Compose/Kyant với Facebook ([chi tiết](docs/instagram-liquid-glass.md)) |
| **Messenger** | [SysAdminDoc/HushMessenger](https://github.com/SysAdminDoc/HushMessenger) | `584.1.0.61.98` | Liquid Glass riêng: thanh nổi, nội dung phía sau, ẩn hàng tab native |
| **Telegram** | [SysAdminDoc/HushTelegram](https://github.com/SysAdminDoc/HushTelegram) | `13.1.1` (Play) / `13.1.0` (telegram.org) | Đã sửa quyền truy cập `ProxyPromotions.isSponsoredProxyDialog` |
| **Buwin Keyboard** | Buwin (gộp qua `bundle-keyboard.py`) | — | Tích hợp thẻ **Liquid Glass** (hiệu ứng Kyant0, nền trực tiếp Android 14+) |

### Ghi chú tính năng chính

- **Cài đặt Buwin**: Mục cài đặt trong các ứng dụng mới mang tên **Buwin**.
- **Feed Instagram & Facebook**: Hỗ trợ các chế độ thanh điều hướng **Thu nhỏ** (mặc định), **Ẩn khi cuộn** và **Giữ nguyên**.
- **Messenger**: Hàng tab native bị ẩn toàn bộ để nền không bọc kính; nội dung hiển thị phía sau thanh nổi.
- **Buwin Keyboard**: Trên trang chính, thẻ **Liquid Glass** tích hợp trực tiếp phần cài đặt kính. Khi bật sẽ mở rộng khung xem thử thời gian thực (khúc xạ, tán sắc, làm mờ Kyant0) cùng các thanh kéo tùy chỉnh và điều khiển nền trực tiếp (yêu cầu **Android 14+** và chọn **Một ứng dụng** trong hộp thoại chia sẻ của hệ thống).

## Cấu trúc thư mục

```text
.
├── apps/                  # Mã nguồn patch & extension của từng ứng dụng
│   ├── facebook/
│   ├── instagram/
│   ├── keyboard/
│   ├── messenger/
│   ├── telegram/
│   └── tiktok/
├── shared/                # Thành phần dùng chung (ví dụ: glass-core)
├── scripts/               # Script build, gộp keyboard, kiểm tra bundle & upstream
├── docs/                  # Tài liệu kiến trúc và ghi chú kỹ thuật
├── build/                 # Sản phẩm build trung gian và bundle 5 app
├── dist/                  # Bundle hoàn chỉnh (đã gộp Buwin Keyboard) và checksum
└── upstreams.lock.json    # Ghi nhận URL và commit nguồn upstream đã nhập
```

## Build local

### Yêu cầu môi trường

- **JDK 21**
- **Android SDK** với platform `android-37.0` và `build-tools 37.0.0` (riêng Buwin Keyboard cần thêm `android-34`)
- **Morphe Desktop** (Patcher API `2.0.1`) cùng các thư viện Kotlin/Compose đã cache trong Gradle
- Quá trình build hoạt động hoàn toàn offline/local, không yêu cầu đăng nhập GitHub.

### 1. Build bundle 5 ứng dụng gốc

```sh
python3 scripts/build.py
```

Kết quả xuất ra tại `build/Buwin-Patch-App-0.1.1-local.mpp`. Script hỗ trợ thêm các tùy chọn như `--apps <tên app...>`, `--patches-only`, `--skip-patches`.

### 2. Gộp Buwin Keyboard vào bundle chung

```sh
python3 scripts/bundle-keyboard.py
```

Lệnh này đọc bundle 5 app gốc từ `build/Buwin-Patch-App-base-0.1.1-local.mpp` (hoặc đường dẫn truyền qua `--base`), biên dịch phần mở rộng/patch của Buwin Keyboard rồi xuất ra `dist/Buwin-Patch-App.mpp` kèm file `dist/Buwin-Patch-App.mpp.sha256`.

### Cài đặt vào Morphe

Thêm file `.mpp` kết quả vào **Morphe Desktop** bằng nguồn **Local**, sau đó chọn file APK tương ứng với từng ứng dụng cần patch.

## Kiểm tra & Bảo trì

### Kiểm tra Liquid Glass của Messenger

```sh
python3 apps/messenger/scripts/test-local-glass.py
```

### Xác thực toàn bộ bundle `.mpp`

Kiểm tra khả năng nạp tất cả patch, ranh giới package, tính duy nhất của tên patch, resource extension và `HushGram-Build-Identity`:

```sh
javac -cp "$HOME/.local/share/morphe-desktop/morphe-desktop.jar" -d build/check scripts/CheckBundle.java
java -cp "build/check:$HOME/.local/share/morphe-desktop/morphe-desktop.jar" CheckBundle dist/Buwin-Patch-App.mpp
```

### Kiểm tra cập nhật từ upstream

```sh
python3 scripts/check-upstreams.py
```

> [!NOTE]
> Các bài kiểm tra trên JVM và quá trình patch APK không thay thế cho việc kiểm tra hiển thị thực tế trên điện thoại. Tránh tự ý gỡ hoặc cài đè Messenger đang sử dụng để không làm mất dữ liệu đăng nhập.

## Tài liệu tham khảo & Bản quyền

- Kiến trúc cô lập patch & xử lý giao diện kính: [docs/architecture.md](docs/architecture.md)
- Liquid Glass trên Instagram: [docs/instagram-liquid-glass.md](docs/instagram-liquid-glass.md)
- Quy trình nhập cập nhật HushFeed (TikTok): [docs/tiktok-upstream.md](docs/tiktok-upstream.md)
- Khóa commit nguồn upstream: [upstreams.lock.json](upstreams.lock.json)

Mỗi ứng dụng trong `apps/` đều giữ nguyên `LICENSE` và `NOTICE` của nguồn gốc; thông tin bản quyền cũng được đóng gói bên trong `buwin/licenses/` của file `.mpp`. Các remote upstream chỉ dùng để lấy mã nguồn cập nhật, không dùng để push dự án Buwin.
