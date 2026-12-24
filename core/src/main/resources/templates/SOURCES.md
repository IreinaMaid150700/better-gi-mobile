# Nguồn ảnh mẫu

Mỗi ảnh mẫu là ảnh xám cắt bằng `:core:cropTemplate` từ một ảnh corpus đã che UID. Công cụ che UID (`UidMask`) thêm một lần trước khi cắt, và từ chối vùng cắt chạm vùng UID. Trên khung 2376x1080, vùng UID là x ≥ 1996, y ≥ 1016; cả hai vùng cắt dưới đây nằm ngoài vùng đó.

## Ảnh mẫu

Mỗi dòng có dạng `<out> ← <sample> @ x,y,w,h`. `cropTemplate` thêm dòng mới vào cuối file này.

```
talk_indicator.png ← core/src/test/resources/corpus/oppo-pkj110-2376/20261219-233913-737.png @ 485,43,34,34
option_bubble.png ← core/src/test/resources/corpus/oppo-pkj110-2376/20261219-234108-356.png @ 1468,601,50,46
```

- `talk_indicator.png`: phần lõi của nút danh sách (nhật ký hội thoại), ngay bên phải nút "Tự động". Vùng cắt nằm gọn trong đĩa tròn đặc, không có điểm ảnh nền nào. Nút có ở cả 12 ảnh hội thoại và không có ở 4 ảnh không hội thoại; game không làm mờ nó khi lựa chọn hiện.
  - Không dùng nút "Tự động" (mẫu cũ, 242,33,192,54): mẫu đó gồm cả nền tối quanh nút và chữ trắng. Gặp nền trời sáng, hoặc nền nhiều chi tiết lúc nút bị làm mờ, điểm chỉ còn 0.3870 và 0.5845 (issue #2), trong khi ảnh không hội thoại lên tới 0.4844. Không ngưỡng nào tách được.
- `option_bubble.png`: biểu tượng bong bóng "…" ở đầu dòng lựa chọn thứ nhất, gồm cả đuôi, lề 2 px.
- `option_exclamation.png`: chưa có mẫu chấm than; tìm chấm than đang tắt.

## Hiệu chỉnh ngưỡng

Nguồn số liệu: `:core:calibrationReport` trên 16 ảnh `oppo-pkj110-2376` (một nhóm frameWidth 2376). Điểm là TM_CCOEFF_NORMED.

Ảnh nguồn của một ảnh mẫu luôn khớp chính nó với điểm ≈ 1.0, nên bị loại khỏi phân tích cụm của ảnh mẫu đó:
- `233913-737` bị loại khỏi cụm talk.
- `234108-356` bị loại khỏi cụm bong bóng.

| Cụm | Số mẫu | min | max |
|---|---|---|---|
| talk=true (bỏ 737) | 11 ảnh | 1.0000 | 1.0000 |
| talk=false | 4 ảnh | 0.3646 (`235807-855`) | 0.4071 (`234929-934`) |
| bong bóng thật (bỏ 356) | 8 bong bóng / 4 ảnh | 0.9996 (`011536-670`) | 1.0000 |
| không phải bong bóng, trong ảnh talk=true (bỏ 356) | điểm cao nhất của 11 ảnh | 0.6031 (`233914-050`) | 0.7055 (`235756-538` @1868:91) |

- `TALK_THRESHOLD` = 0.70. Trung điểm là 0.7036, khoảng cách hai cụm 0.5929 (≥ 0.1).
- `BUBBLE_THRESHOLD` = 0.85. Trung điểm là 0.8526, khoảng cách hai cụm 0.2941 (≥ 0.1).
- `EXCLAMATION_THRESHOLD` giữ 0.8, chưa hiệu chỉnh: không có ảnh chấm than.
- `OrangeText.RATIO_THRESHOLD` giữ 0.03, chưa hiệu chỉnh: không có bong bóng cam. Mọi bong bóng (kể cả chỗ khớp ≥ 0.5 không phải bong bóng) có tỉ lệ cam 0.0000.

Giới hạn của số liệu:
- Mọi ảnh đến từ một máy. Khi co giãn ảnh corpus 0.90–1.10 lần, điểm talk=true của mẫu này vẫn từ 0.77 trở lên, nhưng chưa có ảnh thật từ tỉ lệ màn hình khác.
- Chỉ có 4 ảnh talk=false (3 ảnh thế giới mở). Chưa có ảnh menu, bản đồ hay phim cắt cảnh để kiểm tra nhận nhầm nút danh sách.
- `011536-670` và `011649-130` là ảnh chụp màn hình JPEG của hệ thống, không phải khung do app chụp.
- 4 trong 5 ảnh có bong bóng cùng một loạt chụp (`234108-356` đến `234109-311`). Mẫu độc lập duy nhất là `011536-670` (0.9996).
- Ảnh talk=false ngoài thế giới mở có biểu tượng gợi ý tương tác ("Lisa") khớp `option_bubble` với điểm 0.8850–0.8859 @1410:517, cao hơn 0.85. Biểu tượng này không vào cụm vì detector không tìm bong bóng khi talk=false. Nếu talk bị nhận nhầm ở thế giới mở, biểu tượng này sẽ thành bong bóng giả.

Các cổng:
- Khoảng cách hai cụm ≥ 0.1: đạt (talk 0.5929, bong bóng 0.2941). Không phải cắt lại.
- Có nhóm frameWidth mà mọi điểm < 0.7 trong khi nhóm khác > 0.9: không kích hoạt, vì chỉ có một nhóm (2376) và điểm talk=true thấp nhất là 1.0000.
- Màn đen: `blackRatio` của 16 ảnh nằm trong 0.0000–0.0028, không ảnh nào trong [0.5, 0.98999). Nhãn `black=false` khớp với `BlackScreen.isClickable` ở cả 16 ảnh. Quy tắc dừng cho màn đen chuyển cảnh chưa kiểm chứng được vì thiếu mẫu đen.

## Mẫu của ComboReader (`templates/combo/`)

Chữ số và nhãn COMBO trắng ở giữa mép trên màn chơi, cắt từ khung Lần A (bài Fitness Lesson), vùng cắt cách xa UID. Lần A chỉ có chữ số 0, 1, 2, 3, 4, 6, 8; thiếu 5, 7, 9 (thêm `digit_5.png`... bằng `:core:cropTemplate`, không phải sửa mã).

```
combo/digit_0.png ← Lần A/full/lanes.png @ 1165,40,46,58
combo/digit_1.png ← Lần A/full/t10s.jpg @ 1151,40,24,59
combo/digit_2.png ← Lần A/full/t10s.jpg @ 1182,40,41,58
combo/digit_3.png ← Lần A/full/t50s.jpg @ 1193,42,39,55
combo/digit_4.png ← Lần A/full/t40s.jpg @ 1125,31,63,75
combo/digit_6.png ← Lần A/full/t30s.jpg @ 1165,38,46,62
combo/digit_8.png ← Lần A/full/t40s.jpg @ 1193,31,58,75
combo/label.png ← Lần A/full/t10s.jpg @ 1141,112,93,21
```
