# Kiem tra may nhan da join nhom 239.255.7.1 chua (chay sau khi Receiver da join)
netsh interface ipv4 show joins | Select-String -Pattern "239\.255\.7\.1|Interface|Group"
Write-Host "`nNeu khong thay 239.255.7.1: Receiver chua Join, hoac Join nham card mang."
