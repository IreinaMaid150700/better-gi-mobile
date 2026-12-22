# Thiết kế lại UI và nút nổi

Ngày: 2026-12-20. Chốt qua phiên grill-me. Đây là bản thiết kế để thực hiện, ghi đè các phần UI liên quan trong spec 2026-12-17.

## 1. Màn hình chính (MainActivity)

- Chỉ dọc (portrait).
- Menu đáy (`NavigationBar`), 4 mục, mỗi mục gồm icon và nhãn ngắn:
  1. Thiết lập (cài đặt từng bước; nội dung hiện có của `SetupSection`)
  2. AutoSkip (`SettingsSection`; tiêu đề trang giữ "Cài đặt AutoSkip")
  3. Chẩn đoán (`DiagnosticsSection`)
  4. Giới thiệu (`AboutSection`)
  Mặc định mở mục 1.
- Phía trên menu là một cột cuộn dọc, hiển thị nội dung của mục đang chọn; tiêu đề trang cuộn cùng nội dung.
- Control, thứ tự, trạng thái, màu và câu chữ của từng mục theo đặc tả giao diện bản cuối ngày 2026-12-20 (`skiptale-ui-spec.md`, trạng thái S1 đến S10) và kế hoạch kỹ thuật đi kèm. Logic chọn trạng thái: `core/home/HomeState.kt`.

### Nhóm Cài đặt AutoSkip

- "Khi có nhiều lựa chọn": 4 RadioButton
  - Câu đầu tiên → `OptionStrategy.FIRST` (mặc định)
  - Câu cuối cùng → `OptionStrategy.LAST`
  - Ngẫu nhiên → `OptionStrategy.RANDOM` (mới)
  - Không chọn, tôi tự bấm → `OptionStrategy.NONE`
- "Chờ trước khi chọn": Slider 0..5000 ms, bước 100 (giữ), hiện bằng giây ("Không chờ", "1,5 giây").
- "Tua nhanh hội thoại": Switch, mặc định bật (giữ).
- Bỏ nút ⏭ và trạng thái `AppState.tuaOnly`. "Chỉ tua" không còn là mục riêng: người dùng chọn "Không chọn, tôi tự bấm" và bật Tua nhanh.

### Nhóm Chẩn đoán

- Xuất log: nút "Xuất log", lúc chạy là "Đang xuất…", xong thì mở bảng chia sẻ; lỗi báo ngay trên nút.
- Chụp mẫu (chuyển từ nút nổi): chỉ hiện khi đang chia sẻ màn hình, lúc chạy là "Đang chụp…"; xong thì tăng số ảnh và hiện snackbar, lỗi hoặc quá 5 giây không có kết quả thì báo ngay trên nút.

## 2. Nút nổi (bong bóng)

- Một bong bóng tròn, nền trắng, đường kính 56dp, viền 2dp cùng màu icon, chỉ có một icon.
- Icon, màu và nhãn đổi theo `AppState.shownStatus` (điều kiện hiện tại xét trước, rồi mới đến trạng thái runner ghi), icon lấy từ Material, copy các vector cần dùng vào `res/drawable`, không thêm thư viện `material-icons-extended`:

| Trạng thái | Icon Material | Màu icon |
|---|---|---|
| `OFF` | `power_settings_new` | `#5F6368` |
| `NEED_ACCESSIBILITY`, `NEED_CAPTURE` | `error_outline` | `#B3261E` |
| `PAUSED_NOT_GAME` | `pause_circle` | `#8A5100` |
| `IDLE` | `check_circle` | `#1B6E35` |
| `IN_TALK` | `chat` | `#4B53BC` |
| `WAITING_USER_OPTION` | `touch_app` | `#AD1478` |

- Chạm một lần: bật/tắt `AppState.autoSkipEnabled`. Nếu bật mà chưa chụp: giữ hành vi hiện có (gán `autoSkipEnabled = true`, mở `MainActivity` với `EXTRA_REQUEST_CAPTURE = true`).
- Giữ lâu: mở SkipTale (`MainActivity`).
- Kéo để đổi vị trí. Không lưu vị trí; mỗi lần hiện, đặt ở mép phải giữa màn hình.
- Bỏ khỏi nút nổi: 👆 (chạm thử), ⏭ (chỉ tua), 📷 (chụp mẫu, đã chuyển sang Chẩn đoán).
- `contentDescription` theo trạng thái (các chuỗi `overlay_*`): đang thế nào, chạm và giữ thì làm gì. Giữ lâu cũng khai bằng `setOnLongClickListener` để TalkBack dùng được.

## 3. Core

- `OptionStrategy` = `FIRST`, `LAST`, `RANDOM`, `NONE`.
- `RANDOM`: khi có lựa chọn và không có chấm than hay chữ cam, chọn ngẫu nhiên một bong bóng. Engine nhận `kotlin.random.Random` qua constructor để test được; mặc định `Random.Default`.
- `NONE`: không chạm lựa chọn nào, kể cả chấm than và chữ cam, và không chạm tua khi lựa chọn đang hiện (Review Focus 4, giữ nguyên).
- Thứ tự chọn vẫn là chấm than → chữ cam → cài đặt.
- Bỏ `withTuaOnly` và mọi chỗ dùng `tuaOnly`. Runner đọc `settings()` trực tiếp.
- Global Constraint "chỉ có 3 cài đặt" của bản này vẫn đúng với phần AutoSkip (optionStrategy, delayBeforeChooseMs, quickSkip). Từ issue 5 có thêm công tắc Che UID, mặc định tắt, ở thẻ riêng cuối trang Cài đặt.

## 4. Không đổi

- Logic chạm tua, cooldown, màn đen, điều kiện chạy, khung chuẩn hóa, UID mask, ngưỡng nhận diện.
- Mọi chữ hiển thị nằm trong `strings.xml`, tiếng Việt.

## 5. Kiểm thử

- Core: test RANDOM (chọn đúng bong bóng với Random có seed), test NONE không chạm, test bỏ tuaOnly không làm đổi kết quả.
- App: test Robolectric cho theme, menu đáy, từng trạng thái màn Thiết lập, phiên chia sẻ, quyền, ba màn còn lại và nhãn nút nổi; ảnh từng màn ghi ra `app/build/shots/`. Build, và kiểm tay trên máy (người dùng).
