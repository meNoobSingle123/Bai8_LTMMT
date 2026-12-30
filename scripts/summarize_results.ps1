# Tinh trung binh cac lan do tu logs\tcp_benchmark.csv (nhom theo so may nhan)
Set-Location (Split-Path $PSScriptRoot -Parent)
$ci = [Globalization.CultureInfo]::InvariantCulture
Import-Csv logs\tcp_benchmark.csv |
    Group-Object num_receivers | Sort-Object { [int]$_.Name } | ForEach-Object {
        $t = $_.Group | ForEach-Object { [double]::Parse($_.elapsed_seconds, $ci) }
        [pscustomobject]@{ So_may = $_.Name; So_lan = $_.Count; TB_giay = [math]::Round(($t | Measure-Object -Average).Average, 3); Min = ($t | Measure-Object -Minimum).Minimum; Max = ($t | Measure-Object -Maximum).Maximum }
    } | Format-Table -AutoSize
