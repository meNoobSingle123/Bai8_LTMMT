# Chay TcpBenchmark client nhieu lan cho 1, 2, 3 may (moi truong hop -Runs lan, mac dinh 3).
# Vi du: .\scripts\run_tcp_benchmark.ps1 -Hosts 192.168.1.11:5072,192.168.1.12:5072,192.168.1.13:5072
param(
    [string]$File = "auto",                         # "auto" = test_20mb.bin (>= 20 MB)
    [Parameter(Mandatory=$true)][string[]]$Hosts,   # 1-3 may nhan, dang ip:port
    [int]$Runs = 3
)
Set-Location (Split-Path $PSScriptRoot -Parent)
for ($n = 1; $n -le $Hosts.Count; $n++) {
    $targets = $Hosts[0..($n-1)]
    for ($r = 1; $r -le $Runs; $r++) {
        Write-Host "=== $n may, lan $r/$Runs ===" -ForegroundColor Cyan
        java "-Djava.net.preferIPv4Stack=true" -cp target\classes com.nhom07.multicast.benchmark.TcpBenchmark client $File @targets
    }
}
Write-Host "`nXong. Ket qua trong logs\tcp_benchmark.csv"
