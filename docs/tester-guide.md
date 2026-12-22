# Hướng dẫn người test SkipTale

SkipTale là bản thử nghiệm (spike). Đọc kỹ các mục dưới đây trước khi cài.

## 1. Cài APK

- Tải file `SkipTale-vX.Y.Z.apk` từ trang Releases chính thức của dự án trên GitHub.
- Android sẽ hỏi có cho phép cài ứng dụng từ nguồn không rõ không. Hãy cho phép đúng cho trình duyệt hoặc trình quản lý file bạn dùng để mở file APK.
- Chỉ cài APK từ trang Releases chính thức của dự án.

## 2. Bật Trợ năng

- Mở SkipTale, tìm mục "Thiết lập", bấm "Mở cài đặt Trợ năng", rồi bật SkipTale.
- Nếu Android báo "Cài đặt bị hạn chế": vào Thông tin ứng dụng → bấm ⋮ góc trên phải → "Cho phép cài đặt bị hạn chế", rồi quay lại bật Trợ năng.

## 3. Bấm Bắt đầu

- Bấm "Bắt đầu" trong SkipTale.
- Khi Android hỏi, hãy chọn chia sẻ toàn bộ màn hình, không chọn một ứng dụng riêng.

## 4. Dùng nút nổi

- 📷 chụp mẫu: lưu một ảnh màn hình hiện tại vào bộ nhớ của SkipTale.
- 👆 chạm thử: chạm thử một điểm để kiểm tra việc chạm có hoạt động trong game không. Sau khi bấm, nhấc tay ra trong vòng 1,5 giây.

## 5. Danh sách cảnh cần chụp mẫu

Mỗi cảnh chụp ít nhất 2 ảnh:

- hội thoại không có lựa chọn
- hội thoại có 2 đến 4 lựa chọn
- lựa chọn chữ cam (nhiệm vụ)
- lựa chọn có dấu chấm than (nếu gặp)
- màn hình đi lại bình thường
- đoạn màn hình đen giữa cảnh

## 6. Xuất log và gửi file zip

- Mở SkipTale, ở mục "Chẩn đoán" bấm "Xuất log".
- Chọn ứng dụng để gửi file zip cho người phát triển, ví dụ Google Drive hoặc Zalo.
- File zip gồm log, ảnh mẫu và thông tin máy.

## 7. Quyền riêng tư

- UID của bạn được che tự động trong ảnh, nhưng tên nhân vật chính vẫn có thể hiện trong lời thoại.
- Ảnh có thể được đưa vào repo công khai, chỉ khi bạn đồng ý.
- Dùng tự động hóa có thể vi phạm điều khoản của game. Bạn tự chịu rủi ro.

## 8. Che UID

Che UID phủ một mảng màu đặc lên UID ở góc dưới bên phải khi Genshin đang hiện trên màn hình.

**Cách bật**

- Mở SkipTale, vào mục "AutoSkip" (Cài đặt), kéo xuống thẻ "Che UID" rồi bật công tắc.
- Cần bật Trợ năng cho SkipTale. Không cần chia sẻ màn hình và không cần bật tự tua.
- Nếu Trợ năng chưa bật hoặc không phản hồi, thẻ sẽ báo và có nút "Mở Thiết lập".

**Chỗ chưa che**

- UID trong menu Paimon, hồ sơ, danh sách bạn bè và các màn khác của game: người xem vẫn đọc được số ở đó.
- Khi quay hoặc chia sẻ kiểu "một ứng dụng" (Android 14 trở lên): video nhiều khả năng không có mảng che. Hãy chọn chia sẻ toàn màn hình.
- Hình thu nhỏ của game ở màn Đa nhiệm và lúc vuốt thoát có thể còn UID.
- Ảnh do chế độ chụp ảnh trong game tạo ra, nếu ảnh đó không qua màn hình: có thể không có mảng che.
- Game ở nửa màn hình hoặc trong cửa sổ nổi: mảng che ẩn.
- Mỗi lần mở game, quay lại game hoặc mở khóa máy, số có thể lộ một nhịp ngắn trước khi mảng che hiện.

**Danh sách cần thử**

Mỗi dòng trả lời Được hoặc Không, trừ dòng ghi "lấy thông tin".

1. Bật Che UID, tắt tự động tua, vào game. Góc dưới phải có mảng xám và không thấy chữ số nào thò ra.
2. Xoay máy ngược lại. Vẫn không thấy chữ số nào thò ra.
3. Đặt ngón tay ngay trên mảng xám rồi kéo. Góc nhìn trong game xoay theo.
4. Bật quay toàn màn hình. Kéo thanh thông báo xuống và để 3 giây, mở một cửa sổ nổi, mở bàn phím chat. Mảng che còn nguyên.
5. Vẫn đang quay 60 hình/giây: về màn hình chính rồi vào lại game 10 lần, khóa rồi mở máy 5 lần. Ở màn hình chính không còn mảng che. Gửi video riêng cho PM Project để đếm số hình lộ số, không đăng lên GitHub. Ngưỡng đạt: không lần nào quá 12 hình, tức 200 ms.
6. Chụp màn hình và xem lại video ở dòng 4. Cả hai đều có mảng che.
7. Lấy thông tin: nếu máy có lựa chọn quay hoặc chia sẻ "một ứng dụng", thử một lần; chụp một ảnh bằng chế độ chụp ảnh trong game. Cho biết kết quả có mảng che không.
8. Kéo nút nổi vào góc có mảng che. Nút nằm trên mảng, vẫn bấm và kéo được.
9. Bật tự động tua, chạy 3 đoạn hội thoại, có ít nhất một đoạn phải chọn câu trả lời. Tua như trước.
10. Tắt Che UID, vào lại game: không còn mảng che. Bật lại, khởi động lại máy, vào game: mảng che tự hiện.
11. Lấy thông tin: cài đè file APK. Cho biết Trợ năng còn bật không. Trên Android 14 hệ thống có thể tắt Trợ năng khi cài lại từ file APK; việc này có sẵn, không do tính năng mới.
12. Đang trong game, xoay máy qua lại 4 lần (ngang thuận, ngang ngược). Lần nào cũng không thấy chữ số nào thò ra. Nếu có, gửi log đoạn có `uid cover off by` hoặc `uid cover still off by`.
13. Mở ô chat trong game và gõ vài chữ. Mảng che còn nguyên. Gửi log đoạn có `uid cover` lúc bàn phím mở.
14. Đang chơi, kéo thanh thông báo xuống, bấm một thông báo của Play Store; lần khác mở trợ lý game toàn màn hình. Mảng che phải mất khi Play Store hoặc trợ lý game chiếm cả màn.
15. Bật tự động tua. Chạy dòng 9 hai lần, một lần công tắc Che UID tắt, một lần bật; lần nào cũng kéo thanh thông báo rồi thả, và mở một cửa sổ nổi. Hai lần tự tua dừng và chạy lại như nhau. Gửi log của cả hai lần (các dòng `foreground=`).
16. Đang quay 60 hình/giây, kéo thanh thông báo xuống, để 3 giây rồi thả. Mảng che không nháy. Gửi video riêng cho PM Project.
17. Mở bảng chia sẻ trên game (ví dụ chia sẻ ảnh chụp trong game). Mảng che còn nguyên.
18. Lấy thông tin: trong cửa hàng của game, bấm mua bằng tiền thật để hiện bảng thanh toán của Google Play, rồi hủy, không trả tiền. Cho biết mảng che còn hay mất khi bảng thanh toán hiện, và nếu mất thì gửi log đoạn có `uid cover hidden`.
19. Mở ô chat trong game, khóa máy rồi mở khóa. Mảng che hiện lại.
20. Đang quay 60 hình/giây, vuốt về màn hình chính bằng cử chỉ. Mảng che không nằm trên màn hình chính quá 1 giây. Gửi video riêng cho PM Project.

Video có thể lộ số UID: chỉ gửi riêng cho PM Project, không đăng lên GitHub.
