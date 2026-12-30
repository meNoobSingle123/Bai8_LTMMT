# KỊCH BẢN QUAY VIDEO DEMO (~7 PHÚT) & HƯỚNG DẪN TRÌNH BÀY TẠI LỚP (NHÓM 07 – BT03)

- **Nhóm:** `07` – **Lớp:** `23DTHE4` – **Đề bài:** `BT03` (Phân phối tệp đồng thời qua UDP Multicast)
- **Thời lượng mục tiêu:** `~6 phút 30 giây – 7 phút 00 giây` (hoặc dùng cho `10 phút` trình bày trực tiếp tại lớp kèm `BAI08-NHOM07-SLIDES.pptx`)

---

## 1. Checklist chuẩn bị trước khi bấm máy quay / lên lớp demo

1. **Môi trường ≥ 3 máy vật lý cùng mạng LAN/Wi-Fi (tắt AP Isolation):**
   - **Máy A (Sender – Duy):** Mở sẵn `SenderApp`, `TcpBenchmark` (client) và cửa sổ `ipconfig`.
   - **Máy B (Receiver 1 – Khiêm):** Mở sẵn `ReceiverApp` (`0%` mất gói), `TcpBenchmark server 5072` và `netsh interface ipv4 show joins`.
   - **Máy C (Receiver 2 – Phi):** Mở sẵn `ReceiverApp`, `clumsy.exe` (quyền Admin, gõ sẵn filter `udp.DstPort == 5070`, `Drop = 10%`), `Wireshark` (gõ sẵn filter `ip.dst == 239.255.7.1 && udp.port == 5070 || udp.port == 5071 || igmp`) và `BadPacketTester`.
   - **Máy D (Receiver 3 – Hoàng):** Mở sẵn `ReceiverApp` và `TcpBenchmark server 5072` (phục vụ kịch bản `≥ 3` máy nhận đồng thời).
2. **Hiển thị bắt buộc trên màn hình mỗi máy:** Bật đồng hồ hệ thống góc phải dưới và in `hostname` + `ipconfig` đầu buổi để giảng viên đối chiếu thời gian thực.

---

## 2. Phân cảnh chi tiết Video Demo (~7 phút – cả 4 thành viên cùng trình bày)

| Phân đoạn | Thời lượng | Người trình bày | Nội dung lời dẫn & Thao tác trên màn hình |
| :--- | :---: | :---: | :--- |
| **Phần 1: Giới thiệu nhóm & Đề tài** | `0:00 – 0:40` *(40 giây)* | **Đỗ Mạnh Duy** *(Trưởng nhóm)* | - Mở Slide 1–2 (`BAI08-NHOM07-SLIDES.pptx`).<br>- Giới thiệu Nhóm 07 – Lớp `23DTHE4`, đề **BT03 – Phân phối tệp đồng thời qua multicast**, tham số riêng: `239.255.7.1:5070`, Unicast NACK `5071`, mã định danh `M071`, `TTL = 1`, tỉ lệ mất gói `10%`.<br>- Nêu ngắn gọn vai trò 4 thành viên (Duy: Core & Sender; Khiêm: Receiver & NACK; Phi: TCP Benchmark, BadPacketTester & Đo CSV; Hoàng: Tài liệu, 8 kịch bản test & Báo cáo). |
| **Phần 2: Thiết kế mô hình & Giao thức M071** | `0:40 – 2:10` *(1 phút 30s)* | **Nguyễn Phan Việt Hoàng** & **Đỗ Mạnh Duy** | - Mở Slide 3–4 (Sơ đồ 3–4 máy & Bảng định dạng gói tin `PROTOCOL.md`).<br>- Giải thích 2 luồng trên Máy A (`Carousel` phát định kỳ `FILE_INFO` mỗi `1s` + `DATA <= 1024 B` điều tốc; `NACK Listener` trên cổng `5071`).<br>- Chỉ rõ cấu trúc nhị phân **Big-Endian** bắt đầu bằng 4 byte `"M071"`: gói `DATA` tối đa `1043 byte < MTU 1500` tránh phân mảnh IP; gói `NACK` gom dải `[startChunk, endChunk]` + chờ ngẫu nhiên `50–300 ms` chống bão phản hồi. |
| **Phần 3: Demo chức năng bắt buộc & nâng cao trên ≥ 3 máy** | `2:10 – 4:50` *(2 phút 40s)* | **Nguyễn Hoàng Khiêm** & **Đỗ Mạnh Duy** | - **Bước 3.1 (`TC01` & `TC02` – 3 máy nhận + 1 máy vào muộn ở 50%):**<br>  + Máy B & Máy D chạy `ReceiverApp` trước; gõ `netsh interface ipv4 show joins` thấy `239.255.7.1`.<br>  + Máy A chạy `SenderApp` phát `test_20mb.bin` (`20 MB = 20.480 khối`, `1000 gói/s`, `TTL = 1`, `NACK = ON`).<br>  + Khi Máy A báo vòng #1 đạt **`~50%`**, Máy C mới bấm chạy `ReceiverApp` → chỉ rõ Máy C bắt được `FILE_INFO` ngay, ghi từ `50% -> 100%` bằng `RandomAccessFile`, rồi bù đủ `0% -> 50%` và báo **`SHA-256 OK`** khớp với Máy A, B, D.<br>- **Bước 3.2 (`TC03` – Mất gói `clumsy 10%` + NACK):**<br>  + Trên Máy C bấm **Start** `clumsy` (`udp.DstPort == 5070`, `Drop = 10%`).<br>  + Phát lại tệp `20 MB`: chỉ rõ Máy C báo thiếu ~`2.000` khối, gửi gói `NACK` dải khối thiếu về `5071`, Máy A in `[NACK-Listener] ... phat bu`, Máy C nhận đủ `100%` và **`SHA-256 OK`**.<br>- **Bước 3.3 (`TC07` – Lọc gói sai định danh `M071`):**<br>  + Chạy `BadPacketTester` bắn `X071,m071,M072,SHORT` vào `239.255.7.1:5070` → console Receiver hiện rõ `[DROP_BAD_ID]` & `[DROP_SHORT_PACKET]`, không crash, tệp vẫn đúng `SHA-256`. |
| **Phần 4: Kiểm chứng Wireshark & Phân tích số liệu CSV** | `4:50 – 6:20` *(1 phút 30s)* | **Nguyễn Bùi Minh Phi** | - Chiếu cửa sổ **Wireshark** trên Máy C:<br>  + Gói `UDP 5070` tới `239.255.7.1` có 4 byte đầu `4d 30 37 31` (`"M071"`).<br>  + Gói `UDP 5071` (`NACK` unicast) và gói `IGMP Membership Report`.<br>- Mở Slide 7–8 chiếu số liệu trung bình 3 lần từ `logs/`:<br>  + Bảng `0%` vs `10%` mất gói (Bật NACK nhanh gấp ~`3,5–4` lần Tắt NACK).<br>  + Ngưỡng tốc độ gửi bắt đầu rớt gói (`TC05`).<br>  + Kết quả `TcpBenchmark` gửi tuần tự `1, 2, 3` máy (thời gian TCP tăng tuyến tính $1\times, 2\times, 3\times$, còn Multicast giữ nguyên $1\times$). |
| **Phần 5: Kết luận & Tổng kết quá trình** | `6:20 – 7:00` *(40 giây)* | **Nguyễn Phan Việt Hoàng** | - Mở Slide 9–10: Tóm tắt vì sao không dùng Stop-and-Wait ACK từng khối (*ACK Implosion* `819.200` gói cho 40 máy) và các lỗi thực tế nhóm đã xử lý (IPv4 stack, chọn sai card ảo VirtualBox, AP Isolation).<br>- Chào kết thúc buổi demo. |

---

## 3. Hướng dẫn Upload Video lên Google Drive đúng quy định nộp bài

1. Xuất video định dạng `.mp4` (`1080p`, rõ chữ trên console), đặt tên: **`BAI08-NHOM07-DEMO.mp4`**.
2. Truy cập **Google Drive** → tải tệp `BAI08-NHOM07-DEMO.mp4` lên.
3. Chuột phải vào video → chọn **Share (Chia sẻ)** → ở mục **General access (Quyền truy cập chung)** chuyển từ *Restricted* sang:
   - **Anyone with the link (Bất kỳ ai có đường liên kết)** → quyền **Viewer (Người xem)**.
4. Mở tab ẩn danh (*Incognito*) dán thử link để chắc chắn giảng viên mở xem được ngay không cần xin quyền.
5. Dán link này vào dòng **`Link video demo:`** ở trang 1 của `BAI08-NHOM07.docx`, sau đó xuất lại `BAI08-NHOM07.pdf`.

---

## 4. Cẩm nang xử lý nhanh "Yêu cầu thay đổi tại chỗ" khi vấn đáp tại lớp

Theo Mục 2 (`BAI08-BTN-YeuCau.docx`), giảng viên sẽ yêu cầu nhóm sửa trực tiếp 1 tham số và **dự đoán kết quả trước khi bấm chạy**:

1. **Yêu cầu 1: Đặt `TTL = 0` và dự đoán kết quả trước khi chạy**
   - *Dự đoán trả lời trước:* Gói multicast có `TTL = 0` bị giới hạn nghiêm ngặt trong nội bộ cùng một máy chủ (host-local loopback), không được đẩy ra card mạng vật lý. Do đó nếu mở 1 `ReceiverApp` ngay trên Máy A và 1 `ReceiverApp` trên Máy B thì **Máy A vẫn nhận đủ 100% tệp**, còn **Máy B nhận 0 gói**.
   - *Thao tác:* Không cần sửa code — chạy `SenderApp` và nhập `0` tại dòng `Nhap TTL (0 = cung may, 1 = cung LAN): 0`.
2. **Yêu cầu 2: Đổi địa chỉ nhóm Multicast (vd `239.255.7.2`) hoặc đổi cổng (vd `5075`)**
   - *Thao tác:* Mở `ProtocolConfig.java`, sửa hằng số `MULTICAST_GROUP_IP` hoặc `MULTICAST_PORT`, nhấn `Build` (`2 giây`) trên cả máy gửi và máy nhận. Nếu chỉ đổi ở Sender mà không đổi ở Receiver thì Receiver không nhận được gói nào.
3. **Yêu cầu 3: Tăng tỉ lệ mất gói trong `clumsy` lên `20%`**
   - *Dự đoán trả lời trước:* Ở vòng 1 Máy C sẽ thiếu khoảng `20% × 20.480 ≈ 4.096` khối; số lượng khối phát bù qua `NACK` tăng xấp xỉ gấp đôi so với mức `10%`, thời gian hoàn tất tăng nhẹ thêm vài giây nhưng kết quả cuối cùng **vẫn đạt `SHA-256 OK`**.
4. **Yêu cầu 4: Tắt đột ngột (`Ctrl + C`) một máy nhận khi đang phát ở 40%**
   - *Dự đoán trả lời trước:* Do UDP Multicast là truyền thông phi kết nối một chiều và NACK chỉ phát sinh từ máy còn sống, việc Máy B tắt đột ngột **không gây ra bất kỳ ngoại lệ `SocketException` hay nghẽn chờ nào** trên Máy A; các máy nhận C và D vẫn hoàn tất `100%` bình thường.
