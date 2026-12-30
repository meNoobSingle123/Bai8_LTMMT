# CHUAN BI MAY NHAN 2 (MAY C - Windows). PHAI CHAY BANG "Run as Administrator".
#  1. Mo Firewall UDP 5070 (multicast data) va UDP 5071 (NACK) - chieu vao
#  2. Mo them TCP 5072 cho TcpBenchmark server (doi chung TCP)
#  3. Hien thi nhom multicast da join: netsh interface ipv4 show joins
param([int]$DataPort = 5070, [int]$NackPort = 5071, [int]$TcpPort = 5072)

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) { Write-Host "Hay mo PowerShell bang Run as Administrator roi chay lai." -ForegroundColor Red; exit 1 }

function Add-Rule($name, $proto, $port) {
    Get-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    New-NetFirewallRule -DisplayName $name -Direction Inbound -Action Allow -Protocol $proto -LocalPort $port -Profile Any | Out-Null
    Write-Host "Da mo $proto $port ($name)"
}
Add-Rule "BAI08-M07-MCAST UDP $DataPort" UDP $DataPort
Add-Rule "BAI08-M07-NACK UDP $NackPort"  UDP $NackPort
Add-Rule "BAI08-M07-TCPBENCH TCP $TcpPort" TCP $TcpPort

Write-Host "`n=== netsh interface ipv4 show joins ===" -ForegroundColor Cyan
netsh interface ipv4 show joins
Write-Host "`n(Bam Join trong Receiver roi chay lai lenh tren de thay 239.255.7.1 xuat hien)" -ForegroundColor Yellow
