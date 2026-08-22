# setup-docker.ps1 —— Docker Desktop 收尾（Windows 重启后，管理员身份运行）
# 前置：Docker Desktop 程序已装在 D:\Docker，WSL 平台已启用（需重启生效）。
# 本脚本完成：启动 daemon -> 数据盘迁移到 D:\Docker\data -> hello-world 验证。
# 用法（管理员 PowerShell）：
#   cd D:\my-tool-interview
#   powershell -ExecutionPolicy Bypass -File .\scripts\setup-docker.ps1

$ErrorActionPreference = 'Stop'
$docker = 'D:\Docker\resources\bin\docker.exe'
$dataDir = 'D:\Docker\data'

Write-Host '=== 1. 启动 Docker Desktop ==='
Start-Process 'D:\Docker\Docker Desktop.exe' | Out-Null

Write-Host '=== 2. 等待 daemon 就绪（最多 5 分钟，首次要初始化 WSL 发行版）==='
$ready = $false
for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 10
    if (& $docker version 2>$null | Select-String 'Server:') { $ready = $true; break }
    Write-Host ("  等待中... {0}/30" -f ($i + 1))
}
if (-not $ready) {
    Write-Host 'daemon 未就绪！请确认 Docker Desktop 托盘图标正常后，重跑本脚本（已启动过则加 -SkipStart）。'
    exit 1
}
Write-Host 'daemon 就绪 ✅'
Write-Host ''
Write-Host '=== 3. WSL 发行版列表 ==='
wsl -l -v

Write-Host ''
Write-Host '=== 4. 把镜像/容器数据盘迁移到 D 盘（避免 C 盘膨胀）==='
New-Item -ItemType Directory -Path $dataDir -Force | Out-Null
Write-Host '关闭 Docker Desktop 与 WSL...'
Get-Process -Name 'Docker Desktop' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
Get-Process -Name 'com.docker.backend' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
Start-Sleep -Seconds 3
wsl --shutdown
Start-Sleep -Seconds 5

$distro = ((wsl -l -q 2>$null) -match 'docker-desktop-data' | Select-Object -First 1)
if ($distro) {
    $distro = $distro.Trim()
    Write-Host "导出并迁移发行版: $distro ..."
    wsl --export $distro "$dataDir\docker-desktop-data.tar"
    wsl --unregister $distro
    wsl --import $distro "$dataDir\$distro" "$dataDir\docker-desktop-data.tar"
    Remove-Item "$dataDir\docker-desktop-data.tar"
    Write-Host "数据已迁移到 $dataDir ✅"
} else {
    Write-Host '未找到 docker-desktop-data（全新安装暂无数据，无需迁移；后续镜像会写入 D:\Docker\data 挂载盘）'
}

Write-Host ''
Write-Host '=== 5. 重启 Docker Desktop 并冒烟验证 ==='
Start-Process 'D:\Docker\Docker Desktop.exe' | Out-Null
Start-Sleep -Seconds 25
& $docker run --rm hello-world
Write-Host ''
Write-Host '=== 完成！接下来可跑：cd D:\my-tool-interview\infra; docker compose up -d --build ==='
