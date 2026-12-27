Tôi đang muốn lên kế hoạch tạo một ứng dụng kế toán cho hộ chăn nuôi gia súc, gia cầm trên ứng dụng mobile (tập trung vào Gà đẻ trứng và Lợn thịt). Ứng dụng sẽ quản lý tiền ra, tiền vào và thể hiện lợi nhuận. thiệt hại của hộ chăn nuôi theo tuần, tháng, năm theo biểu đồ dễ theo dõi. Dữ liệu sẽ được kết nối Firebase để tránh mất dữ liệu người dùng nhưng app vẫn có thể dùng offline và sync khi có mạng.

Ứng dụng có tên "Trang trại Khang Thuy" tập trung vào giao diện đơn giản, dễ dùng, dễ làm quen.

Mô tả ứng dụng:

- Người dùng đăng ký và đăng nhập vào tài khoản
- Tài khoản sau khi đăng nhập được lưu cache vào máy và tự động đăng nhập
- Mỗi hộ kinh doanh có nhiều đàn vật nuôi khác nhau, có giá giống mỗi con gà, số lượng con lúc nhập giống, số lượng con hiện tại,...
- Thiệt hại tính bằng công thức: tiền giống + (tiền cám + tiền thuốc của đàn) / số lượng con hiện tại của đàn
- Các mục tiêu thụ cố định như Nhập cám gà, cám lợn theo bao, nhập thuốc cho gà, thuốc cho lợn
- Các mục bán ra như trứng gà, thịt lợn,...
- Các mục thiệt hại như chết gà (sẽ tự cập nhật số lượng con trong đàn)
- Các mục phát sinh khác do hộ chăn nuôi tự thêm
- Các màn hình: 
  - Màn hình chính là tổng quan + biểu đồ thu/chi theo tuần, tháng, năm
  - Màn hình log các khoản thu chi: có thể thêm/sửa/xóa các khoản thu/chi, lọc và sắp xếp khoản thu chi theo nhiều tiêu chí.
  - Màn hình quản lý trang trại, đàn gia súc
  - Màn hình cài đặt