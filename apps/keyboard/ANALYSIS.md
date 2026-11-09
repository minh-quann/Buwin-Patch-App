# Kiểm tra APK bàn phím — 31/10/2026

## APK và thiết bị

- Thiết bị ADB: HONOR WKL-AN20, kết nối wireless debugging.
- File điện thoại: `/sdcard/Download/备用液态玻璃输入法_V3.3.0_V3 (1).APK`.
- Bản sao: `original/liquid-glass-3.3.0.apk`, 175983806 byte.
- SHA-256: `f0271552c359cdf04bfac303d9d31580c80a08c03bebf6e7b5c5647de1b1647c`.
- Package: `com.monet.inputmethod.hyper`; versionName `3.3.0`; versionCode `999999`.
- Android minSdk 24, targetSdk 34; native libraries arm64-v8a.
- Dựa trên Tencent WeType, service `com.tencent.wetype.plugin.hld.WxHldService`.
- Có bản cùng package và phiên bản đã cài trên điện thoại. Chưa so hash APK đã cài với file Download.
- Bàn phím mặc định lúc kiểm tra: `dev.jason.com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME`.
- Không cài/gỡ app, đổi bàn phím hoặc sửa dữ liệu điện thoại trong đợt kiểm tra này.

## Lớp mod và giao diện

- APK đã tích hợp NPatch, module `assets/npatch/modules/com.xposed.wetypehook.apk`.
- NPatch config: useManager false, newPackage `com.monet.inputmethod.hyper`, appComponentFactory gốc AndroidX.
- Module `com.xposed.wetypehook.MainHook` chứa hook window blur, keyboard selfdraw và candidate view. Đây là bằng chứng lớp mod can thiệp hiển thị; chưa kiểm tra trực quan hiệu ứng trên điện thoại.
- 815 mục string Android có chữ Hán, được lập danh mục trong `analysis/translation-inventory.csv`. Con số này không phải tổng toàn bộ chữ trong app.
- Bốn bundle Hermes: feedback.hbc, general.hbc, platform.hbc, setup.hbc. Màn hình cài đặt dùng React Native; dịch XML đơn thuần sẽ thiếu phần này.
- 36 JSON bố cục bàn phím trong `assets/keyboard/output`.

## Điểm nối cho tiếng Việt cần thử nghiệm

- `com.tencent.wetype.plugin.hld.view.o`: wrapper InputConnection, có commitText, setComposingText, deleteSurroundingText.
- `WxHldService`: quản lý vòng đời phiên nhập và thay đổi con trỏ. Cần quản lý trạng thái Telex tại đây hoặc đường nhập thích hợp, không chỉ thay chuỗi commitText.
- `com.tencent.wxhld.WxhldApi`: JNI process_input, select_candidate, candidate_get_n, set_keyboard_layout.
- `com.tencent.wetype.plugin.hld.engine.b`: gọi native engine/candidate.
- `com.tencent.wxhld.info.DisplayCandidates`: text, id, dict_kind; cần xác minh hợp đồng ứng viên trước khi thay engine.
- Native engine nằm trong libwxhld.so và JNI tương ứng. Chưa tìm thấy tài nguyên có tên Telex/Vietnamese trong danh mục APK; chưa thể kết luận khả năng ẩn trong native code.

## Hướng thực hiện đề xuất

1. Thử rebuild và ký một bản kiểm chứng để xác minh NPatch cùng module vẫn hoạt động sau đóng gói; không ghi đè bản đang dùng trước khi kiểm chứng.
2. Việt hóa XML, nội dung JSON và bundle Hermes bằng công cụ hiểu định dạng; không thay byte UTF-8 tùy tiện trong HBC.
3. Thêm chế độ VI/EN và bộ xử lý Telex có trạng thái: dấu thanh, âm đệm, aa/aw/ee/oo/ow/uw/dd, hoàn tác dấu, xóa, di chuyển con trỏ, kết thúc phiên nhập.
4. Tích hợp từ điển tiếng Việt có giấy phép phù hợp và xếp hạng gợi ý cục bộ; nối vào thanh ứng viên và xử lý chọn từ. Gợi ý từ kế tiếp cần dữ liệu/ngữ cảnh riêng.
5. Đóng gói thành patch Morphe có ràng buộc package/phiên bản, kiểm tra fingerprint và điều kiện NPatch; kiểm chứng trên chính APK này.
6. Kiểm thử bàn phím trong nhiều ô nhập, mật khẩu, emoji, viết hoa, xoay màn hình và khởi động lại. Chỉ báo hoàn tất khi thực sự có APK/bundle và kết quả kiểm thử.

## Công cụ và giới hạn

- Apktool 3.0.3 giải mã resource thành công.
- JADX 1.5.6 đã xuất Java tham khảo: app báo 170 lỗi decompile, module báo 82 lỗi. Đây không phải source có thể build lại; những phương thức liên quan cần đối chiếu smali khi vá.
- Công cụ tải từ release chính thức iBotPeaches/Apktool và skylot/jadx.
- Chưa tạo patch, bản dịch hoàn chỉnh, bộ gõ hoặc APK đã ký.
- Lịch sử Codex truy cập được chỉ có chat hiện tại và chat kiểm tra tấm nền; chưa truy xuất được các phiên vá Linux trước đây.

## Tài liệu đã tham khảo

- https://github.com/SysAdminDoc/Hushfacebook — cấu trúc patches/extensions, bundle nguồn cho Morphe.
- https://github.com/MorpheApp/morphe-patcher/blob/main/docs/2_patches_intro.md — resource/bytecode/raw resource patch.
- https://github.com/MorpheApp/morphe-patcher/blob/main/docs/2_2_patch_anatomy.md — extension DEX cho mã bổ sung.

Đây là báo cáo khảo sát ban đầu, chưa phải xác nhận các điểm nối đề xuất đã hoạt động.
