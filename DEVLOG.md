# DEVLOG.md – Nhật ký phát triển & Xử lý lỗi Nhóm 07 (BT03)

Ghi nhận đầy đủ quá trình thiết kế giao thức, lập trình từng module trên các nhánh Git độc lập, tích hợp giao diện và xử lý lỗi thực tế trên mạng LAN của 4 thành viên **Nhóm 07 – Lớp 23DTHE4**.

---

## Ngày 1 – Thiết kế giao thức `PROTOCOL.md`, Gói `core` & Module `sender` (Đỗ Mạnh Duy – `2380600329`)
**Nhánh Git:** `main`, `feat/core-sender-duy`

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
  - **Xung đột Dual-Stack IPv4/IPv6 trên Windows:** Thêm `System.setProperty("java.net.preferIPv4Stack", "true")` ngay đầu hàm `main()` để buộc JVM mở socket multicast trên chồng IPv4.
  - **Gói Multicast đi nhầm ra card mạng ảo (VirtualBox / WSL / VPN):** Lọc tường minh `ni.isUp() && ni.supportsMulticast() && !ni.isLoopback()` kèm hiển thị IPv4 để người dùng chọn đúng card LAN/Wi-Fi thật và gọi `multicastSocket.setNetworkInterface(nif)`.
  - **Hiện tượng bắn dồn gói (burst catch-up) sau khi thread ngủ:** Kết hợp `Thread.sleep()` cho khoảng chờ `> 1 ms` với `Thread.onSpinWait()` cho khoảng `< 1 ms`, đồng thời giới hạn mốc thời gian kế tiếp `Math.max(scheduled, current - intervalNanos)`.

---

## Ngày 2 – TCP Benchmark, BadPacketTester, Bộ script đo & Giao diện Swing v2 (Nguyễn Bùi Minh Phi – `2380601665`)
**Nhánh Git:** `feat/benchmark-test-phi`, `main`

- **Công việc đã làm:**
  - Cài đặt `TcpBenchmark.java` (chế độ `server` / `client` trên cổng `5072`): gửi tuần tự cùng một tệp `>= 20 MB` qua TCP tới 1, 2, 3 máy nhận, bấm giờ `System.nanoTime()` đến khi máy nhận ghi đủ dữ liệu và phản hồi `1 byte ACK`, xuất `logs/tcp_benchmark.csv`.
  - Cài đặt `BadPacketTester.java`: bắn các gói giả mạo mã định danh (`X071`, `m071`, `M072`) và gói cắt cụt `3 byte` (`SHORT`) vào `239.255.7.1:5070` trên card mạng chỉ định để kiểm thử bộ lọc `[DROP_BAD_ID]` / `[DROP_SHORT_PACKET]`.
  - Xây dựng bộ script PowerShell trong `scripts/` (`build.ps1`, `setup_receiver_C.ps1`, `show_joins.ps1`, `run_tcp_benchmark.ps1`, `summarize_results.ps1`), mẫu CSV `logs/template_loss_nack.csv`, `logs/template_rate_threshold.csv` và hướng dẫn đo `docs/TEST_PLAN_PHI.md`.
  - Bổ sung phiên bản giao diện đồ họa Java Swing (`BT03_MulticastFileDist-v2/BT03_MulticastFileDist` – NetBeans Ant) gồm `SenderFrame`/`SenderController` và `ReceiverFrame`/`ReceiverController` với thanh tiến trình `JProgressBar`, ô theo dõi dải khối thiếu trực tiếp và bảng `JTable` đối chứng Multicast vs TCP.
- **Lỗi gặp phải & cách khắc phục:**
  - **Sai số thời gian TCP nếu dừng đồng hồ ngay sau `flush()`:** Sửa giao thức `TcpBenchmark` để `server` ghi đủ `size` byte xuống đĩa xong mới gửi `1 byte ACK (0x01)`; `client` đợi đọc đúng byte ACK này mới kết thúc đo.
  - **Firewall Windows chặn ngầm UDP & bộ lọc `clumsy` làm rớt nhầm gói NACK:** Tự động mở Inbound Rule cho `UDP 5070`, `UDP 5071`, `TCP 5072` trong `setup_receiver_C.ps1` và tách riêng filter `clumsy` chỉ áp dụng `udp.DstPort == 5070` (`Drop = 10%`).
  - **Wi-Fi công cộng bật AP/Client Isolation chặn multicast giữa các máy:** Kiểm chứng bằng `netsh interface ipv4 show joins` + Wireshark 2 đầu và chuyển nhóm máy sang Router LAN/Hotspot riêng tắt Client Isolation.

---

## Ngày 3 – Hoàn thiện `MulticastReceiver`, Đệm khối sớm, Khôi phục NACK dải & Log CSV (Nguyễn Hoàng Khiêm – `2380614745`)
**Nhánh Git:** `feat/receiver-khiem`

- **Công việc đã làm:**
  - Triển khai đầy đủ `MulticastReceiver.java` (`819 dòng`) và `ReceiverApp.java` (`76 dòng`): mở `MulticastSocket(5070)` với bộ đệm nhận nâng lên `4 MB` (`setReceiveBufferSize(4 * 1024 * 1024)`), tham gia nhóm `joinGroup(new InetSocketAddress("239.255.7.1", 5070), nif)` và rời nhóm sạch bằng `leaveGroup(...)` cả khi hoàn tất lẫn khi dừng qua phím `Enter` hoặc `ShutdownHook`.
  - Cài đặt bộ đệm khối đến sớm `earlyChunkBuffer` (`MAX_EARLY_BUFFER_CHUNKS = 2.048` khối): lưu tạm các gói `DATA` đến trước gói `FILE_INFO` đầu tiên khi máy nhận tham gia muộn giữa chừng, sau đó xả toàn bộ xuống `RandomAccessFile` ngay khi nhận được `FILE_INFO`.
  - Ghi khối không tuần tự bằng `RandomAccessFile.seek(chunkIndex * chunkSize)` kết hợp `BitSet receivedChunks` để bỏ qua gói trùng (`duplicatePackets`).
  - Cài đặt luồng `receiver-nack-sender` (`runNackLoop`): kiểm tra mỗi `800 ms`, áp dụng **thời gian chờ ngẫu nhiên `50–300 ms`**, tính toán lại dải thiếu `collectMissingRanges()` **sau khi chờ** (triệt tiêu yêu cầu thừa nếu khối đã kịp đến trong lúc chờ) kèm thời gian hồi chiêu `1.800 ms`/khối (`lastNackRequestedMs`), đóng gói tối đa `150` dải/gói gửi Unicast về `IP_Sender:5071`.
  - Đóng tệp đảm bảo flush dữ liệu, kiểm chứng `SHA-256` (`KHOP 100%`) và xuất nhật ký sự kiện chi tiết ra `logs/receiver_mayB.csv`.
- **Lỗi gặp phải & cách khắc phục:**
  - **Mất hàng nghìn khối đầu khi máy nhận vào trễ trước nhịp `FILE_INFO` `1000 ms`:** Giải quyết bằng `earlyChunkBuffer` theo `fileId` (thực nghiệm trong `logs/receiver_mayB.csv` đã cứu được ngay `1.947` khối đến sớm mà không phải chờ vòng sau).
  - **Gửi lặp NACK cho cùng một dải khối đang trên đường phát bù:** Bổ sung mảng `lastNackRequestedMs[]` với cooldown `1.800 ms` và kiểm tra lại `BitSet` sau bước `Thread.sleep(randomDelayMs)` `50–300 ms`, giảm số gói NACK cho tệp 20 MB xuống chỉ còn `2` gói (`4` dải).
  - **Đọc thiếu byte cuối khi tính `SHA-256` nếu chưa đóng `RandomAccessFile`:** Gọi `closeRandomAccessFile()` trước `verifyAndReportCompletion()` và kiểm tra chặt `offset + payload.length <= info.fileSize` để tệp đầu ra khớp tuyệt đối kích thước gốc (`20.971.520 byte`, `SHA-256 = 8198f87f...fcde485a`).

---

## Ngày 4 – Tích hợp toàn bộ nhánh, Tài liệu, 8 Kịch bản Kiểm thử & Báo cáo hoàn chỉnh (Nguyễn Phan Việt Hoàng – `2380600732`)
**Nhánh Git:** `docs/report-hoang`

- **Công việc đã làm:**
  - Hợp nhất đầy đủ các nhánh thành viên (`main`, `feat/receiver-khiem`, `feat/benchmark-test-phi`) trên nhánh `docs/report-hoang` và kiểm chứng biên dịch sạch 100% cả dự án Maven CLI lẫn dự án Ant Swing GUI (`BT03_MulticastFileDist-v2`).
  - Cập nhật [README.md](README.md) hướng dẫn chi tiết cách biên dịch và chạy từng chương trình (cả 4 chương trình CLI chuẩn `M071` lẫn 2 giao diện Swing `SenderFrame` / `ReceiverFrame`), kèm script tự động hóa và bộ lọc `clumsy` / `Wireshark`.
  - Hoàn thiện bảng **8 kịch bản kiểm thử (`TC01` – `TC08`)** tại [docs/TEST_SCENARIOS.md](docs/TEST_SCENARIOS.md), đối chiếu trực tiếp với dữ liệu log thực nghiệm `logs/receiver_mayB.csv`.
  - Cập nhật toàn diện báo cáo **`BAI08-NHOM07.docx`** và xuất **`BAI08-NHOM07.pdf`**: xóa 100% hướng dẫn chữ xám, nhúng sơ đồ 3–4 máy LAN, bảng định dạng gói `M071`, bảng giải thích mã nguồn khớp đúng các lớp/phương thức thực tế của Duy – Khiêm – Phi – Hoàng, bảng kiểm thử & số liệu CSV, trả lời sâu 2 câu hỏi phân tích BT03; cập nhật bộ slide **`BAI08-NHOM07-SLIDES.pptx`**, kịch bản demo ~7 phút và đóng gói **`BAI08-NHOM07-SRC.zip`** kèm `.git/`.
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
