# Corpus ảnh mẫu

Ảnh thật từ máy người dùng, dùng để kiểm thử nhận diện hội thoại. Chỉ đưa vào ảnh đã che UID, và người chụp đã đồng ý.

## Cấu trúc thư mục

`corpus/<hãng>-<model>-<frameWidth>/`, viết thường, nối bằng `-`. Hiện chỉ có `oppo-pkj110-2376`.

## Mỗi ảnh có ba file

- `<tên>.png`: ảnh khung đã che UID.
- `<tên>.meta.properties`: do app tự sinh khi bấm 📷. Ảnh lấy từ issue (`20261221-*`, issue #2) là ảnh chụp màn hình của hệ thống nên không có file này.
- `<tên>.label.properties`: gắn tay.

## Các khóa trong file nhãn

- `talk=true|false`: có nút "Tự động" ở góc trên trái, tức đang ở hội thoại.
- `bubbles=<số>`: số bong bóng lựa chọn thường.
- `exclamation=true|false`: có dòng lựa chọn nhiệm vụ có chấm than. Không tính vào `bubbles`.
- `orange=<chỉ số>|-1`: chỉ số bong bóng có chữ cam, tính từ trên xuống; `-1` nếu không có.
- `black=true|false`: dải giữa màn hình (1/3 chiều cao ở giữa) phần lớn là đen nhưng vẫn còn chữ hoặc hình. Task 12 đối chiếu nhãn này với `blackRatio` thật.

## Trạng thái hiện tại

- Talk không lựa chọn: 7 ảnh. Talk có 2 lựa chọn: 5 ảnh. Không hội thoại: 4 ảnh.
- Chưa có ảnh chữ cam và ảnh chuyển cảnh màn đen. Các assert độ phủ tương ứng đang `@Ignore`.
- Chưa có ảnh chấm than.
