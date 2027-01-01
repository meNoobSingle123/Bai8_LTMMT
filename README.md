# BAI08-NHOM07-SRC – Phân phối tệp đồng thời qua UDP Multicast (BT03)

- **Môn học:** Lập trình mạng máy tính – Bài 08 (Lập trình UDP Multicast)
- **Nhóm:** `07` | **Lớp:** `23DTHE4`
- **Đề được giao:** **BT03 – Phân phối tệp đồng thời qua multicast** (`(07 % 5) + 1 = 3`)
- **Kho mã nguồn Git:** https://github.com/meNoobSingle123/Bai8_LTMMT.git

---

## 1. Tham số bắt buộc của Nhóm 07 & Phân công 4 thành viên

### 1.1. Bảng tham số giao thức riêng của Nhóm 07

| Tham số | Giá trị | Công thức / Quy định |
| :--- | :--- | :--- |
| Địa chỉ nhóm Multicast | `239.255.7.1` | `239.255.<mã nhóm>.1` |
| Cổng UDP Multicast (`FILE_INFO`, `DATA`) | `5070` | `5000 + 10 × 7` |
| Cổng UDP Unicast phản hồi (`NACK`) | `5071` | `cổng multicast + 1` |
| Cổng TCP đối chứng (`TcpBenchmark`) | `5072` | `cổng multicast + 2` |
| Mã định danh đầu gói (4 byte ASCII) | `M071` | `"M" + "07" + "1"` (phiên bản 1) |
| `TTL` mặc định | `1` | Phạm vi mạng LAN nội bộ |
| Kích thước khối dữ liệu tối đa | `1024 byte` | Tổng gói `DATA` tối đa `1043 byte < MTU 1500` |
| Thứ tự byte (Byte Order) | **Big-Endian** | Chuẩn `java.nio.ByteBuffer` / `DataOutputStream` |
| Tỉ lệ mất gói giả lập (`clumsy`) | `10%` | `5% × ((7 mod 3) + 1)` |

### 1.2. Danh sách thành viên & nhánh Git phụ trách

| STT | Họ và tên | MSSV | Nhánh Git | Module / Công việc phụ trách | Tỉ lệ |
| :-: | :--- | :---: | :--- | :--- | :---: |
| 01 | **Đỗ Mạnh Duy** | `2380600329` | `main`, `feat/core-sender-duy` | Thiết kế `PROTOCOL.md`; gói `core` (`ProtocolConfig`, `NetworkUtils`, `PacketCodec`); gói `sender` (`MulticastSender`, `SenderApp`) | 25% |
| 02 | **Nguyễn Hoàng Khiêm** | `2380614745` | `feat/receiver-khiem` | Gói `receiver` (`MulticastReceiver`, `ReceiverApp`): `joinGroup`/`leaveGroup`, đệm khối sớm `earlyChunkBuffer`, ghép khối `RandomAccessFile`, gửi `NACK` dải khối thiếu có trễ `50–300 ms` & hồi chiêu, kiểm chứng `SHA-256`, xuất `logs/receiver_mayB.csv` | 25% |
| 03 | **Nguyễn Bùi Minh Phi** | `2380601665` | `feat/benchmark-test-phi`, `main` | Gói `benchmark` (`TcpBenchmark` cổng `5072`, `BadPacketTester`), bộ script tự động `scripts/*.ps1`, kế hoạch đo `docs/TEST_PLAN_PHI.md` & phiên bản giao diện Swing `BT03_MulticastFileDist-v2` | 25% |
| 04 | **Nguyễn Phan Việt Hoàng** | `2380600732` | `docs/report-hoang` | Biên soạn `README.md`, `DEVLOG.md`, bảng 8 kịch bản kiểm thử (`docs/TEST_SCENARIOS.md`), hoàn thiện báo cáo `BAI08-NHOM07.docx`/`.pdf`, slide trình bày & kịch bản demo ~7 phút | 25% |

---

## 2. Cấu trúc thư mục toàn dự án

Kho mã nguồn bao gồm **dự án chính chuẩn Maven giao thức nhị phân `M071`** (xuất đầy đủ log CSV kiểm thử tự động) và **dự án giao diện đồ họa Java Swing (`BT03_MulticastFileDist-v2`)** dùng trực quan trên Apache NetBeans, hoàn toàn thuần **Java SE 11+** (không dùng thư viện ngoài):

```text
BAI08-NHOM07-SRC/
├── pom.xml                                        # Cấu hình Maven chuẩn Java SE 11 (UTF-8)
├── PROTOCOL.md                                    # Đặc tả giao thức nhị phân M071
├── README.md                                      # Hướng dẫn biên dịch & chạy từng chương trình
├── DEVLOG.md                                      # Nhật ký quá trình phát triển + lỗi & cách sửa của cả nhóm
├── docs/
│   ├── TEST_SCENARIOS.md                          # Bảng 8 kịch bản kiểm thử (đầy đủ cột Kết quả mong đợi)
│   ├── TEST_PLAN_PHI.md                           # Hướng dẫn chi tiết đo clumsy 10%, ngưỡng tốc độ & Wireshark
│   ├── DEMO_SCRIPT_7MIN.md                        # Kịch bản quay Video demo (~7 phút) & vấn đáp tại lớp
│   └── figures/network_diagram_3machines.png      # Sơ đồ kiến trúc triển khai >= 3 máy LAN
├── scripts/                                       # Bộ PowerShell scripts tự động hóa build, Firewall & đo CSV
│   ├── build.ps1                                  # Biên dịch nhanh toàn bộ dự án bằng javac
│   ├── setup_receiver_C.ps1                       # Mở Firewall UDP 5070/5071, TCP 5072 & show joins (Admin)
│   ├── show_joins.ps1                             # Kiểm tra đăng ký nhóm 239.255.7.1 trên Windows
│   ├── run_tcp_benchmark.ps1                      # Chạy tự động đối chứng TCP tuần tự 1, 2, 3 máy (3 lần/mức)
│   ├── summarize_results.ps1                      # Tính trung bình, Min, Max từ logs/tcp_benchmark.csv
│   └── export_and_pack.ps1                        # Xuất báo cáo PDF & đóng gói BAI08-NHOM07-SRC.zip kèm .git/
├── logs/                                          # Lưu các tệp CSV kết quả kiểm thử thực tế
│   ├── receiver_mayB.csv                          # Log CSV phiên nhận thực tế (FILE_INFO, DROP_BAD_ID, NACK_SENT, COMPLETE)
│   ├── template_loss_nack.csv                     # Mẫu ghi 3 lần đo 0% vs 10% mất gói (bật/tắt NACK)
│   └── template_rate_threshold.csv                # Mẫu ghi 3 lần đo khảo sát ngưỡng tốc độ gửi
├── src/main/java/com/nhom07/multicast/            # [DỰ ÁN CHÍNH MAVEN - CHUẨN GIAO THỨC M071 & CSV LOG]
│   ├── core/                                      # [Đỗ Mạnh Duy] ProtocolConfig, NetworkUtils, PacketCodec
│   ├── sender/                                    # [Đỗ Mạnh Duy] MulticastSender, SenderApp
│   ├── receiver/                                  # [Nguyễn Hoàng Khiêm] MulticastReceiver, ReceiverApp
│   └── benchmark/                                 # [Nguyễn Bùi Minh Phi] TcpBenchmark, BadPacketTester
└── BT03_MulticastFileDist-v2/BT03_MulticastFileDist/ # [PHIÊN BẢN GIAO DIỆN ĐỒ HỌA JAVA SWING (NETBEANS ANT)]
    └── src/bt03_multicast/                        # SenderFrame, SenderController, ReceiverFrame, ReceiverController,
                                                   # PacketCodec, TcpBenchmark, BadPacketTester
```

---

## 3. Chuẩn bị môi trường trước khi chạy trên ≥ 3 máy LAN

1. **Yêu cầu phần mềm:** JDK 11+ (khuyến nghị JDK 17/21 LTS), Apache NetBeans IDE (12.x – 22+), Wireshark và `clumsy.exe` (Windows Admin).
2. **Kết nối mạng LAN:** Kết nối tối thiểu 3 máy vật lý vào cùng một Router LAN / Wi-Fi nội bộ (**tắt AP/Client Isolation**). Mọi chương trình đều tự bật `java.net.preferIPv4Stack=true`.
3. **Mở tường lửa Windows (chạy PowerShell bằng quyền `Run as Administrator` trên các máy):**
   ```powershell
   .\scripts\setup_receiver_C.ps1
   ```
   *(Hoặc chạy lẻ bằng `netsh`: mở Inbound cho `UDP 5070`, `UDP 5071` và `TCP 5072`).*
4. **Chọn đúng `NetworkInterface`:** Đối chiếu IPv4 thật từ `ipconfig` và chọn đúng card Wi-Fi/Ethernet LAN vật lý (tránh chọn VirtualBox Host-Only `192.168.56.1`, VMware, WSL hay VPN).

---

## 4. Hướng dẫn biên dịch dự án

### 4.1. Dự án chính chuẩn `M071` (Maven / Script PowerShell)
- **Cách 1 (Script nhanh không cần cài Maven):**
  ```powershell
  .\scripts\build.ps1
  ```
- **Cách 2 (Maven CLI):**
  ```bash
  mvn clean compile
  ```
- **Cách 3 (Apache NetBeans):** `File → Open Project...` → chọn thư mục gốc `BAI08-NHOM07-SRC` → nhấn **Clean and Build** (`Shift + F11`).

### 4.2. Phiên bản giao diện Java Swing (`BT03_MulticastFileDist-v2`)
- **Trên Apache NetBeans:** `File → Open Project...` → chọn thư mục `BT03_MulticastFileDist-v2/BT03_MulticastFileDist` → nhấn **Clean and Build**.
- **Hoặc bằng dòng lệnh `javac`:**
  ```powershell
  New-Item -ItemType Directory -Force BT03_MulticastFileDist-v2\BT03_MulticastFileDist\build\classes | Out-Null
  javac -encoding UTF-8 --release 11 -d BT03_MulticastFileDist-v2\BT03_MulticastFileDist\build\classes (Get-ChildItem BT03_MulticastFileDist-v2\BT03_MulticastFileDist\src\bt03_multicast\*.java | ForEach-Object FullName)
  ```

---

## 5. Hướng dẫn chạy từng chương trình

### 5.1. Chương trình 1: Máy nhận Multicast – `ReceiverApp` (`MulticastReceiver`)
Chạy trên **Máy B, Máy C, Máy D** (khởi động trước Sender ở kịch bản thường, hoặc khởi động khi Sender đạt ~`50%` ở kịch bản vào muộn `TC02`):
```powershell
java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.receiver.ReceiverApp
```
- **Các bước nhập trên Console:**
  1. Chọn số thứ tự card mạng Wi-Fi/LAN thật từ danh sách.
  2. Chọn thư mục lưu tệp nhận được (`Enter` = `output/`, tệp lưu thành `output/received_<fileName>`).
  3. Bật gửi `NACK` unicast về `IP_Sender:5071` với thời gian chờ ngẫu nhiên `50–300 ms` (`Enter` = `y`).
  4. Nhập tên tệp log CSV trong `logs/` (`Enter` = `logs/receiver_mayB.csv`; trên Máy C đặt `receiver_mayC.csv`).
- **Kiểm tra đã gia nhập nhóm Multicast `239.255.7.1`:** Mở cửa sổ PowerShell thứ hai chạy `.\scripts\show_joins.ps1` (hoặc `netsh interface ipv4 show joins`).
- **Cơ chế nổi bật:** Tự nâng bộ đệm socket lên `4 MB`; đệm tối đa `2.048` khối `DATA` đến sớm (`earlyChunkBuffer`) trước khi bắt được `FILE_INFO`; ghi trực tiếp qua `RandomAccessFile` + `BitSet`; tự kiểm tra `SHA-256` và tự gọi `leaveGroup()` khi đủ `100%` khối (hoặc khi nhấn `Enter` dừng).

### 5.2. Chương trình 2: Máy phát Multicast – `SenderApp` (`MulticastSender`)
Chạy trên **Máy A**:
```powershell
java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.sender.SenderApp
```
- **Các bước nhập trên Console:**
  1. Chọn số thứ tự card mạng Wi-Fi/LAN thật.
  2. Nhập đường dẫn tệp `>= 20 MB` (hoặc nhấn `Enter` để tự tạo tệp chuẩn `test_20mb.bin` = `20.971.520 byte`, `20.480` khối × `1.024 byte`, `SHA-256 = 8198f87f...fcde485a`).
  3. Nhập tốc độ gửi `gói/giây` (mặc định `1000`, hoặc `2000 / 4000 / 8000 / 16000` khi đo ngưỡng mất gói `TC05`).
  4. Nhập `TTL` (`1` = cùng LAN, `0` = chỉ nội bộ máy khi test lỗi `TC08`).
  5. Chọn bật nhận `NACK` phát bù (`y` / `n`) và số vòng phát carousel (`0` = lặp tới khi nhấn `Enter` dừng).
  6. Kết quả từng vòng tự động lưu vào `logs/sender_run_<yyyyMMdd_HHmmss>.csv`.

### 5.3. Chương trình 3: Đối chứng truyền tệp tuần tự qua TCP – `TcpBenchmark`
- **Trên từng máy nhận (Máy B, C, D) – mở cổng TCP `5072`:**
  ```powershell
  java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark server 5072 received_tcp
  ```
- **Trên máy gửi (Máy A) – chạy tự động 3 lần cho lần lượt 1, 2, 3 máy và tính trung bình:**
  ```powershell
  .\scripts\run_tcp_benchmark.ps1 -Hosts 192.168.1.11:5072,192.168.1.12:5072,192.168.1.13:5072 -Runs 3
  .\scripts\summarize_results.ps1
  ```
  *(Kết quả lưu vào `logs/tcp_benchmark.csv`; thời gian được đo bằng `System.nanoTime()` đến khi máy nhận ghi xong tệp và phản hồi `1 byte ACK`).*

### 5.4. Chương trình 4: Công cụ bắn gói sai định danh – `BadPacketTester`
Chạy khi `ReceiverApp` đang nhận tệp để kiểm chứng bộ lọc `M071` (`TC07`):
```powershell
# Bắn mặc định 20 gói giả mã X071 tới 239.255.7.1:5070
java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.BadPacketTester

# Bắn 30 gói hỗn hợp sai mã (X071, m071, M072) và gói cắt cụt 3 byte (SHORT) qua card LAN cụ thể
java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.BadPacketTester 239.255.7.1 5070 30 50 192.168.1.10 X071,m071,M072,SHORT
```
Các nhánh thành viên (`feat/core-sender-duy`, `feat/receiver-khiem`, `feat/benchmark-test-phi`, `docs/report-hoang`) được kiểm tra biên dịch sạch (`mvn compile`) trước khi tạo Pull Request và gộp vào `main`.

---

## 8. Phiên bản giao diện Swing GUI (`BT03_MulticastFileDist-v2`) & Lưu ý đa nền tảng (1 macOS + 3 Windows)

Ngoài bản Maven CLI ở thư mục gốc, nhánh `main` còn tích hợp bản giao diện Swing trực quan trong `BT03_MulticastFileDist-v2/BT03_MulticastFileDist/` (mở trực tiếp trên Apache NetBeans), đã được chuẩn hóa đầy đủ:
- Mọi gói `META`, `DATA`, `NACK` đều bắt đầu bằng 4 byte định danh **`M071`**; gói sai định danh bị loại bỏ và ghi log `[DROP_BAD_ID]` trực tiếp trên giao diện.
- Điền sẵn tham số Nhóm 07 (`239.255.7.1`, `5070`, `5071`, `1024`, `TTL = 1` chỉnh trực tiếp trên UI).
- Tự động xuất log CSV vào `logs/sender_gui_*.csv` và `logs/receiver_gui_*.csv`.
- Bổ sung sẵn `TcpReceiver.java` chạy trên máy nhận Windows/macOS để đối chứng TCP với nút `"Chạy đối chứng TCP"` hoặc `TcpBenchmark.java`.
- Tự động bật `-Djava.net.preferIPv4Stack=true` và lọc đúng card IPv4 hỗ trợ multicast (`!isLoopback() && supportsMulticast()`) để chạy thông suốt giữa **1 máy macOS (`en0`)** và **3 máy Windows (Wi-Fi/Ethernet)** trong cùng mạng LAN.

Biên dịch & chạy nhanh bản Swing GUI từ Terminal (macOS/Linux/Windows):
```bash
cd BT03_MulticastFileDist-v2/BT03_MulticastFileDist
mkdir -p build/classes
javac -encoding UTF-8 --release 11 -d build/classes src/bt03_multicast/*.java
# Máy gửi (macOS / Windows):
java -Djava.net.preferIPv4Stack=true -cp build/classes bt03_multicast.SenderFrame
# Máy nhận (3 máy Windows / macOS):
java -Djava.net.preferIPv4Stack=true -cp build/classes bt03_multicast.ReceiverFrame
# Máy nhận TCP cho phần đối chứng:
java -Djava.net.preferIPv4Stack=true -cp build/classes bt03_multicast.TcpReceiver 5072 received_tcp
```
