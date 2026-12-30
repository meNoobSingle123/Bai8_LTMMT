# DEVLOG.md – Nhật ký phát triển & Xử lý lỗi Nhóm 07 (BT03)

Tài liệu ghi nhận quá trình thiết kế giao thức, lập trình từng module, tích hợp kiểm thử trên mạng LAN nhiều máy và cách khắc phục các lỗi kỹ thuật thực tế của cả 4 thành viên **Nhóm 07 – Lớp 23DTHE4**.

---

## Giai đoạn 1 – Thiết kế giao thức `PROTOCOL.md`, Gói `core` & `sender`
**Thành viên thực hiện:** Đỗ Mạnh Duy (`2380600329`) – Nhánh `main` / `feat/core-sender-duy`

- **Công việc đã hoàn thành:**
  - Khởi tạo dự án chuẩn Apache NetBeans (**Java with Maven**, **Java SE 11+**, không phụ thuộc thư viện ngoài) với định danh dự án `BAI08-NHOM07-SRC`.
  - Thống nhất và biên soạn đặc tả giao thức [PROTOCOL.md](PROTOCOL.md) trước khi viết code theo đúng tham số bắt buộc của Nhóm 07: nhóm multicast `239.255.7.1`, cổng dữ liệu `5070`, cổng phản hồi NACK unicast `5071`, 4 byte định danh đầu gói `"M071"`, `TTL = 1`, kích thước khối tối đa `1024 byte`, thứ tự byte **Big-Endian**.
  - Cài đặt gói `com.nhom07.multicast.core`:
    - `ProtocolConfig.java`: tập trung toàn bộ hằng số giao thức để dễ dàng thay đổi nhanh khi vấn đáp tại lớp.
    - `NetworkUtils.java`: quét danh sách `NetworkInterface` hỗ trợ multicast đang hoạt động, trích địa chỉ IPv4, băm tệp `SHA-256` theo luồng đệm `64 KB` và tạo tệp nhị phân mẫu tất định `20 MB` (`seed = 202607L`).
    - `PacketCodec.java`: đóng gói/giải mã nhị phân 3 loại thông điệp `FILE_INFO` (`type = 1`), `DATA` (`type = 2`), `NACK` (`type = 3`) và hàm `validateAndPeekType()` kiểm tra nghiêm ngặt 4 byte `"M071"`.
  - Cài đặt gói `com.nhom07.multicast.sender`:
    - `MulticastSender.java` & `SenderApp.java`: phát định kỳ gói `FILE_INFO` mỗi `1000 ms`, phát dữ liệu nhiều vòng (`carousel`) có điều tốc theo `gói/giây`, chạy luồng nền `nack-listener` trên cổng UDP `5071` để gộp các dải khối thiếu và phát bù ưu tiên, đồng thời ghi log `logs/sender_run_*.csv`.

- **Lỗi gặp phải & cách khắc phục:**
  1. **Xung đột Dual-Stack IPv4/IPv6 trên Windows khiến socket multicast không nhận/gửi đúng nhóm IPv4:**
     - *Nguyên nhân:* JVM mặc định trên một số bản Windows mở socket trên chồng giao thức IPv6 trước, gây lỗi hoặc không ánh xạ đúng sang nhóm lớp D `239.255.7.1`.
     - *Cách sửa:* Thiết lập `System.setProperty("java.net.preferIPv4Stack", "true")` ngay dòng đầu tiên của các hàm `main()` và bổ sung cờ `-Djava.net.preferIPv4Stack=true` trong hướng dẫn chạy.
  2. **Gói Multicast đi nhầm ra card mạng ảo (VirtualBox Host-Only, WSL `vEthernet`, VPN):**
     - *Nguyên nhân:* Khi tạo `new MulticastSocket()` mà không chỉ định `NetworkInterface`, hệ điều hành tự chọn interface có metric thấp nhất (thường trúng card ảo VirtualBox `192.168.56.1`), làm các máy vật lý khác trong cùng Wi-Fi/LAN không nhận được gói nào.
     - *Cách sửa:* Viết `NetworkUtils.listMulticastInterfaces()` lọc `ni.isUp() && ni.supportsMulticast() && !ni.isLoopback()`, hiển thị kèm IPv4 trên console để người dùng chọn đúng card LAN/Wi-Fi thật, sau đó ép `multicastSocket.setNetworkInterface(networkInterface)`.
  3. **Tràn dấu số nguyên `short` (`chunkSize`, `dataLen`, `rangeCount`) và hiện tượng bắn dồn gói (burst) khi điều tốc:**
     - *Nguyên nhân:* Kiểu `short` trong Java có dấu (`-32768..32767`), nếu đọc trực tiếp có thể lỗi khi mở rộng; ngoài ra `Thread.sleep(1)` trên Windows có độ phân giải thực ~`1–15 ms` khiến bộ điều tốc `waitForPace()` sau khi ngủ dậy bị bắn dồn hàng loạt gói làm tràn bộ đệm nhận.
     - *Cách sửa:* Dùng `Short.toUnsignedInt(bb.getShort())` khi giải mã `ByteBuffer`; kết hợp `Thread.sleep()` cho khoảng chờ `> 1 ms` với vòng chờ mảnh `Thread.onSpinWait()` cho khoảng `< 1 ms`, và kẹp mốc thời gian `Math.max(scheduled, current - intervalNanos)` để chống bắn dồn.
  4. **Trùng lặp yêu cầu phát bù khi nhiều máy cùng thiếu chung một khối:**
     - *Nguyên nhân:* Nếu đưa thẳng mọi chỉ số khối trong gói `NACK` vào hàng đợi phát bù, Sender sẽ phát lại cùng một khối nhiều lần không cần thiết.
     - *Cách sửa:* Kết hợp `ConcurrentLinkedQueue<Integer> nackQueue` với `Set<Integer> pendingNackSet = ConcurrentHashMap.newKeySet()`. Một khối chỉ được xếp vào hàng đợi nếu `pendingNackSet.add(idx)` trả về `true`, và xóa khỏi tập ngay khi vừa phát bù (tối đa 8 khối phát bù xen kẽ mỗi bước carousel).

---

## Giai đoạn 2 – Phát triển Module `receiver` (Ghép khối, NACK dải & Kiểm chứng SHA-256)
**Thành viên thực hiện:** Nguyễn Hoàng Khiêm (`2380614745`) – Nhánh `feat/receiver-khiem`

- **Công việc đã hoàn thành:**
  - Thiết kế và triển khai chương trình nhận tệp `ReceiverApp` tham gia nhóm `239.255.7.1:5070` trên đúng `NetworkInterface` người dùng chọn thông qua `joinGroup(new InetSocketAddress(group, 5070), nif)` và rời nhóm an toàn bằng `leaveGroup(...)` khi kết thúc.
  - Xử lý khởi tạo phiên nhận động từ gói `FILE_INFO` (cho phép máy nhận tham gia muộn ở giữa vòng phát vẫn lấy được tên tệp, kích thước, tổng số khối và mã `SHA-256` chuẩn).
  - Ghi khối dữ liệu không tuần tự trực tiếp xuống đĩa bằng `RandomAccessFile` và theo dõi trạng thái khối đã nhận bằng `BitSet`, hiển thị trực quan tiến độ `%` và số khối còn thiếu.
  - Cài đặt cơ chế gom các chỉ số khối thiếu liên tiếp thành danh sách dải `ChunkRange(startChunk, endChunk)` (tối đa `150` dải/gói), áp dụng thời gian chờ ngẫu nhiên `50–300 ms` (tránh NACK implosion) trước khi gửi gói `NACK` unicast về `IP_Sender:5071`.
  - Tự động tính lại `SHA-256` của tệp sau khi đủ `totalChunks` khối để đối chiếu với mã băm trong `FILE_INFO` và lưu tệp log CSV vào `logs/`.

- **Lỗi gặp phải & cách khắc phục:**
  1. **Máy nhận vào muộn (khi Sender đã phát ~50%) nhận gói `DATA` trước khi nhận gói `FILE_INFO`:**
     - *Nguyên nhân:* Khi tham gia giữa chừng, các gói đến đầu tiên trên cổng `5070` thường là gói `DATA` (`type = 2`), lúc này Receiver chưa biết `totalChunks`, `chunkSize` và `fileSize` để mở `RandomAccessFile`.
     - *Cách sửa:* Kiểm tra trạng thái khởi tạo phiên theo `fileId`; nếu chưa có metadata của `fileId` hiện tại thì tạm bỏ qua gói `DATA` và chờ tối đa `<= 1 giây` để bắt gói `FILE_INFO` định kỳ kế tiếp, sau đó nhận tiếp từ điểm 50% đến 100% và thu nốt 0%–50% ở vòng carousel sau hoặc qua `NACK`.
  2. **Sai mã băm `SHA-256` ở khối cuối cùng của tệp có kích thước không chia hết cho `1024`:**
     - *Nguyên nhân:* Nếu ghi cứng đủ mảng đệm `1024 byte` cho khối cuối cùng (`chunkIndex == totalChunks - 1`), tệp đích bị dư các byte `0x00` ở cuối làm kích thước tệp lớn hơn `fileSize` gốc và dẫn đến lệch hoàn toàn mã `SHA-256`.
     - *Cách sửa:* Chỉ ghi chính xác `dataPacket.payload.length` (`dataLen` thực tế được đóng gói trong header `DATA`) tại vị trí `offset = (long) chunkIndex * chunkSize` và đặt `raf.setLength(fileInfo.fileSize)` khi khởi tạo tệp.
  3. **Ghi đĩa lặp lại đối với các khối trùng ở vòng carousel thứ 2 trở đi:**
     - *Nguyên nhân:* Ở chế độ carousel hoặc khi một máy khác gửi `NACK`, Sender phát lại những khối mà máy hiện tại đã nhận đủ.
     - *Cách sửa:* Tra cứu `receivedBitSet.get(chunkIndex)` ngay sau khi giải mã header; nếu khối đã có thì bỏ qua thao tác `seek`/`write` xuống đĩa, chỉ đếm thống kê gói trùng để tối ưu tốc độ I/O.

---

## Giai đoạn 3 – Đối chứng TCP (`TcpBenchmark`), Công cụ bắn gói lỗi (`BadPacketTester`) & Kịch bản đo
**Thành viên thực hiện:** Nguyễn Bùi Minh Phi (`2380601665`) – Nhánh `feat/benchmark-test-phi`

- **Công việc đã hoàn thành:**
  - Cài đặt `TcpBenchmark.java` gồm 2 chế độ `server` (lắng nghe cổng `5072` trên các máy nhận) và `client` (gửi tuần tự cùng tệp `test_20mb.bin` ≥ 20 MB tới 1, 2, 3 máy nhận), đo thời gian bằng `System.nanoTime()` và xuất kết quả ra `logs/tcp_benchmark.csv`.
  - Cài đặt `BadPacketTester.java` cho phép bắn số lượng tùy chỉnh các gói giả mạo định danh (`X071`, `m071`, `M072`) và gói ngắn cắt cụt (`SHORT` = 3 byte) vào `239.255.7.1:5070` trên đúng card mạng chỉ định.
  - Xây dựng bộ script PowerShell tự động hóa trong `scripts/` (`build.ps1`, `setup_receiver_C.ps1`, `show_joins.ps1`, `run_tcp_benchmark.ps1`, `summarize_results.ps1`), mẫu bảng ghi số liệu `logs/template_loss_nack.csv`, `logs/template_rate_threshold.csv` và tài liệu hướng dẫn đo `docs/TEST_PLAN_PHI.md`.

- **Lỗi gặp phải & cách khắc phục:**
  1. **Thời gian đo TCP bị ngắn bất thường nếu bấm giờ ngay sau `flush()` ở máy gửi:**
     - *Nguyên nhân:* Khi gọi `dos.flush()` và đóng socket ngay, một phần dữ liệu cuối vẫn đang nằm trong TCP Send Buffer của hệ điều hành bên gửi và chưa được máy nhận ghi xong xuống đĩa, làm phép so sánh với Multicast thiếu công bằng.
     - *Cách sửa:* Bổ sung bước xác nhận ứng dụng (Application-level ACK): máy nhận đọc đủ `size` byte, ghi hoàn tất xuống tệp rồi gửi trả `1 byte (0x01)`; máy gửi chờ `dis.read() == 1` mới dừng đồng hồ `System.nanoTime()`.
  2. **Tường lửa Windows trên Máy C chặn ngầm UDP 5070/5071 và bộ lọc `clumsy` làm rớt nhầm cả gói NACK:**
     - *Nguyên nhân:* Windows Defender Firewall mặc định chặn gói UDP inbound đối với tiến trình Java chưa được cấp quyền trên profile Public; ngoài ra nếu đặt filter `clumsy` là `udp` chung chung trên Máy C thì cả gói `NACK` gửi đi cổng `5071` cũng bị drop.
     - *Cách sửa:* Viết script `setup_receiver_C.ps1` (chạy quyền Admin) tự tạo Inbound Rule mở chính xác `UDP 5070`, `UDP 5071`, `TCP 5072`; đồng thời quy định filter `clumsy` chặt chẽ là `udp.DstPort == 5070` với `Drop = 10%`.
  3. **Mạng Wi-Fi công cộng bật AP/Client Isolation chặn lưu lượng Multicast giữa các máy trạm:**
     - *Nguyên nhân:* Khi thử trên Wi-Fi có bật Client Isolation, lệnh `netsh interface ipv4 show joins` trên máy nhận vẫn hiện `239.255.7.1`, Wireshark trên máy gửi thấy gói `M071` phát ra nhưng Wireshark trên máy nhận không thấy bất kỳ gói UDP `5070` nào.
     - *Cách sửa:* Chuyển toàn bộ 3–4 máy thử nghiệm sang cùng một Router Wi-Fi nội bộ / Mobile Hotspot riêng (tắt AP Isolation), kiểm chứng thông gói bằng `BadPacketTester` và Wireshark trước khi chạy bộ đo chính thức 3 lần/trường hợp.

---

## Giai đoạn 4 – Tài liệu hóa, Thiết kế 8 Kịch bản Kiểm thử, Báo cáo & Slide trình bày
**Thành viên thực hiện:** Nguyễn Phan Việt Hoàng (`2380600732`) – Nhánh `docs/report-hoang`

- **Công việc đã hoàn thành:**
  - Biên soạn hoàn chỉnh [README.md](README.md) hướng dẫn chi tiết cách chuẩn bị môi trường LAN 3 máy, mở Firewall, biên dịch (NetBeans / Maven / `javac`) và chạy từng chương trình trong bộ 4 công cụ (`ReceiverApp`, `SenderApp`, `TcpBenchmark`, `BadPacketTester`), kèm cấu hình `clumsy` `10%` và bộ lọc `Wireshark`.
  - Tổng hợp nhật ký phát triển và danh mục lỗi + hướng khắc phục thực tế của cả 4 thành viên vào [DEVLOG.md](DEVLOG.md).
  - Thiết kế trước bảng **8 kịch bản kiểm thử (`TC01` – `TC08`)** trong [docs/TEST_SCENARIOS.md](docs/TEST_SCENARIOS.md) với đầy đủ cột **Kết quả mong đợi** trước khi nhóm chạy đo chính thức (bao phủ trọn vẹn 3 kịch bản bắt buộc BT03, đối chứng TCP 1–2–3 máy, 2 kịch bản mất gói `10%` bật/tắt NACK và 2 kịch bản lỗi gói sai mã `M071` / `TTL = 0` & sai card mạng).
  - Hoàn thiện báo cáo chuẩn biểu mẫu **`BAI08-NHOM07.docx`** (xuất sang **`BAI08-NHOM07.pdf`**): xóa toàn bộ gợi ý chữ xám, điền thông tin 4 thành viên (25%/người), vẽ sơ đồ mô hình 3 máy (Mục 1.1), lập bảng định dạng gói `FILE_INFO`, `DATA`, `NACK` (Mục 1.2), bảng chức năng & khung minh chứng (Mục 1.3), giải thích mã nguồn gắn với người viết (Mục 1.4), bảng 8 kịch bản & bảng tổng hợp số liệu CSV (Mục 2.1–2.2), và trả lời chi tiết 2 câu hỏi phân tích BT03 (Mục 2.3).
  - Xây dựng bộ **Slide trình bày (`BAI08-NHOM07-SLIDES.pptx`)** và kịch bản quay **Video demo ~7 phút** ([docs/DEMO_SCRIPT_7MIN.md](docs/DEMO_SCRIPT_7MIN.md)), kiểm tra đóng gói `BAI08-NHOM07-SRC.zip` kèm thư mục `.git/`.

- **Vấn đề gặp phải & cách khắc phục:**
  1. **Đồng bộ thông số header nhị phân giữa tài liệu báo cáo và mã nguồn thực tế:**
     - *Nguyên nhân:* Dễ xảy ra lệch kích thước byte giữa bảng mô tả lý thuyết và code `ByteBuffer` thực tế (ví dụ gói `FILE_INFO` có `57 + n` byte, gói `DATA` có `19 + dataLen` byte tối đa `1043 byte`, gói `NACK` có `11 + 8 × rangeCount` byte tối đa `1211 byte`).
     - *Cách sửa:* Đối chiếu trực tiếp từng lệnh `bb.put...` / `bb.get...` trong `PacketCodec.java` với [PROTOCOL.md](PROTOCOL.md) và Mục 1.2 trong `BAI08-NHOM07.docx` để đảm bảo khớp tuyệt đối đến từng byte và kiểu dữ liệu.
  2. **Chuẩn hóa đầu ra minh chứng cho buổi đo 3 máy của cả nhóm:**
     - *Nguyên nhân:* Nếu mỗi thành viên chụp ảnh và lưu CSV không thống nhất quy ước tên, khi ghép vào Mục 1.3 và Mục 2.1–2.3 rất dễ thiếu thông tin bắt buộc (hostname/IP, đồng hồ hệ thống, tỉ lệ mất gói thực tế).
     - *Cách sửa:* Quy định rõ tên tệp ảnh minh chứng gắn với mã kịch bản (`TC01-mayA.png`, `TC03-clumsy-mayC.png`, `TC07-drop-bad-id.png`...) và ánh xạ trực tiếp từng bảng trong báo cáo với các tệp CSV trong `logs/` để nhóm điền nhanh số liệu trung bình 3 lần ngay sau khi bấm đo.

---

## Giai đoạn 5 – Tích hợp tất cả nhánh vào `main` & Chuẩn hóa bản Swing GUI đa nền tảng (1 macOS + 3 Windows)
**Thành viên thực hiện:** Đỗ Mạnh Duy (`2380600329`) – Nhánh `main`

- **Công việc đã hoàn thành:**
  - Hợp nhất đầy đủ 3 nhánh `feat/receiver-khiem`, `feat/benchmark-test-phi`, `docs/report-hoang` vào `main` để lịch sử Git lưu đầy đủ quá trình đóng góp của cả 4 thành viên.
  - Chuẩn hóa bản Swing GUI `BT03_MulticastFileDist-v2/BT03_MulticastFileDist/`:
    - Bổ sung bắt buộc **4 byte định danh `M071`** vào đầu mọi gói (`META`, `DATA`, `NACK`) trong `PacketCodec.java`, từ chối và ghi log `[DROP_BAD_ID]` trên cả `ReceiverController` và `SenderController`.
    - Bổ sung `System.setProperty("java.net.preferIPv4Stack", "true")` và lọc `isUp() && supportsMulticast() && !isLoopback()` cho `NetworkInterface` để tương thích ổn định giữa **1 máy macOS** và **3 máy Windows** cùng mạng LAN.
    - Điền sẵn tham số mặc định Nhóm 07 (`239.255.7.1`, `5070`, `5071`, `1024`), thêm ô nhập **`TTL`** (mặc định `1`, chỉnh `0` trực tiếp khi demo), tự xuất log CSV vào `logs/`, và bổ sung `TcpReceiver.java` (có ACK 1 byte) cho bài đối chứng TCP 1–2–3 máy.
