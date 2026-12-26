# BAI08-NHOM07-SRC – Phân phối tệp đồng thời qua UDP Multicast (BT03)

- **Môn học:** Lập trình mạng máy tính – Bài 08 (UDP Multicast)
- **Nhóm:** 07 | **Lớp:** 23DTHE4
- **Đề bài:** BT03 – Phân phối tệp đồng thời qua multicast
- **Tham số Nhóm 07:** IP `239.255.7.1` | Port Multicast `5070` | Port Unicast NACK `5071` | Định danh `M071` | `TTL = 1` | Mất gói kiểm thử `10%`

## 1. Cấu trúc dự án (Apache NetBeans – Java with Maven, Java SE 11+)

```text
BAI08-NHOM07-SRC/
├── pom.xml                                        # Cấu hình Maven thuần Java SE 11+ (không dùng thư viện ngoài)
├── PROTOCOL.md                                    # Đặc tả giao thức gói tin M071
├── README.md                                      # Hướng dẫn cài đặt, biên dịch và chạy
├── DEVLOG.md                                      # Nhật ký quá trình phát triển
├── logs/                                          # Lưu file CSV log kiểm thử
└── src/main/java/com/nhom07/multicast/
    ├── core/                                      # [Duy] Cấu hình, codec gói tin, tiện ích mạng & SHA-256
    │   ├── ProtocolConfig.java
    │   ├── NetworkUtils.java
    │   └── PacketCodec.java
    ├── sender/                                    # [Duy] Chương trình phát tệp (carousel, điều tốc, phát bù NACK)
    │   ├── MulticastSender.java
    │   └── SenderApp.java
    ├── receiver/                                  # [Khiêm] Chương trình nhận tệp, ghép khối, SHA-256, gửi NACK
    │   └── ReceiverApp.java
    └── benchmark/                                 # [Phi] Benchmark TCP 1-2-3 máy & tool test gói sai định danh
        ├── TcpBenchmark.java
        └── BadPacketTester.java
```

## 2. Mở và chạy trên Apache NetBeans

1. Clone kho Git về máy:
   ```bash
   git clone https://github.com/meNoobSingle123/Bai8_LTMMT.git BAI08-NHOM07-SRC
   ```
2. Mở **Apache NetBeans** → chọn **File → Open Project...** → chọn thư mục `BAI08-NHOM07-SRC`.
3. Nhấn **Build** (biểu tượng búa) hoặc chạy dòng lệnh:
   ```bash
   mvn compile
   ```
4. Chạy **Sender**:
   - Trong NetBeans: chuột phải `SenderApp.java` → **Run File** (`Shift + F6`).
   - Hoặc bằng terminal:
     ```bash
     java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.sender.SenderApp
     ```
5. Chạy **Receiver** (sau khi Khiêm hoàn thiện):
   - Chuột phải `ReceiverApp.java` → **Run File** (`Shift + F6`).
   - Hoặc bằng terminal:
     ```bash
     java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.receiver.ReceiverApp
     ```

## 3. Quy trình Git cho 4 thành viên

Mỗi thành viên cấu hình đúng tên/email cá nhân trước khi commit:
```bash
git config user.name "Ho Ten Cua Ban"
git config user.email "email_cua_ban@example.com"
```

- **Đỗ Mạnh Duy (Core + Sender):** `main`, `feat/core-sender-duy`
- **Khiêm (Receiver):** `git checkout -b feat/receiver-khiem`
- **Phi (TCP Benchmark + BadPacketTester + Logs):** `git checkout -b feat/benchmark-test-phi`
- **Hoàng (README + DEVLOG + Báo cáo):** `git checkout -b docs/report-hoang`

## 4. Lưu ý môi trường khi chạy 3 máy LAN

- Mở Firewall cho Java hoặc mở cổng UDP `5070` và `5071`:
  ```cmd
  netsh advfirewall firewall add rule name="BAI08-M07-MCAST" dir=in action=allow protocol=UDP localport=5070
  netsh advfirewall firewall add rule name="BAI08-M07-NACK" dir=in action=allow protocol=UDP localport=5071
  ```
- Nếu máy có nhiều card mạng (Wi-Fi, VirtualBox, VPN), luôn chọn đúng card Wi-Fi/LAN trong menu chọn `NetworkInterface` khi chạy.
- Khuyến nghị thêm cờ JVM `-Djava.net.preferIPv4Stack=true` để tránh xung đột IPv6 trên Windows/macOS.
