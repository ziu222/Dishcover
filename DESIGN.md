# Larder · Bữa cơm gia đình

Dùng ảnh món ăn để chọn món nhanh và danh sách ngắn để thao tác khi đang nấu.

## Nền tảng

Dùng token từ frontend/src/index.css. Nền giấy #efe9de, bề mặt #f6f2ea và thẻ #fbf9f4, viền #d8cfbe, chữ #23201a và #57534a. Đất nung #a85d42 và #8c4a34 dành cho thao tác chính. Còn tốt #6e7a56, sắp hết #b98a2e và cảnh báo #a64b3b đi với nhãn chữ tương phản cao. Tiêu đề Newsreader, nội dung Be Vietnam Pro, biểu tượng Phosphor. Khoảng cách theo nhịp 4 và 8 px, thẻ bo 14 px.

## Tương tác

Trên điện thoại, giữ ba mục ở đáy. Trên máy tính, đưa điều hướng lên thanh đầu trang và đặt danh sách đi chợ cạnh bữa tối. Ảnh món nằm sát cạnh trái hàng, tiêu đề lớn hơn thời gian và trạng thái. Một nút chính mỗi màn. Dùng bảng trượt cho thao tác cần tập trung. Ẩn menu trong chế độ nấu và khi mở liên kết chia sẻ.

## Minh họa theo màn hình

Các tranh màu nước trong `frontend/public/assets/kitchen` dùng ánh sáng và khung cảnh Việt Nam để nối các màn hình với nhau.

- Hôm nay mở ra khung cửa lúc hoàng hôn. Giữ tiêu đề và số người ăn trên nền sáng, mèo vàng ở mép phải. Khi nấu xong, chuyển sang cảnh mâm cơm buổi tối.
- Chế độ nấu dùng tranh thớt rau khi chuẩn bị và nồi trên bếp khi xem từng bước. Giữ nút chuyển bước trong tầm tay. Mỗi món có danh sách nguyên liệu và tiến độ riêng, đồng hồ của mọi món cùng hiển thị.
- Đi chợ đặt tranh sạp rau bên tiến độ mua hàng. Trên điện thoại, thu gọn chiều cao của tranh khi danh sách đã có đồ.
- Tủ lạnh đặt tranh căn bếp cạnh phần tóm tắt. Giữ vùng chữ sáng và dành bên phải cho cánh tủ mở.
- Tài khoản dùng bàn cơm làm ảnh bìa. Tô rau, chén cơm và tạp dề dẫn vào ba mục cài đặt.
- Trợ lý AI mở đầu với mèo đầu bếp bên cửa sổ. Khi trò chuyện, thu tranh thành ảnh đại diện để dành chỗ cho tin nhắn.

## Kiểm tra

- Thử ở 375 × 812 và 1280 px, với tên dài, tủ rỗng, lỗi mạng và lúc đang tải.
- Nút chạm ít nhất 44 px. Kiểm tra Tab, Escape, viền focus, chế độ giảm chuyển động và tương phản chữ.
- Dùng động từ cụ thể như “Chốt bữa này”. Tránh thông báo thành công nếu chưa lưu được dữ liệu.
