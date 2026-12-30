# Bien dich toan bo du an vao target\classes (khong can Maven, can JDK 11+)
Set-Location (Split-Path $PSScriptRoot -Parent)
New-Item -ItemType Directory -Force target\classes | Out-Null
$files = Get-ChildItem -Recurse src\main\java -Filter *.java | ForEach-Object { $_.FullName }
javac -encoding UTF-8 -d target\classes $files
if ($LASTEXITCODE -eq 0) { Write-Host "Build OK -> target\classes" } else { Write-Host "Build FAILED" }
