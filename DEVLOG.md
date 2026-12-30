# DEVLOG.md – Nhật ký phát triển Nhóm 07 (BT03)

Ghi nhận quá trình thiết kế, lập trình, kiểm thử và xử lý lỗi của từng thành viên.

---

## Ngày 1 – Thiết kế giao thức, Core & Module Sender (Đỗ Mạnh Duy)
- **Công việc đã làm:**
  - Khởi tạo dự án chuẩn Apache NetBeans (Java with Maven, Java SE 11+, không phụ thuộc thư viện ngoài) với tên dự án `BAI08-NHOM07-SRC`.
  - Hoàn thiện đặc tả giao thức `PROTOCOL.md` cho Nhóm 07 (`239.255.7.1:5070`, unicast NACK `5071`, định danh `M071`, `TTL = 1`, khối `<= 1024 byte`, thứ tự byte Big-Endian).
  - Cài đặt gói `core`: `ProtocolConfig.java`, `NetworkUtils.java` (liệt kê/chọn `NetworkInterface`, tính `SHA-256`, tạo tệp mẫu 20 MB), `PacketCodec.java` (đóng/mở gói `FILE_INFO`, `DATA`, `NACK`, lọc và ghi log gói sai định danh `M071`).
  - Cài đặt gói `sender`: `MulticastSender.java` và `SenderApp.java` hỗ trợ phát định kỳ `FILE_INFO`, phát nhiều vòng (carousel) điều tốc theo `gói/giây`, lắng nghe NACK unicast cổng `5071`, gộp dải khối thiếu để phát bù, và xuất log CSV vào `logs/`.
  - Tạo sẵn khung starter cho `ReceiverApp.java` (Khiêm), `TcpBenchmark.java` và `BadPacketTester.java` (Phi) để các thành viên clone về code trực tiếp trên NetBeans.
- **Kiểm tra:** Biên dịch thành công bằng `mvn compile` và chạy kiểm thử tự động `PacketCodec` + vòng gửi thử `MulticastSender`.

---

## (Tiếp theo – Khiêm, Phi, Hoàng cập nhật thêm nhật ký khi commit phần việc của mình)

---

## Ngày 2 – TCP Benchmark, BadPacketTester & kế hoạch đo kiểm thử (Phi)
- **Công việc đã làm:**
  - Cài đặt TcpBenchmark (chế độ server / client): gửi tuần tự cùng một tệp >= 20 MB qua TCP tới 1, 2, 3 máy, tính thời gian đến khi máy nhận ACK đủ dữ liệu, ghi logs/tcp_benchmark.csv.
  - Cài đặt BadPacketTester: bắn gói sai định danh (X071, m071, M072, gói ngắn) vào 239.255.7.1:5070 để kiểm tra lọc [DROP_BAD_ID] / [DROP_SHORT_PACKET].
  - Thêm scripts/ (build, mở Firewall UDP 5070/5071 + 
etsh interface ipv4 show joins cho Máy C, chạy benchmark, tổng hợp trung bình) và docs/TEST_PLAN_PHI.md (clumsy Drop 10% udp.DstPort == 5070, kịch bản 0% vs 10% có/không NACK, tìm ngưỡng tốc độ, filter Wireshark).
- **Kiểm tra:** Biên dịch OK; thử loopback gửi 20 MB tới 2 máy nhận đủ 20.971.520 byte, CSV ghi đúng. Phần đo trên 3 máy thật làm cùng nhóm, ghi kết quả sau.
