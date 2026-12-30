# DEVLOG.md – Nhật ký phát triển & Xử lý lỗi Nhóm 07 (BT03)

Ghi nhận đầy đủ quá trình thiết kế giao thức, lập trình từng module trên các nhánh Git độc lập, tích hợp giao diện và xử lý lỗi thực tế trên mạng LAN của 4 thành viên **Nhóm 07 – Lớp 23DTHE4**.

---

## Ngày 1 – Thiết kế giao thức `PROTOCOL.md`, Gói `core` & Module `sender` (Đỗ Mạnh Duy – `2380600329`)
**Nhánh Git:** `main`, `feat/core-sender-duy`

- **Công việc đã làm:**
  - Khởi tạo dự án chuẩn Apache NetBeans (**Java with Maven**, **Java SE 11+**, không phụ thuộc thư viện ngoài) với tên `BAI08-NHOM07-SRC`.
  - Hoàn thiện đặc tả giao thức [PROTOCOL.md](PROTOCOL.md) cho Nhóm 07 (`239.255.7.1:5070`, unicast NACK `5071`, định danh 4 byte ASCII `"M071"`, `TTL = 1`, khối `<= 1024 byte`, thứ tự byte **Big-Endian**).
  - Cài đặt gói `core`:
    - `ProtocolConfig.java`: khai báo hằng số giao thức Nhóm 07.
    - `NetworkUtils.java`: liệt kê/chọn `NetworkInterface` hỗ trợ multicast, băm `SHA-256` đệm `64 KB`, tạo tệp nhị phân mẫu tất định `test_20mb.bin` (`20 MB = 20.971.520 byte`, `seed = 202607L`).
    - `PacketCodec.java`: đóng/mở gói nhị phân `FILE_INFO` (`type = 1`), `DATA` (`type = 2`), `NACK` (`type = 3`), lọc và ghi log `[DROP_BAD_ID]` / `[DROP_SHORT_PACKET]` đối với mọi gói sai định danh `"M071"`.
  - Cài đặt gói `sender`: `MulticastSender.java` và `SenderApp.java` hỗ trợ phát định kỳ `FILE_INFO` mỗi `1000 ms`, phát nhiều vòng (`carousel`) điều tốc theo `gói/giây`, lắng nghe `NACK` unicast trên cổng `5071`, khử trùng khối thiếu bằng `pendingNackSet` (`ConcurrentHashMap.newKeySet()`) để phát bù ưu tiên (tối đa 8 gói bù/nhịp) và xuất log CSV vào `logs/sender_run_*.csv`.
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
  - **Xung đột gộp `DEVLOG.md` và đồng bộ giải thích code sau khi cả nhóm đẩy code hoàn chỉnh:** Đọc rà soát toàn bộ mã nguồn thực tế trên tất cả các nhánh (`MulticastReceiver.java`, `TcpBenchmark.java`, `BadPacketTester.java`, `BT03_MulticastFileDist-v2`) để bảng giải thích Mục 1.4 và nhật ký nhóm phản ánh chính xác từng cơ chế đã cài đặt (`earlyChunkBuffer`, `SO_RCVBUF 4 MB`, `1-byte TCP ACK`, `NACK cooldown 1800 ms`).
