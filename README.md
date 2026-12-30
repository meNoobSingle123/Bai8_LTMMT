# BAI08-NHOM07-SRC – Phân phối tệp đồng thời qua UDP Multicast (BT03)

- **Môn học:** Lập trình mạng máy tính – Bài 08 (Lập trình UDP Multicast)
- **Nhóm:** `07` | **Lớp:** `23DTHE4`
- **Đề được giao:** **BT03 – Phân phối tệp đồng thời qua multicast** (`(07 % 5) + 1 = 3`)
- **Kho mã nguồn Git:** https://github.com/meNoobSingle123/Bai8_LTMMT.git

---

## 1. Tham số bắt buộc của Nhóm 07 & Phân công thành viên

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
| Thứ tự byte (Byte Order) | **Big-Endian** | Chuẩn `java.nio.ByteBuffer` (Network Byte Order) |
| Tỉ lệ mất gói giả lập (`clumsy`) | `10%` | `5% × ((7 mod 3) + 1)` |

### 1.2. Danh sách thành viên & nhánh Git phụ trách

| STT | Họ và tên | MSSV | Nhánh Git | Module / Công việc phụ trách | Tỉ lệ |
| :-: | :--- | :---: | :--- | :--- | :---: |
| 01 | **Đỗ Mạnh Duy** | `2380600329` | `main`, `feat/core-sender-duy` | Thiết kế `PROTOCOL.md`; gói `core` (`ProtocolConfig`, `NetworkUtils`, `PacketCodec`); gói `sender` (`MulticastSender`, `SenderApp`) | 25% |
| 02 | **Nguyễn Hoàng Khiêm** | `2380614745` | `feat/receiver-khiem` | Gói `receiver` (`ReceiverApp`): tham gia nhóm, ghép khối `RandomAccessFile`, gửi `NACK` dải khối thiếu, kiểm chứng `SHA-256` | 25% |
| 03 | **Nguyễn Bùi Minh Phi** | `2380601665` | `feat/benchmark-test-phi` | Gói `benchmark` (`TcpBenchmark`, `BadPacketTester`), bộ script tự động `scripts/*.ps1`, đo đạc & xuất số liệu CSV | 25% |
| 04 | **Nguyễn Phan Việt Hoàng** | `2380600732` | `docs/report-hoang` | Biên soạn `README.md`, `DEVLOG.md`, kịch bản kiểm thử 8 TC (`docs/TEST_SCENARIOS.md`), báo cáo `BAI08-NHOM07.docx`/`.pdf`, slide & demo | 25% |

---

## 2. Cấu trúc thư mục dự án

Dự án tuân thủ chuẩn **Java with Maven** trên **Apache NetBeans** (thuần **Java SE 11+**, không sử dụng bất kỳ thư viện ngoài nào cho multicast/streaming):

```text
BAI08-NHOM07-SRC/
├── pom.xml                                        # Cấu hình Maven (Java SE 11, UTF-8)
├── PROTOCOL.md                                    # Đặc tả chi tiết giao thức ứng dụng M071
├── README.md                                      # Hướng dẫn cài đặt, biên dịch & chạy từng chương trình
├── DEVLOG.md                                      # Nhật ký quá trình phát triển + lỗi & cách khắc phục
├── docs/
│   ├── TEST_SCENARIOS.md                          # Bảng 8 kịch bản kiểm thử (kèm Kết quả mong đợi)
│   └── DEMO_SCRIPT_7MIN.md                        # Kịch bản quay Video demo (~7 phút) & trình bày tại lớp
├── logs/                                          # Thư mục lưu tệp CSV kết quả chạy & đo kiểm thử
└── src/main/java/com/nhom07/multicast/
    ├── core/                                      # [Đỗ Mạnh Duy] Hằng số, tiện ích mạng/SHA-256, bộ mã hóa gói M071
    │   ├── ProtocolConfig.java
    │   ├── NetworkUtils.java
    │   └── PacketCodec.java
    ├── sender/                                    # [Đỗ Mạnh Duy] Phát tệp nhiều vòng (carousel), điều tốc, phát bù NACK
    │   ├── MulticastSender.java
    │   └── SenderApp.java
    ├── receiver/                                  # [Nguyễn Hoàng Khiêm] Nhận multicast, RandomAccessFile, gửi NACK, SHA-256
    │   └── ReceiverApp.java
    └── benchmark/                                 # [Nguyễn Bùi Minh Phi] Đối chứng TCP 1-2-3 máy & kiểm thử gói sai mã M071
        ├── TcpBenchmark.java
        └── BadPacketTester.java
```

---

## 3. Yêu cầu hệ thống & Chuẩn bị môi trường 3 máy LAN

1. **Phần mềm cần cài đặt:**
   - **JDK 11 trở lên** (khuyến nghị JDK 17 hoặc JDK 21 LTS). Kiểm tra bằng `java -version` và `javac -version`.
   - **Apache NetBeans IDE** (phiên bản 12.x – 22+) hoặc **Apache Maven** (`mvn -v`).
   - Công cụ kiểm thử trên máy nhận: **Wireshark** (bắt gói `M071`, `NACK`, `IGMP`) và **clumsy** (chạy quyền Administrator trên Windows để giả lập mất gói tầng mạng `10%`).
2. **Kết nối mạng LAN:**
   - Tối thiểu **3 máy vật lý** kết nối vào cùng một mạng LAN nội bộ (Switch dây hoặc Router Wi-Fi / Hotspot cá nhân **không bật AP/Client Isolation**).
   - Luôn truyền cờ `-Djava.net.preferIPv4Stack=true` (các lớp `main` của nhóm đã tự động thiết lập cờ này) để tránh lỗi socket IPv6 trên Windows/macOS.
3. **Mở tường lửa (Windows Defender Firewall) trên các máy tham gia:**
   Chạy **Command Prompt / PowerShell (Run as Administrator)** trên từng máy để mở cổng UDP `5070` (Multicast Data), UDP `5071` (Unicast NACK) và TCP `5072` (TCP Benchmark):
   ```powershell
   netsh advfirewall firewall add rule name="BAI08-M07-MCAST" dir=in action=allow protocol=UDP localport=5070
   netsh advfirewall firewall add rule name="BAI08-M07-NACK"  dir=in action=allow protocol=UDP localport=5071
   netsh advfirewall firewall add rule name="BAI08-M07-TCP"   dir=in action=allow protocol=TCP localport=5072
   ```
4. **Chọn đúng Card mạng (`NetworkInterface`):**
   - Nếu máy cài VirtualBox, VMware, Docker, WSL hoặc VPN (Radmin/Tailscale/ZeroTier), tuyệt đối **không chọn card ảo**. Hãy đối chiếu IP từ lệnh `ipconfig` (Windows) hoặc `ip addr` (Linux) và chọn đúng số thứ tự card **Wi-Fi / Ethernet LAN thật** trong menu khi khởi động chương trình.

---

## 4. Hướng dẫn biên dịch dự án

### Cách 1: Biên dịch trên Apache NetBeans (Khuyến nghị)
1. Mở **Apache NetBeans** → chọn **File → Open Project...** → trỏ tới thư mục `BAI08-NHOM07-SRC`.
2. Chuột phải vào tên dự án **`BAI08-NHOM07-SRC`** → chọn **Clean and Build** (hoặc nhấn `Shift + F11`).

### Cách 2: Biên dịch bằng dòng lệnh Maven
Mở Terminal / PowerShell tại thư mục gốc của dự án và chạy:
```bash
mvn clean compile
```

### Cách 3: Biên dịch thuần `javac` (khi máy không cài sẵn Maven CLI)
Trên **Windows PowerShell**:
```powershell
New-Item -ItemType Directory -Force target\classes | Out-Null
$files = Get-ChildItem -Recurse src\main\java -Filter *.java | ForEach-Object { $_.FullName }
javac -encoding UTF-8 --release 11 -d target\classes $files
```
Trên **Linux / macOS**:
```bash
mkdir -p target/classes
javac -encoding UTF-8 --release 11 -d target/classes $(find src/main/java -name "*.java")
```

---

## 5. Hướng dẫn chạy từng chương trình

Dự án gồm **4 chương trình thực thi độc lập** tương ứng với 4 lớp có hàm `main()`:

### 5.1. Chương trình 1: Máy nhận tệp Multicast – `ReceiverApp` (Chạy trên Máy B, Máy C, Máy D)

> **Lưu ý:** Trong kịch bản chuẩn, khởi động `ReceiverApp` trên các máy nhận trước để gia nhập nhóm `239.255.7.1:5070` (riêng kịch bản máy vào muộn ở 50% tiến độ thì khởi động `ReceiverApp` sau khi `SenderApp` đã phát được một nửa vòng 1).

- **Chạy trên NetBeans:** Mở `com.nhom07.multicast.receiver.ReceiverApp` → nhấn `Shift + F6` (**Run File**).
- **Chạy bằng Terminal / PowerShell:**
  ```powershell
  java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.receiver.ReceiverApp
  ```
- **Thao tác & kiểm chứng khi chạy:**
  1. Chọn số thứ tự card mạng LAN/Wi-Fi thật từ danh sách liệt kê.
  2. Chọn thư mục lưu tệp nhận được (hoặc nhấn `Enter` dùng mặc định `received_files/`).
  3. Mở cửa sổ terminal khác trên máy nhận để xác nhận hệ điều hành đã đăng ký nhóm Multicast `239.255.7.1`:
     - **Windows:** `netsh interface ipv4 show joins`
     - **Linux:** `ip maddr show`
     - **macOS:** `netstat -g`
  4. Chương trình tự bắt gói `FILE_INFO` định kỳ, ghi từng khối đúng vị trí qua `RandomAccessFile`, hiển thị `%` tiến độ và số khối còn thiếu, tự động gom dải khối thiếu gửi `NACK` unicast (có chờ ngẫu nhiên `50–300 ms`) về cổng `5071` của máy gửi, đối chiếu `SHA-256` khi nhận đủ 100% khối và xuất tệp log vào `logs/`.

---

### 5.2. Chương trình 2: Máy phát tệp Multicast – `SenderApp` (Chạy trên Máy A)

- **Chạy trên NetBeans:** Mở `com.nhom07.multicast.sender.SenderApp` → nhấn `Shift + F6` (**Run File**) hoặc nhấn `F6` (**Run Project**).
- **Chạy bằng Terminal / PowerShell:**
  ```powershell
  java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.sender.SenderApp
  ```
- **Các bước nhập tham số tương tác trên Console:**
  1. **Chọn card mạng (`NetworkInterface`):** Nhập số thứ tự card LAN/Wi-Fi đang kết nối với các máy nhận (`Enter = 0`).
  2. **Đường dẫn tệp cần phát:** Nhập đường dẫn tệp bất kỳ có dung lượng `>= 20 MB`, hoặc nhấn **`Enter`** để chương trình tự sinh tệp nhị phân mẫu tất định `test_20mb.bin` (`20 MB = 20.971.520 byte`, `20.480` khối × `1.024 byte`).
  3. **Tốc độ gửi (`gói/giây`):** Nhấn `Enter` để dùng mặc định `1000` gói/giây (~`8,34 Mbps`), hoặc nhập mức tốc độ cần thử nghiệm (`2000`, `4000`, `8000`, `16000`...) khi đo ngưỡng mất gói.
  4. **`TTL` (Time-To-Live):** Nhấn `Enter` để dùng mặc định `1` (phạm vi LAN), hoặc nhập `0` khi chạy kịch bản kiểm thử giới hạn gói trong cùng một máy (`TC08`).
  5. **Bật nhận `NACK` phát bù (`y/n`):** Nhấn `Enter` (`y`) để mở luồng lắng nghe `UDP 5071` và ưu tiên phát bù các khối thiếu; nhập `n` khi đo đối chứng chỉ dùng vòng lặp carousel hoặc khi đo ngưỡng mất gói.
  6. **Số vòng phát carousel:** Nhập `0` (`Enter`) để phát lặp liên tục cho đến khi nhấn `Enter` dừng, hoặc nhập số vòng cố định (ví dụ `1`, `3`, `5`).
- **Kết quả xuất ra:** Màn hình hiển thị `File ID`, mã băm `SHA-256` gốc, tiến độ từng vòng, số gói `NACK` nhận được, tổng số khối phát bù và tự động lưu log CSV tại `logs/sender_run_<yyyyMMdd_HHmmss>.csv`.

---

### 5.3. Chương trình 3: Đối chứng truyền tệp tuần tự qua TCP – `TcpBenchmark`

Dùng cho yêu cầu nâng cao BT03: đo tổng thời gian gửi tuần tự cùng một tệp `>= 20 MB` qua TCP tới **1, 2 và 3 máy nhận** để so sánh với UDP Multicast. Thời gian mỗi máy được đo chính xác bằng `System.nanoTime()` cho tới khi máy nhận ghi đủ dữ liệu xuống đĩa và phản hồi `1 byte ACK`.

1. **Bước 1 – Trên từng máy nhận (Máy B, Máy C, Máy D), bật TCP Server lắng nghe cổng `5072`:**
   ```powershell
   java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark server 5072 received_tcp
   ```
2. **Bước 2 – Trên máy gửi (Máy A), chạy TCP Client gửi tuần tự tới 1, 2, rồi 3 máy:**
   ```powershell
   # Gửi tới 1 máy nhận:
   java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark client auto 192.168.1.11:5072

   # Gửi tuần tự tới 2 máy nhận:
   java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark client auto 192.168.1.11:5072 192.168.1.12:5072

   # Gửi tuần tự tới 3 máy nhận:
   java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark client auto 192.168.1.11:5072 192.168.1.12:5072 192.168.1.13:5072
   ```
   *(Tham số `auto` sử dụng chính tệp `test_20mb.bin` 20 MB của `SenderApp`; kết quả tự động nối vào `logs/tcp_benchmark.csv`).*

---

### 5.4. Chương trình 4: Kiểm thử bắn gói sai mã định danh – `BadPacketTester`

Dùng để kiểm chứng quy tắc bắt buộc: mọi gói UDP không bắt đầu bằng đúng 4 byte ASCII `"M071"` (hoặc ngắn hơn 5 byte) đều phải bị loại bỏ ngay và ghi log cảnh báo mà không làm gián đoạn phiên nhận tệp.

- **Chạy mặc định (bắn 20 gói giả mã `X071` vào `239.255.7.1:5070`):**
  ```powershell
  java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.BadPacketTester
  ```
- **Chạy nâng cao (chỉ định IP card mạng gửi và bắn hỗn hợp nhiều loại gói lỗi `X071`, `m071`, `M072`, gói cắt cụt `SHORT` 3 byte):**
  ```powershell
  java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.benchmark.BadPacketTester 239.255.7.1 5070 30 50 192.168.1.10 X071,m071,M072,SHORT
  ```
  *Cú pháp tham số:* `[groupIp] [port] [count] [intervalMs] [localIp|-] [danh_sach_id_phan_tach_dau_phay]`.
- **Quan sát kết quả:** Trên console của `ReceiverApp` (hoặc `SenderApp` nếu bắn vào cổng `5071`) sẽ xuất hiện các dòng log `[DROP_BAD_ID]` (kèm thời gian ISO-8601, `IP:cổng` nguồn, chuỗi nhận được và mã hex) hoặc `[DROP_SHORT_PACKET]`; tiến trình nhận tệp không bị crash và kết quả `SHA-256` cuối cùng vẫn khớp 100%.

---

## 6. Hướng dẫn tạo mất gói 10% (`clumsy`) & bắt gói `Wireshark`

### 6.1. Giả lập mất gói `10%` ở tầng mạng bằng `clumsy` (Windows)
1. Mở **`clumsy.exe`** bằng quyền **Run as Administrator** trên một máy nhận (ví dụ **Máy C**).
2. Nhập ô **Filter** chỉ tác động lên luồng dữ liệu multicast cổng `5070` (để không làm rớt luồng phản hồi `NACK` cổng `5071`):
   ```text
   udp.DstPort == 5070
   ```
3. Tích chọn **Drop**, đặt `Chance (%)` = **`10.0`** (đúng công thức Nhóm 07: `5% × ((7 mod 3) + 1) = 10%`), các ô khác bỏ tích.
4. Nhấn **Start** trước khi Máy A phát tệp; sau khi đo xong nhấn **Stop**.

### 6.2. Các bộ lọc hiển thị (`Display Filter`) trên `Wireshark`
- Xem luồng gói `FILE_INFO` và `DATA` của Nhóm 07 (kiểm tra 4 byte đầu `4d 30 37 31` = `"M071"`):
  ```text
  ip.dst == 239.255.7.1 && udp.port == 5070
  ```
- Xem gói yêu cầu phát bù `NACK` gửi unicast về Máy A:
  ```text
  udp.port == 5071
  ```
- Xem bản tin gia nhập / rời nhóm Multicast ở tầng mạng (`IGMPv2/v3 Membership Report` / `Leave Group`):
  ```text
  igmp
  ```

---

## 7. Quy trình làm việc với Git của Nhóm 07

Mỗi thành viên cấu hình đúng họ tên và email cá nhân trước khi tạo commit trên nhánh phụ của mình:
```bash
git config user.name "Ho Ten Thanh Vien"
git config user.email "mssv@student.hutech.edu.vn"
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
