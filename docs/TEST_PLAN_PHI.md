# Phần kiểm thử & đối chứng – Phi (branch `feat/benchmark-test-phi`)

Nhóm 07: group `239.255.7.1`, UDP data `5070`, NACK `5071`, định danh `M071`, mất gói giả lập `10%`.
Code: `src/main/java/com/nhom07/multicast/benchmark/` (`TcpBenchmark`, `BadPacketTester`). Script: `scripts/`. Mẫu ghi kết quả: `logs/template_*.csv`.

## 0. Biên dịch
```powershell
.\scripts\build.ps1        # javac -> target\classes (hoặc: mvn compile)
```

## 1. TcpBenchmark – đối chứng TCP tuần tự
Trên mỗi máy nhận (B, C, D):
```powershell
java -cp target\classes com.nhom07.multicast.benchmark.TcpBenchmark server 5072
```
Trên máy gửi (tệp `auto` = `test_20mb.bin`, 20 MB; hoặc truyền đường dẫn tệp ≥ 20 MB):
```powershell
.\scripts\run_tcp_benchmark.ps1 -Hosts 192.168.1.11:5072,192.168.1.12:5072,192.168.1.13:5072 -Runs 3
.\scripts\summarize_results.ps1     # trung bình theo số máy
```
Kết quả: `logs/tcp_benchmark.csv` (`timestamp,file_name,file_size_bytes,num_receivers,elapsed_seconds,throughput_mbps,per_host_seconds`).
Thời gian tính đến khi máy nhận ACK đã nhận đủ byte. Kỳ vọng: thời gian TCP tăng gần tuyến tính theo số máy, còn multicast gần như không đổi.

## 2. BadPacketTester – gói sai định danh
```powershell
java -cp target\classes com.nhom07.multicast.benchmark.BadPacketTester                       # 20 gói X071 tới 239.255.7.1:5070
java -cp target\classes com.nhom07.multicast.benchmark.BadPacketTester 239.255.7.1 5070 30 50 192.168.1.10 X071,m071,M072,SHORT
```
Tham số: `[group] [port] [count] [intervalMs] [localIp|-] [ids]`. Kỳ vọng ở Receiver/Sender: log `[DROP_BAD_ID]` (kèm IP nguồn, 4 byte nhận được) hoặc `[DROP_SHORT_PACKET]`, không crash, tệp vẫn đúng SHA-256.

## 3. Chuẩn bị Máy C (Windows – Admin)
```powershell
# PowerShell chạy bằng Run as Administrator
.\scripts\setup_receiver_C.ps1        # mở Firewall UDP 5070/5071 (+TCP 5072), chạy netsh interface ipv4 show joins
netsh interface ipv4 show joins       # sau khi Receiver join: phải thấy 239.255.7.1
```
**clumsy** (tải tại jagt.github.io/clumsy, chạy bằng Administrator):
- Filter: `udp.DstPort == 5070`
- Tích **Drop**, Chance = `10`%, các chức năng khác tắt, bấm **Start** trước khi Sender phát.
- Chỉ drop cổng 5070 nên NACK (5071) không bị ảnh hưởng. Muốn thử NACK cũng mất: `udp.DstPort == 5070 or udp.DstPort == 5071`.

## 4. Đo kiểm thử cùng nhóm (mỗi trường hợp ≥ 3 lần, lấy trung bình)
Tệp thử ≥ 20 MB, SHA-256 phải khớp sau mỗi lần. Sender hỏi tốc độ (gói/giây) và bật/tắt NACK khi chạy `SenderApp`.

### A. 0% vs 10% mất gói, NACK tắt/bật (`logs/template_loss_nack.csv`)
| Case | clumsy Drop | NACK | Kỳ vọng |
|------|-------------|------|---------|
| A1 | tắt (0%) | tắt | nhận đủ, SHA OK |
| A2 | bật 10% | **tắt** | thiếu khối, tệp không hoàn tất / SHA sai |
| A3 | bật 10% | **bật** | NACK bù đủ, SHA OK, thời gian dài hơn A1 |

Ghi: thời gian hoàn tất, số khối thiếu/gói rớt, số vòng NACK, SHA đúng/sai; tính trung bình 3 lần.

### B. Tăng tốc độ gửi tìm ngưỡng mất gói (`logs/template_rate_threshold.csv`)
Clumsy **tắt**, NACK **tắt**. Tăng dần tốc độ gửi: 1000 → 2000 → 4000 → 8000 → 16000 → không giới hạn (gói/giây), mỗi mức 3 lần. Ghi % khối thiếu ở Receiver. Ngưỡng = mức thấp nhất mà mất gói bắt đầu > 0% ổn định. Mbit/s ≈ pps × 1043 × 8 / 1e6.

### C. Wireshark (bắt trên Máy C, đúng card LAN/Wi-Fi)
Display filter:
```
ip.dst == 239.255.7.1 && udp.port == 5070
udp.port == 5071
igmp
```
Cần chụp: gói FILE_INFO/DATA (4 byte đầu `M071`) tới nhóm; gói NACK unicast 5071 (khi bật NACK + 10% loss); gói IGMP Membership Report khi Receiver Join/Leave; gói `X071` do BadPacketTester gửi.

### D. Gói lỗi
Khi Receiver đang chạy: chạy mục 2, chụp log `[DROP_BAD_ID]`.
