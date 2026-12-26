# PROTOCOL.md – Đặc tả giao thức ứng dụng (Nhóm 07 – BT03)

## 1. Tham số bắt buộc của Nhóm 07

| Tham số | Giá trị | Ghi chú |
| :--- | :--- | :--- |
| Đề bài | **BT03 – Phân phối tệp đồng thời qua multicast** | `(07 % 5) + 1 = 3` |
| Địa chỉ nhóm multicast | `239.255.7.1` | `239.255.<mã nhóm>.1` |
| Cổng multicast | `5070` | `5000 + 10 × 7` |
| Cổng phản hồi unicast (NACK) | `5071` | `cổng multicast + 1` |
| Mã định danh gói (4 byte ASCII) | `M071` | `"M" + "07" + "1"` (phiên bản 1) |
| TTL mặc định | `1` | Phạm vi mạng LAN cục bộ |
| Tỉ lệ mất gói giả lập kiểm thử | `10%` | `5% × ((7 mod 3) + 1)` |
| Kích thước khối dữ liệu tối đa | `1024 byte` | Tổng gói DATA tối đa `1043 byte < MTU 1500` |
| Thứ tự byte (Byte Order) | **Big-Endian** | Chuẩn `java.nio.ByteBuffer` (Network Byte Order) |

> **Quy tắc kiểm tra định danh:** Mọi gói tin đến trên cổng `5070` hoặc `5071` đều phải có 4 byte đầu khớp chính xác ASCII `"M071"`. Mọi gói sai định danh phải bị **loại bỏ ngay** và **ghi log** (thời gian, IP:cổng nguồn, 4 byte nhận được).

---

## 2. Sơ đồ thành phần và luồng dữ liệu

```text
+-------------------------------------------------------------------+
|                     MÁY A - SENDER (MulticastSender)              |
|  - Luồng 1 (Carousel): đọc file >= 20 MB, cắt khối <= 1024 B      |
|      + Phát định kỳ FILE_INFO (mỗi 1s)  ---> 239.255.7.1:5070     |
|      + Phát DATA theo tốc độ (gói/s)    ---> 239.255.7.1:5070     |
|  - Luồng 2 (NACK Listener): nghe UDP    <--- Unicast :5071        |
|      + Gộp các dải khối thiếu, ưu tiên phát bù lên 239.255.7.1    |
+-------------------------------------------------------------------+
                 |                                   ^
                 | UDP Multicast (239.255.7.1:5070)  | UDP Unicast (IP_A:5071)
                 | [FILE_INFO, DATA]                 | [NACK ranges + chờ ngẫu nhiên]
        +--------+------------------+                |
        v                           v                |
+-----------------------+   +-----------------------+
| MÁY B - RECEIVER 1    |   | MÁY C - RECEIVER 2    |
| (MulticastReceiver)   |   | (MulticastReceiver    |
| - joinGroup(5070)     |   |  + clumsy Drop 10%)   |
| - RandomAccessFile    |   | - joinGroup(5070)     |
| - Kiểm tra SHA-256    |   | - RandomAccessFile    |
| - Gửi NACK -> :5071   |   | - Kiểm tra SHA-256    |
+-----------------------+   +-----------------------+
```

---

## 3. Định dạng các loại gói tin

### 3.1. Gói `FILE_INFO` (Type = `1`) – Gửi Multicast tới `239.255.7.1:5070`
Phát định kỳ (mặc định mỗi `1000 ms`) để các máy nhận vào giữa chừng (ví dụ lúc Sender đã phát 50%) vẫn nhận được thông tin khởi tạo tệp và mã kiểm tra toàn vẹn.

| STT | Trường | Số byte | Kiểu | Ý nghĩa |
| :---: | :--- | :---: | :--- | :--- |
| 1 | `magic` | 4 | ASCII | `"M071"` – Định danh Nhóm 07, phiên bản 1 |
| 2 | `type` | 1 | `byte` | `1` (`TYPE_FILE_INFO`) |
| 3 | `fileId` | 4 | `int` | Mã định danh phiên truyền tệp |
| 4 | `fileSize` | 8 | `long` | Tổng kích thước tệp gốc (byte) |
| 5 | `chunkSize` | 2 | `short` | Kích thước chuẩn mỗi khối dữ liệu (`<= 1024`) |
| 6 | `totalChunks` | 4 | `int` | Tổng số khối của tệp (`ceil(fileSize / chunkSize)`) |
| 7 | `sha256` | 32 | `byte[32]` | Mã băm SHA-256 của tệp gốc |
| 8 | `fileNameLen` | 2 | `short` | Độ dài tên tệp theo UTF-8 (byte) |
| 9 | `fileName` | `n` | UTF-8 | Tên tệp gốc |

*Tổng kích thước:* `57 + n` byte.

### 3.2. Gói `DATA` (Type = `2`) – Gửi Multicast tới `239.255.7.1:5070`
Chứa dữ liệu của một khối trong tệp.

| STT | Trường | Số byte | Kiểu | Ý nghĩa |
| :---: | :--- | :---: | :--- | :--- |
| 1 | `magic` | 4 | ASCII | `"M071"` – Định danh Nhóm 07, phiên bản 1 |
| 2 | `type` | 1 | `byte` | `2` (`TYPE_DATA`) |
| 3 | `fileId` | 4 | `int` | Mã định danh phiên truyền tệp |
| 4 | `chunkIndex` | 4 | `int` | Chỉ số khối (`0` đến `totalChunks - 1`) |
| 5 | `totalChunks` | 4 | `int` | Tổng số khối của tệp |
| 6 | `dataLen` | 2 | `short` | Số byte dữ liệu thực tế (`1 .. 1024`) |
| 7 | `payload` | `dataLen` | `byte[]` | Nội dung nhị phân của khối dữ liệu |

*Tổng kích thước:* `19 + dataLen` byte (tối đa `1043 byte`, tránh phân mảnh IP).

### 3.3. Gói `NACK` (Type = `3`) – Gửi Unicast từ Receiver tới `IP_Sender:5071`
Receiver gom các chỉ số khối còn thiếu thành các dải liên tiếp `[startChunk, endChunk]` (ví dụ `120–135`), chờ ngẫu nhiên `50–300 ms` rồi gửi về cổng unicast `5071` của Sender.

| STT | Trường | Số byte | Kiểu | Ý nghĩa |
| :---: | :--- | :---: | :--- | :--- |
| 1 | `magic` | 4 | ASCII | `"M071"` – Định danh Nhóm 07, phiên bản 1 |
| 2 | `type` | 1 | `byte` | `3` (`TYPE_NACK`) |
| 3 | `fileId` | 4 | `int` | Mã định danh phiên truyền tệp |
| 4 | `rangeCount` | 2 | `short` | Số lượng dải khối thiếu trong gói (tối đa `150`) |
| 5 | `ranges` | `8 × rangeCount` | `(int, int)[]` | Danh sách cặp `[startChunk, endChunk]` (gồm cả 2 đầu) |

*Tổng kích thước:* `11 + 8 × rangeCount` byte (tối đa `1211 byte`).
