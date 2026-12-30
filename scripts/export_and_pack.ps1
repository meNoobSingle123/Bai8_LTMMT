# Script tu dong xuat BAI08-NHOM07.pdf tu BAI08-NHOM07.docx va dong goi BAI08-NHOM07-SRC.zip (kem thu muc .git/)
# Chay lai lenh nay sau khi nhom dien xong so lieu CSV & dan anh chup 3 may vao BAI08-NHOM07.docx:
#   powershell -ExecutionPolicy Bypass -File .\scripts\export_and_pack.ps1

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path $PSScriptRoot -Parent
Set-Location $repoRoot

$docxPath = Join-Path $repoRoot "BAI08-NHOM07.docx"
$pdfPath  = Join-Path $repoRoot "BAI08-NHOM07.pdf"

if (Test-Path $docxPath) {
    Write-Host "[1/2] Dang xuat PDF bang Microsoft Word: $pdfPath ..." -ForegroundColor Cyan
    $word = New-Object -ComObject Word.Application
    $word.Visible = $false
    $word.DisplayAlerts = 0
    try {
        $doc = $word.Documents.Open($docxPath, $false, $true)
        # 17 = wdExportFormatPDF
        $doc.ExportAsFixedFormat($pdfPath, 17)
        $doc.Close($false)
        Write-Host "      -> Xuat PDF thanh cong!" -ForegroundColor Green
    } finally {
        try { $word.Quit() } catch {}
        [System.Runtime.Interopservices.Marshal]::ReleaseComObject($word) | Out-Null
    }
} else {
    Write-Warning "Khong tim thay $docxPath de xuat PDF."
}

$parentDir = Split-Path $repoRoot -Parent
$zipPath   = Join-Path $repoRoot "BAI08-NHOM07-SRC.zip"
$stageRoot = Join-Path $env:TEMP ("BAI08_PACK_" + [guid]::NewGuid().ToString("N"))
$stageSrc  = Join-Path $stageRoot "BAI08-NHOM07-SRC"

Write-Host "[2/2] Dang dong goi ma nguon kem .git/ vao: $zipPath ..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $stageSrc | Out-Null

$includeItems = @(".git", ".gitignore", "pom.xml", "PROTOCOL.md", "README.md", "DEVLOG.md", "docs", "logs", "scripts", "src", "BT03_MulticastFileDist-v2")
foreach ($item in $includeItems) {
    $srcItem = Join-Path $repoRoot $item
    if (Test-Path $srcItem) {
        Copy-Item -Path $srcItem -Destination (Join-Path $stageSrc $item) -Recurse -Force
    }
}

if (Test-Path $zipPath) { Remove-Item $zipPath -Force }
Add-Type -AssemblyName System.IO.Compression.FileSystem
[System.IO.Compression.ZipFile]::CreateFromDirectory($stageRoot, $zipPath)
Remove-Item $stageRoot -Recurse -Force

Write-Host "      -> Dong goi thanh cong: $zipPath ($([math]::Round((Get-Item $zipPath).Length / 1KB, 1)) KB)" -ForegroundColor Green
