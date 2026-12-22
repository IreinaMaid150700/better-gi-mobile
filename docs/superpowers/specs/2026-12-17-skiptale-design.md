# SkipTale — Thiết kế (spec)

**Ngày chốt:** 2026-12-17
**Nguồn gốc:** port rút gọn tính năng "Tự động cốt truyện" (`AutoSkipTrigger`) của BetterGI sang Genshin Impact bản Android.
**Repo:** `E:\project\skiptale` (repo GitHub riêng, tách khỏi BetterGI)

## 1. Mục tiêu

App Android tự động tua hội thoại và chọn lựa chọn trong Genshin Impact mobile. Bản đầu chỉ làm tự động cốt truyện. Bản đầu gửi cho bạn bè test song song trên nhiều máy, nên không yêu cầu root hay Shizuku.

## 2. Sản phẩm

| Mục | Quyết định |
|---|---|
| Tên app | **SkipTale**. Không dùng chữ "Genshin" hay "BetterGI" trong tên app |
| Package | `io.github.ireinamaid150700.skiptale` |
| Nền tảng | Chỉ Android, Kotlin native. Không làm iOS |
| SDK | minSdk 26, compileSdk 36, targetSdk 36 |
| ABI | Chỉ `arm64-v8a` (Genshin Android chỉ chạy 64-bit) |
| Giấy phép | GPL-3.0. Ghi credit BetterGI trong README và màn Giới thiệu |
| Phát hành | APK trên GitHub Releases, do GitHub Actions build khi đẩy tag `v*`. Không lên Play Store |
| Ngôn ngữ UI | Tiếng Việt. Mọi chữ nằm trong `strings.xml` |
| Máy hỗ trợ | Điện thoại cầm ngang, tỉ lệ 16:9 đến 21:9, có tai thỏ. Máy tính bảng để sau |
| Game hỗ trợ | `com.miHoYo.GenshinImpact` (bản quốc tế), `com.miHoYo.Yuanshen` (bản Trung Quốc). Bản bilibili và cloud để sau |
| Quyền mạng | Không xin quyền `INTERNET`. Không dùng SDK báo lỗi hay phân tích của bên thứ ba |

## 3. Kiến trúc

- **Chụp màn hình:** MediaProjection, chạy trong foreground service `mediaProjection`. Mỗi phiên hỏi quyền một lần, lúc bấm Bắt đầu. Từ API 34 dùng `MediaProjectionConfig.createConfigForDefaultDisplay()` để bắt buộc chụp toàn màn hình.
- **Chuẩn hóa khung hình:** VirtualDisplay luôn có **chiều cao 1080**, chiều rộng theo tỉ lệ màn hình ngang. Ảnh mẫu và vùng tìm kiếm (ROI) đều tính trên khung 1080 này. Tọa độ chạm được quy đổi ngược về màn hình thật.
- **Chạm:** `AccessibilityService.dispatchGesture`, mỗi lần một chạm đơn. Phần chạm nằm sau interface `TouchInput`, để sau này thêm Shizuku.
- **Theo dõi app đang mở:** đọc tên gói của cửa sổ đang active (`rootInActiveWindow`) ở mỗi vòng lặp và mỗi khi có sự kiện `TYPE_WINDOW_STATE_CHANGED`. App đang mở không phải Genshin thì tạm dừng. Không dùng tên gói trong sự kiện, vì nút nổi của chính app và thông báo heads-up cũng sinh sự kiện.
- **Nút nổi:** cửa sổ `TYPE_ACCESSIBILITY_OVERLAY` do Accessibility service tạo, nên **không cần quyền hiển thị đè**. Gồm: bật/tắt AutoSkip, bật/tắt "chỉ tua, không chọn", chụp mẫu, đèn trạng thái.
- **Nhận diện:** OpenCV. Logic nằm trong module Kotlin thuần `core`, không phụ thuộc Android. Unit test chạy trên JVM bằng bộ ảnh thật (corpus) thu từ máy người test.
- **Tần suất chụp:** khoảng 100ms một lần khi đang hội thoại hoặc vừa hết hội thoại chưa quá 10 giây. Ngoài ra khoảng 500ms một lần.
- **Chẩn đoán:**
  - Nút "Chụp mẫu" lưu PNG khung hình kèm file thông tin máy.
  - Nút "Xuất log" đóng file zip gồm log, ảnh mẫu và 5 khung hình gần nhất đã vẽ kết quả nhận diện, rồi gửi qua menu chia sẻ.
  - Ảnh luôn được che vùng UID.

## 4. Logic AutoSkip bản đầu

Theo `AutoSkipTrigger.ChatOptionChoose` của BetterGI, bỏ phần OCR.

1. **Đang hội thoại** = tìm thấy ảnh mẫu `talk_indicator` trong vùng `(0, 0, w/3, h/8)`. Bản PC dùng `DisabledUiButton`.
2. **Có lựa chọn** = tìm ảnh mẫu `option_bubble` (nhiều kết quả) và `option_exclamation` trong vùng `(w/2, h/12, w − w/2 − w/6, h − h/12 − 10)`.
3. **Thứ tự chọn:**
   1. Chấm than
   2. Bong bóng có chữ màu cam. Xét dải ảnh bên phải bong bóng; đếm điểm ảnh có RGB trong khoảng (243–255, 195–205, 48–55); tỉ lệ vượt ngưỡng (hiệu chỉnh bằng corpus) là màu cam.
   3. Theo cài đặt: **Đầu** (bong bóng trên cùng), **Cuối** (dưới cùng) hoặc **Không chọn**.
4. **Không chọn** hoặc đang bật "chỉ tua": không chạm vào bất kỳ lựa chọn nào, kể cả chấm than và màu cam. Khi lựa chọn đang hiện thì cũng không chạm để tua.
5. **Đang hội thoại, không có lựa chọn, bật tua nhanh:** chạm vào điểm tua, cách nhau ít nhất 200ms.
6. **Không ở hội thoại:** lấy dải giữa màn hình (1/3 chiều cao) ở ảnh xám, đếm điểm ảnh bằng 0. Tỉ lệ trong khoảng [0.5, 0.98999) thì chạm vào điểm tua, cách nhau ít nhất 1200ms.
7. **Mỗi khung hình chạm tối đa một lần.** Sau khi chạm một lựa chọn thì chờ 800ms mới được chạm lựa chọn tiếp.

**Cài đặt (3 mục AutoSkip và công tắc Che UID):**

| Cài đặt | Giá trị | Mặc định |
|---|---|---|
| Cách chọn | Đầu / Cuối / Không chọn | Đầu |
| Độ trễ trước khi chọn | Lựa chọn phải hiện liên tục đủ lâu mới chạm (ms) | 0 |
| Tua nhanh | Bật / tắt | Bật |
| Che UID | Bật / tắt | Tắt |

**Không làm ở bản đầu:**
- Hẹn hò (hangout), tái phái cử thám hiểm, nhận thưởng ủy thác ngày
- Nộp vật phẩm, tự đóng popup
- Chờ giọng nói (VAD), hình-trong-hình, chạy nền
- OCR và từ khóa tự đặt

## 5. Lộ trình

- **Giai đoạn A – Spike kiêm công cụ thu thập ảnh (v0.1.0-spike):**
  - Kiểm tra chụp màn hình game không bị đen
  - Kiểm tra chạm bằng Accessibility có tác dụng trong game
  - Nút "Chụp mẫu"
  - Ghi log tên package của app đang mở
  - Đủ quy trình cài đặt và xuất log
- **Cổng A:** nghiệm thu spike trên máy người dùng, rồi thu thập ảnh từ bạn bè.
- **Giai đoạn B – Corpus và nhận diện:** cắt ảnh mẫu, hiệu chỉnh các ngưỡng, kiểm thử nhận diện trên corpus.
- **Giai đoạn C – AutoSkip v1 (v0.2.0):** engine, runner, cài đặt, nút nổi hoàn chỉnh.
- **Sau v1:**
  - OCR bằng ML Kit, kèm danh sách tạm dừng nhiều ngôn ngữ sinh từ TextMap
  - Máy tính bảng, bản bilibili và bản cloud
  - Thêm Shizuku làm cách chạm thứ hai

## 6. Nhạc (千音雅集 / AutoMusicGame) — hoãn

- Bản PC theo dõi 6 điểm ảnh trên vạch phán định (y=921 ở 1080p). Kênh B < 220 thì nhấn, từ 220 trở lên thì nhả, giữ tối thiểu 80ms.
- Bắt buộc dùng giao diện nốt 疏影引蝶映梅红.
- Trên mobile:
  - Dùng Shizuku để chạm nhiều ngón độc lập.
  - Theo dõi cao hơn vạch N px để bù độ trễ.
  - Bản đầu chỉ làm một bài.
  - Làm spike đo độ trễ trước khi viết tính năng.

## 7. Rủi ro

- Vi phạm điều khoản miHoYo, có thể bị khóa tài khoản.
- Game chặn chụp màn hình (ra màn hình đen). Giai đoạn A kiểm tra.
- Không có OCR thì nói chuyện với NPC dịch vụ sẽ bị tự chọn. Người dùng bật "chỉ tua" để tránh.
- Game cập nhật giao diện làm ảnh mẫu hỏng. Corpus giúp phát hiện sớm.
- Giao diện mobile có thể không co giãn theo chiều cao giữa các tỉ lệ màn hình. Corpus từ nhiều tỉ lệ ở Giai đoạn B sẽ kiểm chứng.
