# Kiến trúc Buwin Patch App

Repo giữ năm dự án dưới `apps/`. Các thư mục là mã nguồn thật đã nhập vào Git, không phải submodule và không phụ thuộc vào thư mục Honor cũ khi build. `upstreams.lock.json` ghi URL và commit nhập; LICENSE/NOTICE của từng nguồn được giữ nguyên.

## Bundle chung

`scripts/build.py` biên dịch patch Kotlin sang namespace riêng `app.buwin.bundle.<app>` trong thư mục build. Các namespace runtime trong APK và khóa SharedPreferences giữ nguyên. Helper `app.morphe.util` cũng được cô lập theo app.

Các extension nằm trong `extensions/<app>/<payload>.mpe` của một MPP. Vì vậy Facebook và TikTok có thể dùng các phiên bản shared runtime khác nhau mà không đè entry `shared.mpe` của nhau. Patcher chỉ nạp closure phụ thuộc của app được chọn. Một bộ classes JVM và một `classes.dex` của patch được dựng cùng nguồn; không ghép bytecode patch từ các MPP tải sẵn.

TikTok còn một helper không dùng được viết cho API patcher cũ; generator bỏ helper đó và bộ sinh catalog upstream khỏi bản compile. Overload thêm smali được chuyển sang API có chỉ số chèn rõ ràng. Renderer, chế độ tràn viền/nền đen, thông số kính và hook video của TikTok/Facebook giữ nguyên nguồn đã nhập.

## Messenger

- Không tạo launcher alias/icon settings riêng. Mở Buwin từ Menu bên trong Messenger hoặc shortcut khi nhấn giữ icon Messenger.
- Có patch `Buwin Liquid Glass`, được đưa vào lựa chọn mặc định. Công tắc runtime `Liquid Glass` bắt đầu tắt, trong Buwin settings > Controls > Navigation.
- Dựa trên renderer Facebook nhưng là bản thích nghi độc lập trong module Messenger. Chưa có `glass-core` chung.
- Chỉ nhận diện hàng Litho ở đáy có 2–7 ImageView tab có thao tác và trạng thái chọn, nằm cuối LinearLayout dọc. Hình dạng này được quan sát trên Messenger 585 đang cài; bản APK 584.1 có kiểm tra patch riêng. Các bố cục không nhận diện được được giữ nguyên.
- Toàn hàng Litho gốc có alpha 0. Kính được gắn vào overlay của container cha, tránh kéo nền mounted drawable của Litho vào vùng xung quanh viên thuốc. Danh sách tab, listener và accessibility gốc được giữ.
- Content sibling mở rộng phía sau kính bằng base height/margin riêng. Với child có weight và height 0, phải cấp base height bằng phần dự trữ để LinearLayout đo đúng. Scroll padding không cộng dồn và được khôi phục khi tắt.
- TextureView giữ đường vẽ GPU; SurfaceView dùng PixelCopy bất đồng bộ, chỉ một request cho mỗi producer đang hoạt động và không ép thumbnail kích thước thấp. TextView và nội dung Litho an toàn được ghi lại bằng cách vẽ native. Không scale Activity hoặc các player.
- Chỉ capsule nhận thao tác đổi tab; vùng trong suốt ngoài capsule chuyển thao tác về content native. Sheet nằm phía trên vẫn giữ quyền nhận touch.
- Pause Activity, detach hoặc tắt công tắc sẽ tháo host, khôi phục alpha/chiều cao/margin/padding và callback touch.

## Instagram và Telegram

Mục cài đặt đổi thành Buwin; package, khóa cấu hình và thông tin ghi nhận nguồn giữ nguyên. Chưa thay renderer Instagram hoặc thêm kính Telegram ở lượt này.

Một lỗi hợp đồng upstream của Telegram được sửa: `ProxyPromotions.isSponsoredProxyDialog` phải public static, đúng như patch kiểm tra và viết lại. Bản build D8 giữ quyền truy cập Java thật nên package-private làm patch mặc định dừng.

Instagram yêu cầu build identity trong manifest. Bundle Buwin ghi các digest nguồn, catalog và công cụ local theo schema hg1 mà runtime này hiểu. Đây là định danh build local của Buwin, không phải chứng nhận phát hành HushGram. Chi tiết nằm trong `buwin/canonical-inputs.json` của MPP.
