<#
.SYNOPSIS
  Bật toàn bộ môi trường demo VieGym bằng một lệnh: Postgres, ai-service, backend,
  adb reverse, mở app trên điện thoại và chiếu màn hình điện thoại bằng scrcpy.

.EXAMPLE
  .\demo.ps1                 # bật tất cả, chiếu điện thoại
  .\demo.ps1 -Admin          # bật thêm trang admin (http://127.0.0.1:5173) và mở trình duyệt
  .\demo.ps1 -Record         # vừa chiếu vừa quay video vào thư mục Videos
  .\demo.ps1 -NoAi           # không bật ai-service
  .\demo.ps1 -MirrorOnly     # chỉ adb reverse + scrcpy (backend đã chạy sẵn)
  .\demo.ps1 -Stop           # tắt những gì script đã bật, gỡ adb reverse, tắt Không làm phiền
#>
param(
    [switch]$Admin,
    [switch]$Record,
    [switch]$NoAi,
    [switch]$MirrorOnly,
    [switch]$Stop,
    [int]$MaxSize = 1080
)

# Continue: ở PowerShell 5.1, 'Stop' biến stderr của adb/docker thành lỗi chặn. Lỗi thật dùng throw.
$ErrorActionPreference = 'Continue'
$root      = $PSScriptRoot
$adb       = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$stateFile = Join-Path $env:TEMP 'viegym-demo.pids'
$appId     = 'com.viegym.mobile'
$compose   = @('compose', '-f', (Join-Path $root 'infra\compose.yaml'), '--env-file', (Join-Path $root 'infra\.env'))

function Write-Step([string]$text) { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Write-Ok([string]$text)   { Write-Host "    OK  $text" -ForegroundColor Green }
function Write-Warn2([string]$text){ Write-Host "    !!  $text" -ForegroundColor Yellow }

function Read-EnvFile([string]$path) {
    $map = @{}
    if (Test-Path -LiteralPath $path) {
        foreach ($line in Get-Content -LiteralPath $path -Encoding UTF8) {
            if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
                $map[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
            }
        }
    }
    return $map
}

function Test-Port([int]$port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $task = $client.ConnectAsync('127.0.0.1', $port)
        return ($task.Wait(500) -and $client.Connected)
    } catch { return $false } finally { $client.Dispose() }
}

function Wait-Port([int]$port, [int]$seconds, [string]$name) {
    $deadline = (Get-Date).AddSeconds($seconds)
    Write-Host "    ... chờ $name (cổng $port, tối đa $seconds giây)" -NoNewline
    while ((Get-Date) -lt $deadline) {
        if (Test-Port $port) { Write-Host ''; Write-Ok "$name đã sẵn sàng"; return }
        Write-Host '.' -NoNewline
        Start-Sleep -Seconds 2
    }
    Write-Host ''
    throw "$name không lên sau $seconds giây. Xem cửa sổ '$name' để biết lỗi."
}

function Start-Window([string]$title, [string]$workdir, [string]$command) {
    # Cửa sổ con thừa hưởng biến môi trường của phiên này, nên mật khẩu không nằm trên dòng lệnh.
    $script = "`$host.UI.RawUI.WindowTitle = '$title'; Set-Location -LiteralPath '$workdir'; $command"
    $p = Start-Process powershell -ArgumentList '-NoExit', '-NoProfile', '-Command', $script `
        -WindowStyle Minimized -PassThru
    Add-Content -LiteralPath $stateFile -Value $p.Id
    Write-Ok "đã mở cửa sổ '$title' (thu nhỏ ở thanh tác vụ)"
}

function Get-Serial {
    $deadline = (Get-Date).AddSeconds(60)
    $warned = $false
    while ((Get-Date) -lt $deadline) {
        $lines = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\S+\s+device$" }
        if ($lines) {
            $serial = ($lines | Select-Object -First 1) -replace '\s+device$', ''
            if (@($lines).Count -gt 1) { Write-Warn2 "có nhiều thiết bị, dùng $serial" }
            return $serial
        }
        $unauth = & $adb devices | Where-Object { $_ -match 'unauthorized' }
        if (-not $warned) {
            if ($unauth) { Write-Warn2 'điện thoại chưa cho phép gỡ lỗi USB: bấm "Cho phép" trên màn hình điện thoại' }
            else { Write-Warn2 'chưa thấy điện thoại: cắm cáp USB và bật Gỡ lỗi USB' }
            $warned = $true
        }
        Start-Sleep -Seconds 2
    }
    throw 'Không tìm thấy điện thoại qua adb.'
}

if (-not (Test-Path -LiteralPath $adb)) { throw "Không thấy adb ở $adb" }
# scrcpy có adb riêng; bắt nó dùng adb của Android SDK để không khởi động lại adb server (mất adb reverse).
$env:ADB = $adb

# ---------------------------------------------------------------- Tắt
if ($Stop) {
    Write-Step 'Tắt các cửa sổ demo'
    if (Test-Path -LiteralPath $stateFile) {
        foreach ($id in Get-Content -LiteralPath $stateFile) {
            if ($id -match '^\d+$' -and (Get-Process -Id $id -ErrorAction SilentlyContinue)) {
                & taskkill.exe /PID $id /T /F | Out-Null
                Write-Ok "đã tắt tiến trình $id và tiến trình con"
            }
        }
        Remove-Item -LiteralPath $stateFile -Force
    } else { Write-Ok 'không có gì để tắt' }

    Write-Step 'Gỡ adb reverse, tắt Không làm phiền'
    & $adb reverse --remove-all 2>$null
    & $adb shell cmd notification set_dnd off 2>$null
    Write-Ok 'xong'

    Write-Step 'Dừng Postgres (dữ liệu vẫn giữ trong volume)'
    & docker @compose stop postgres 2>$null
    Write-Ok 'xong'
    return
}

# ---------------------------------------------------------------- Bật
if (-not $MirrorOnly) {
    # 1. Docker + Postgres
    Write-Step 'Postgres'
    & docker info *> $null
    if ($LASTEXITCODE -ne 0) {
        $dd = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
        if (-not (Test-Path -LiteralPath $dd)) { throw 'Docker chưa chạy và không thấy Docker Desktop.' }
        Write-Warn2 'Docker chưa chạy, đang mở Docker Desktop...'
        Start-Process -FilePath $dd
        $deadline = (Get-Date).AddSeconds(120)
        do { Start-Sleep -Seconds 3; & docker info *> $null } while ($LASTEXITCODE -ne 0 -and (Get-Date) -lt $deadline)
        if ($LASTEXITCODE -ne 0) { throw 'Docker Desktop không lên sau 2 phút.' }
    }
    if (Test-Port 5432) { Write-Ok 'Postgres đang chạy sẵn' }
    else {
        & docker @compose up -d postgres
        if ($LASTEXITCODE -ne 0) { throw 'docker compose up postgres lỗi.' }
        Wait-Port 5432 60 'Postgres'
    }

    # 2. Biến môi trường cho backend (đọc từ file, không in ra)
    $infraEnv = Read-EnvFile (Join-Path $root 'infra\.env')
    $aiEnv    = Read-EnvFile (Join-Path $root 'ai-service\.env')
    if (-not $infraEnv['POSTGRES_PASSWORD']) { throw 'infra\.env thiếu POSTGRES_PASSWORD' }
    $env:DB_PASSWORD = $infraEnv['POSTGRES_PASSWORD']
    if ($aiEnv['AI_INTERNAL_KEY']) { $env:AI_INTERNAL_KEY = $aiEnv['AI_INTERNAL_KEY'] }
    if ($NoAi) { $env:AI_ENABLED = 'false' }

    $smtp = Join-Path $env:LOCALAPPDATA 'VieGym\smtp.xml'
    if (Test-Path -LiteralPath $smtp) {
        $cred = Import-Clixml -LiteralPath $smtp
        $env:MAIL_USERNAME = $cred.UserName
        $env:MAIL_PASSWORD = $cred.GetNetworkCredential().Password
        $env:MAIL_FROM = "VieGym <$($cred.UserName)>"
    } else {
        Write-Warn2 'chưa cấu hình Gmail (backend\start-gmail.ps1 -ConfigureOnly): email mã OTP sẽ không gửi được'
    }

    # 3. ai-service
    if (-not $NoAi) {
        Write-Step 'ai-service'
        if (Test-Port 8000) { Write-Ok 'ai-service đang chạy sẵn' }
        else {
            Start-Window 'VieGym ai-service' (Join-Path $root 'ai-service') '.\.venv\Scripts\python.exe -m uvicorn main:app --port 8000'
            Wait-Port 8000 60 'VieGym ai-service'
        }
    }

    # 4. Backend
    Write-Step 'Backend'
    if (Test-Port 8080) { Write-Ok 'backend đang chạy sẵn' }
    else {
        Start-Window 'VieGym backend' (Join-Path $root 'backend') '.\mvnw.cmd spring-boot:run'
        Wait-Port 8080 240 'VieGym backend'
    }
    Remove-Item Env:MAIL_PASSWORD, Env:DB_PASSWORD -ErrorAction SilentlyContinue

    # 5. Admin web (tùy chọn)
    if ($Admin) {
        Write-Step 'Trang admin'
        if (-not (Test-Port 5173)) {
            Start-Window 'VieGym admin' (Join-Path $root 'admin') 'npx vite'
            Wait-Port 5173 60 'VieGym admin'
        }
        Start-Process 'http://127.0.0.1:5173'
        Write-Ok 'đã mở http://127.0.0.1:5173 trong trình duyệt'
    }
}

# 6. Điện thoại
Write-Step 'Điện thoại'
$serial = Get-Serial
Write-Ok "đã kết nối $serial"
& $adb -s $serial reverse tcp:8080 tcp:8080 | Out-Null
Write-Ok 'adb reverse tcp:8080 -> backend trên laptop'
& $adb -s $serial shell cmd notification set_dnd priority 2>$null | Out-Null
Write-Ok 'đã bật Không làm phiền (tắt lại bằng .\demo.ps1 -Stop)'

if (& $adb -s $serial shell pm list packages $appId) {
    & $adb -s $serial shell monkey -p $appId -c android.intent.category.LAUNCHER 1 2>$null | Out-Null
    Write-Ok 'đã mở app VieGym'
} else {
    Write-Warn2 "điện thoại chưa cài ${appId}: cài APK trước (flutter build apk + adb install -r)"
}

# 7. scrcpy
Write-Step 'Chiếu màn hình điện thoại (scrcpy)'
$scrcpy = Get-Command scrcpy -ErrorAction SilentlyContinue
if (-not $scrcpy) {
    $link = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Links\scrcpy.exe'
    if (Test-Path -LiteralPath $link) { $scrcpy = $link }
    else { throw 'Chưa cài scrcpy. Chạy: winget install Genymobile.scrcpy  rồi chạy lại script.' }
} else { $scrcpy = $scrcpy.Source }

$scrcpyArgs = @('--serial', $serial, '--stay-awake', '--show-touches',
                '--max-size', $MaxSize, '--window-title', 'VieGym')
if ($Record) {
    $video = Join-Path ([Environment]::GetFolderPath('MyVideos')) ("VieGym-demo-{0:yyyyMMdd-HHmm}.mp4" -f (Get-Date))
    $scrcpyArgs += @('--record', $video)
    Write-Ok "đang quay vào $video"
}
Write-Host '    Kéo cửa sổ "VieGym" sang màn hình máy chiếu (Win+P -> Extend). Đóng cửa sổ để dừng chiếu.'
& $scrcpy @scrcpyArgs

Write-Host "`nĐã dừng chiếu. Backend vẫn chạy; tắt hết bằng: .\demo.ps1 -Stop" -ForegroundColor Cyan
