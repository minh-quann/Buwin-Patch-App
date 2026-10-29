# Kiến trúc Buwin Patch App

Repo giữ năm dự án dưới `apps/`. Các thư mục là mã nguồn thật đã nhập vào Git, không phải submodule và không phụ thuộc vào thư mục Honor cũ khi build. `upstreams.lock.json` ghi URL và commit nhập; LICENSE/NOTICE của từng nguồn được giữ nguyên.

## Bundle chung

`scripts/build.py` biên dịch patch Kotlin sang namespace riêng `app.buwin.bundle.<app>` trong thư mục build. Các namespace runtime trong APK và khóa SharedPreferences giữ nguyên. Helper `app.morphe.util` cũng được cô lập theo app.

Các extension nằm trong `extensions/<app>/<payload>.mpe` của một MPP. Vì vậy Facebook và TikTok có thể dùng các phiên bản shared runtime khác nhau mà không đè entry `shared.mpe` của nhau. Patcher chỉ nạp closure phụ thuộc của app được chọn. Một bộ classes JVM và một `classes.dex` của patch được dựng cùng nguồn; không ghép bytecode patch từ các MPP tải sẵn.

TikTok còn một helper không dùng được viết cho API patcher cũ; generator bỏ helper đó và bộ sinh catalog upstream khỏi bản compile. Overload thêm smali được chuyển sang API có chỉ số chèn rõ ràng. Các chế độ tràn viền/nền đen, thông số kính và hook video của TikTok/Facebook giữ cách xử lý riêng.

## Core màu icon chung

`shared/glass-core` có hai chính sách. TikTok giữ nguyên `AdaptiveGlassIcon` và payload đã dùng ở commit 431e297. Facebook/Messenger dùng `RegularGlassAppearance`: một quyết định sáng/tối, một animation và một probe cho cả thanh, không tạo sampler/layer ẩn theo từng icon. Probe lấy trung bình 15 điểm trên vùng rộng đã blur, đọc duy nhất 1 pixel kết quả sau mỗi 240 ms. Ngưỡng 0.12/0.30 và thời gian xác nhận 220 ms chống đổi màu qua lại. Đây là chính sách thích nghi của Buwin, không phải thuật toán nội bộ của Apple.

Khi kéo viên thuốc, probe và animation màu dừng; sau khi nhả chờ 700 ms cho spring gốc ổn định. Kết quả GPU đang chờ lúc bắt đầu kéo bị bỏ qua. Icon và tint bên trong cùng viên kính nội suy theo một progress 250 ms; màu icon đọc trong graphics layer và tint đọc ở draw phase, không recompose cả hàng icon mỗi frame. Khúc xạ, blur nền/video, gesture, kích thước và các tham số spring của component gốc được giữ nguyên. Chỉ có callback màu bề mặt mới trong component; không thêm nền bọc bên ngoài thanh kính.

Phần đọc/capture glyph được giới hạn khoảng 160 ms khi trạng thái không đổi và bỏ qua khi đang kéo; đổi selected tab cho phép làm mới ngay sau thao tác.

Accent được truyền từ adapter app: TikTok giữ màu custom/wallpaper cho icon active; Facebook giữ accent preset/Material You đã bật. Không chọn accent thì dùng màu tự động. Nút tạo nhiều màu của TikTok giữ artwork riêng và inverse pass. Badge và chữ native không đi qua bộ lọc màu icon. Digest bundle bao gồm nguồn core chung.

## Giao diện kính chung

`GlassThemeSettings` trong core chung cung cấp lựa chọn Tự động theo nền / Sáng / Tối, dialog native và lưu cấu hình theo từng app. Facebook đặt trong Appearance, Messenger đặt dưới Liquid Glass trong Controls → Navigation. Mặc định giữ thích nghi luminance đã có. Chế độ cố định dừng probe/readback và đồng bộ màu icon, tint, shadow/reflection theo cùng trạng thái; không đổi theme toàn ứng dụng. Chế độ được áp dụng khi quay lại app, không đòi khởi động lại. Khởi tạo màu theo lựa chọn đã lưu để tránh lóe palette ngược ở frame đầu. File cấu hình core độc lập với định dạng export/import settings cũ của từng app. TikTok giữ nguyên payload trong bundle này.

## Messenger

- Không tạo launcher alias/icon settings riêng. Mở Buwin từ Menu bên trong Messenger hoặc shortcut khi nhấn giữ icon Messenger.
- Có patch `Buwin Liquid Glass`, được đưa vào lựa chọn mặc định. Công tắc runtime `Liquid Glass` bắt đầu tắt, trong Buwin settings > Controls > Navigation.
- Dựa trên renderer Facebook nhưng là bản thích nghi độc lập trong module Messenger; dùng chung core màu icon, không dùng chung chính sách viewport.
- Trên APK Messenger 584.1 thật, ImageView có thể chỉ là hit target: `ComponentHost` giữ glyph trong sparse mount store, bọc bằng image drawable có matrix riêng. Adapter đọc một tầng mount store → array/list → mount content, ghép bounds với slot và lấy `getCurrent()` để snapshot glyph gốc; không dùng tên class/field bị obfuscate. Chỉ nhận drawable callback đúng host, bỏ background, label và mount đã tháo.
- Lấy mask glyph trước khi tint, kể cả drawable đang alpha 0 hoặc ImageView tự vẽ mà không trả drawable. Không cache ảnh trống, không đổi thứ tự slot khi một icon chưa sẵn sàng, giữ icon cũ trong lúc đợi artwork mới. Khôi phục toàn bộ alpha/background/foreground sau khi lấy ảnh. Log chỉ ghi số lượng glyph/mount để phân biệt lỗi nguồn artwork với lỗi renderer.
- Snapshot glyph Messenger ưu tiên `ConstantState.newDrawable().mutate()` để không đổi drawable đang mounted. Với glyph không clone được, callback tạm ngắt trong snapshot đồng bộ trên UI thread, rồi bounds/alpha/callback được khôi phục kể cả khi vẽ lỗi. Remount có pixel giống ảnh cũ giữ nguyên bitmap và danh sách Compose; ảnh trùng mới tạo được giải phóng. Ảnh native thực sự đổi vẫn cập nhật. Kiểm thử host xác nhận remount giống nhau không thay texture/list, thay một glyph không dựng lại outline độc lập. Mã spring/gesture và payload Facebook/TikTok giữ nguyên trong lượt tối ưu này. Chưa xác nhận độ mượt bản mới trên điện thoại đã cài lại.
- Glyph native Messenger đang dùng dạng đặc. Hàng bốn tab 584.1 dùng outline vẽ riêng cho Chats/People/Notifications, không khoét bitmap đặc. Outline dùng cùng kích thước bitmap, aspect ratio và bounding box alpha với glyph đặc, không ép bitmap về hình vuông hoặc giữ padding riêng của bộ path 24×24. Cache theo slot/kích thước/vùng nét; không vẽ lại mỗi frame. Kiểm thử trước sửa tái hiện fixture glyph 40×64 tạo outline 64×64; kiểm thử mới đối chiếu canvas, vùng nét và tâm ở ba tỉ lệ (cho phép sai số biên anti-aliasing 1 pixel). Cơ chế cả hàng glyph đặc bên dưới kính và mức phóng đại gốc được giữ nguyên: icon kính đi ngang qua vẫn đặc lên. Bố cục khác giữ glyph native để tránh gán nhầm biểu tượng. Lớp thường dùng outline, lớp active nằm trong lens dùng mask đặc gốc. Nét đã mảnh như Menu giữ nguyên; bitmap active không bị sửa.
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
