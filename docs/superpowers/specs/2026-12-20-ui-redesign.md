# Thiết kế lại UI và nút nổi

Ngày: 2026-12-20. Chốt qua phiên grill-me. Đây là bản thiết kế để thực hiện, ghi đè các phần UI liên quan trong spec 2026-12-17.

## 1. Màn hình chính (MainActivity)

- Chỉ dọc (portrait).
- Cột trái cố định 96dp, 4 mục, mỗi mục gồm icon và nhãn ngắn:
  1. Thiết lập (cài đặt từng bước; nội dung hiện có của `SetupSection`)
  2. Cài đặt AutoSkip (`SettingsSection`)
  3. Chẩn đoán (`DiagnosticsSection`)
  4. Giới thiệu (`AboutSection`)
  Mặc định mở mục 1.
- Cột phải chiếm phần còn lại, cuộn riêng, hiển thị nội dung của mục đang chọn.
- Giữ nguyên control và thứ tự hiện có của từng mục, trừ các thay đổi dưới đây.

### Nhóm Cài đặt AutoSkip

- "Khi có nhiều lựa chọn": 4 RadioButton
  - Đầu → `OptionStrategy.FIRST` (mặc định)
  - Cuối → `OptionStrategy.LAST`
  - Ngẫu nhiên → `OptionStrategy.RANDOM` (mới)
  - Không chọn → `OptionStrategy.NONE`
- "Độ trễ trước khi chọn (ms)": Slider 0..5000, bước 100 (giữ).
- "Tua nhanh hội thoại": Switch, mặc định bật (giữ).
- Bỏ nút ⏭ và trạng thái `AppState.tuaOnly`. "Chỉ tua" không còn là mục riêng: người dùng chọn Không chọn và bật Tua nhanh.

### Nhóm Chẩn đoán

- Giữ các mục hiện có (xuất log, ...).
- Thêm nút 📷 chụp mẫu, chuyển từ nút nổi.

## 2. Nút nổi (bong bóng)

- Một bong bóng tròn, nền trắng, đường kính 56dp, chỉ có một icon.
- Icon đổi theo `AppState.status`, icon lấy từ Material, copy các vector cần dùng vào `res/drawable`, không thêm thư viện `material-icons-extended`:

| Trạng thái | Icon Material | Màu icon |
|---|---|---|
| `OFF` | `power_settings_new` | `#9E9E9E` |
| `NEED_ACCESSIBILITY`, `NEED_CAPTURE` | `error_outline` | `#E53935` |
| `PAUSED_NOT_GAME` | `pause_circle` | `#FFB300` |
| `IDLE` | `check_circle` | `#43A047` |
| `IN_TALK` | `chat` | `#1E88E5` |
| `WAITING_USER_OPTION` | `touch_app` | `#FB8C00` |

- Chạm một lần: bật/tắt `AppState.autoSkipEnabled`. Nếu bật mà chưa chụp: giữ hành vi hiện có (gán `autoSkipEnabled = true`, mở `MainActivity` với `EXTRA_REQUEST_CAPTURE = true`).
- Giữ lâu: mở SkipTale (`MainActivity`).
- Kéo để đổi vị trí. Không lưu vị trí; mỗi lần hiện, đặt ở mép phải giữa màn hình.
- Bỏ khỏi nút nổi: 👆 (chạm thử), ⏭ (chỉ tua), 📷 (chụp mẫu, đã chuyển sang Chẩn đoán).
- `contentDescription`: "Bật/tắt tự động" (từ `overlay_toggle`).

## 3. Core

- `OptionStrategy` = `FIRST`, `LAST`, `RANDOM`, `NONE`.
- `RANDOM`: khi có lựa chọn và không có chấm than hay chữ cam, chọn ngẫu nhiên một bong bóng. Engine nhận `kotlin.random.Random` qua constructor để test được; mặc định `Random.Default`.
- `NONE`: không chạm lựa chọn nào, kể cả chấm than và chữ cam, và không chạm tua khi lựa chọn đang hiện (Review Focus 4, giữ nguyên).
- Thứ tự chọn vẫn là chấm than → chữ cam → cài đặt.
- Bỏ `withTuaOnly` và mọi chỗ dùng `tuaOnly`. Runner đọc `settings()` trực tiếp.
- Global Constraint "chỉ có 3 cài đặt" vẫn đúng: vẫn là 3 cài đặt (optionStrategy, delayBeforeChooseMs, quickSkip).

## 4. Không đổi

- Logic chạm tua, cooldown, màn đen, điều kiện chạy, khung chuẩn hóa, UID mask, ngưỡng nhận diện.
- Mọi chữ hiển thị nằm trong `strings.xml`, tiếng Việt.

## 5. Kiểm thử

- Core: test RANDOM (chọn đúng bong bóng với Random có seed), test NONE không chạm, test bỏ tuaOnly không làm đổi kết quả.
- App: build, và kiểm tay trên máy (người dùng).
