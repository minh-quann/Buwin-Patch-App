# Buwin Patch App

Một repo và một bundle Morphe cho TikTok, Facebook, Instagram, Messenger và Telegram. Chỉ làm việc/commit local; chưa tạo fork trên tài khoản GitHub hoặc push.

| App | Nguồn | Phiên bản mục tiêu |
|---|---|---|
| TikTok | HushFeed + burn-in và Liquid Glass Buwin | 47.7.3 |
| Facebook | Buwin hiện có | 584.0.0.51.56 |
| Instagram | SysAdminDoc/HushGram | 453.0.0.55.79 |
| Messenger | SysAdminDoc/HushMessenger | 584.1.0.61.98 |
| Telegram | SysAdminDoc/HushTelegram | 13.1.1 Play / 13.1.0 telegram.org |

Renderer Instagram dùng cùng Compose/Kyant với Facebook; Feed có Thu nhỏ (mặc định), Ẩn khi cuộn và Giữ nguyên. Xem `docs/instagram-liquid-glass.md`. TikTok dùng fill của HushFeed và thanh Buwin Liquid Glass nền đen. Xem [cách nhập bản cập nhật HushFeed](docs/tiktok-upstream.md). Settings ba app mới mang tên Buwin. Messenger có Liquid Glass riêng: thanh nổi, nội dung phía sau, hàng tab native bị ẩn toàn bộ để nền của nó không bọc kính.

## Build local

Cần JDK 21, Android SDK API 37/build-tools 37.0.0, Morphe Desktop có API patcher 2.0.1 và các thư viện Kotlin/Compose đã cache. Builder không yêu cầu đăng nhập GitHub.

```sh
python3 scripts/build.py
```

Kết quả: `build/Buwin-Patch-App-0.1.1-local.mpp`. Thêm vào Morphe bằng nguồn Local rồi chọn APK đúng app. Bundle gồm 495 patch công khai, mỗi app giữ giới hạn package/version riêng.

Không push, không cần tạo origin khi tài khoản còn khóa. Sau này có thể tạo repo trống, thêm origin và push nhánh main; các commit local được giữ. Các remote upstream chỉ dùng để lấy thay đổi nguồn, không dùng làm nơi push dự án Buwin.

## Kiểm tra

```sh
python3 apps/messenger/scripts/test-local-glass.py
javac -cp "$HOME/.local/share/morphe-desktop/morphe-desktop.jar" -d build/check scripts/CheckBundle.java
java -cp "build/check:$HOME/.local/share/morphe-desktop/morphe-desktop.jar" CheckBundle build/Buwin-Patch-App-0.1.1-local.mpp
```

Xem `docs/architecture.md` để biết cách cô lập patch và cách Messenger xử lý kính. `upstreams.lock.json` ghi chính xác các commit nhập. Mỗi app giữ LICENSE và NOTICE riêng; thông tin nguồn cũng có trong MPP.

Các kiểm tra JVM và patch APK không thay cho việc kiểm tra màn hình trên điện thoại. Không tự gỡ/cài lại Messenger đang dùng để tránh thay đổi dữ liệu đăng nhập.

## Buwin Keyboard trong MPP chung

```sh
python3 scripts/bundle-keyboard.py
```

Lệnh dùng MPP năm app gốc tại `build/Buwin-Patch-App-base-0.1.1-local.mpp`
hoặc file truyền qua `--base`, rồi cập nhật file
`dist/Buwin-Patch-App-0.1.1-local.mpp` mà Morphe đang trỏ tới.
Trên trang chính Buwin Keyboard, thẻ **Liquid Glass** tích hợp trực tiếp cài đặt kính.
Khi bật, mục này mở rộng hiển thị xem thử trực quan thời gian thực (hiệu ứng khúc xạ, tán sắc và làm mờ Kyant0)
cùng các thanh kéo tùy chỉnh và điều khiển nền trực tiếp.
Nền trực tiếp cần Android 14 trở lên và người dùng chọn **Một ứng dụng**
trong hộp thoại chia sẻ của hệ thống.
