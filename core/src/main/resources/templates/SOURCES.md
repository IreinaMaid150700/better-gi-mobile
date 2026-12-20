# Nguồn ảnh mẫu

Mỗi ảnh mẫu là ảnh xám cắt bằng `:core:cropTemplate` từ một ảnh corpus đã che UID. Công cụ che UID (`UidMask`) thêm một lần trước khi cắt, và từ chối vùng cắt chạm vùng UID. Trên khung 2376x1080, vùng UID là x ≥ 1996, y ≥ 1016; cả hai vùng cắt dưới đây nằm ngoài vùng đó.

## Ảnh mẫu

Mỗi dòng có dạng `<out> ← <sample> @ x,y,w,h`. `cropTemplate` thêm dòng mới vào cuối file này.

```
talk_indicator.png ← core/src/test/resources/corpus/oppo-pkj110-2376/20261219-233913-737.png @ 242,33,192,54
option_bubble.png ← core/src/test/resources/corpus/oppo-pkj110-2376/20261219-234108-356.png @ 1468,601,50,46
```

- `talk_indicator.png`: nút "Tự động" ở góc trên trái, gồm vòng tròn có nút phát và chữ, lề 2 px. Nút chỉ hiện khi đang hội thoại. Khi lựa chọn hiện, game làm mờ nút này, điểm còn 0.8943–0.9017.
- `option_bubble.png`: biểu tượng bong bóng "…" ở đầu dòng lựa chọn thứ nhất, gồm cả đuôi, lề 2 px.
- `option_exclamation.png`: chưa có mẫu chấm than; tìm chấm than đang tắt.

## Hiệu chỉnh ngưỡng (Task 12)

Nguồn số liệu: `:core:calibrationReport` trên 14 ảnh `oppo-pkj110-2376` (một nhóm frameWidth 2376). Điểm là TM_CCOEFF_NORMED.

Ảnh nguồn của một ảnh mẫu luôn khớp chính nó với điểm ≈ 1.0, nên bị loại khỏi phân tích cụm của ảnh mẫu đó:
- `233913-737` bị loại khỏi cụm talk.
- `234108-356` bị loại khỏi cụm bong bóng.

| Cụm | Số mẫu | min | max |
|---|---|---|---|
| talk=true (bỏ 737) | 9 ảnh | 0.8943 (`234108-996`) | 0.9995 (`233914-050`) |
| talk=false | 4 ảnh | 0.3854 (`233509-539`) | 0.4844 (`234929-934`) |
| bong bóng thật (bỏ 356) | 6 bong bóng / 3 ảnh | 0.9999 | 1.0000 |
| không phải bong bóng, trong ảnh talk=true (bỏ 356) | điểm cao nhất của 9 ảnh | 0.6031 (`233914-050`) | 0.7055 (`235756-538` @1868:91) |

- `TALK_THRESHOLD` = 0.69. Trung điểm là 0.68935, khoảng cách hai cụm 0.4099 (≥ 0.1).
- `BUBBLE_THRESHOLD` = 0.85. Trung điểm là 0.8527, khoảng cách hai cụm 0.2944 (≥ 0.1).
- `EXCLAMATION_THRESHOLD` giữ 0.8, chưa hiệu chỉnh: không có ảnh chấm than.
- `OrangeText.RATIO_THRESHOLD` giữ 0.03, chưa hiệu chỉnh: không có bong bóng cam. Mọi bong bóng (kể cả chỗ khớp ≥ 0.5 không phải bong bóng) có tỉ lệ cam 0.0000.

Giới hạn của số liệu:
- `233913-404` và `233914-050` cùng loạt chụp với `233913-737` (cách nhau dưới 1 s), nên điểm 0.9991 và 0.9995 gần như khớp chính ảnh nguồn. Min của cụm talk=true không phụ thuộc hai ảnh này. Các ảnh khác cảnh là `235736-484`, `235756-538`, `235800-913` (0.9095–0.9955), cộng 4 ảnh có nút bị làm mờ (0.8943–0.9017).
- Cả 4 ảnh có bong bóng cùng một loạt chụp (`234108-356` đến `234109-311`). Vì vậy cụm bong bóng thật (0.9999–1.0000) chưa có mẫu độc lập ở cảnh khác.
- Ảnh talk=false ngoài thế giới mở có biểu tượng gợi ý tương tác ("Lisa") khớp `option_bubble` với điểm 0.8850–0.8859 @1410:517, cao hơn 0.85. Biểu tượng này không vào cụm vì detector không tìm bong bóng khi talk=false. Nếu talk bị nhận nhầm ở thế giới mở, biểu tượng này sẽ thành bong bóng giả.

Các cổng:
- Khoảng cách hai cụm ≥ 0.1: đạt (talk 0.4099, bong bóng 0.2944). Không phải cắt lại.
- Có nhóm frameWidth mà mọi điểm < 0.7 trong khi nhóm khác > 0.9: không kích hoạt, vì chỉ có một nhóm (2376) và điểm talk=true thấp nhất là 0.8943.
- Màn đen: `blackRatio` của 14 ảnh nằm trong 0.0000–0.0028, không ảnh nào trong [0.5, 0.98999). Nhãn `black=false` khớp với `BlackScreen.isClickable` ở cả 14 ảnh. Quy tắc dừng cho màn đen chuyển cảnh chưa kiểm chứng được vì thiếu mẫu đen.
