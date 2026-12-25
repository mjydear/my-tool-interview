[CmdletBinding()]
param(
    [ValidatePattern('^[A-Za-z0-9][A-Za-z0-9.-]*$')]
    [string]$DeployHost = '118.195.128.51',
    [ValidatePattern('^[A-Za-z0-9_][A-Za-z0-9_-]*$')]
    [string]$DeployUser = 'root',
    [ValidateRange(1, 65535)]
    [int]$DeployPort = 22,
    [ValidatePattern('^/[A-Za-z0-9._/-]+$')]
    [string]$DeployPath = '/opt/interview-craft',
    [string]$SshKeyPath = '',
    [string]$MavenPath = '',
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$stamp = (Get-Date -Format 'yyyyMMddHHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$bundleDir = Join-Path $repoRoot '.deploy'
$bundlePath = Join-Path $bundleDir "interview-craft-$stamp.tar.gz"
$remoteScriptPath = Join-Path $bundleDir "remote-deploy-$stamp.sh"
$remoteBundle = "/tmp/interview-craft-$stamp.tar.gz"
$remoteScript = "/tmp/interview-craft-deploy-$stamp.sh"

New-Item -ItemType Directory -Force $bundleDir | Out-Null

function Invoke-Checked([string]$Command, [string[]]$Arguments, [string]$WorkingDirectory = $repoRoot) {
    Push-Location $WorkingDirectory
    try {
        & $Command @Arguments
        if ($LASTEXITCODE -ne 0) { throw "命令执行失败：$Command $($Arguments -join ' ')" }
    } finally {
        Pop-Location
    }
}

if (-not $SkipBuild) {
    $frontendPath = Join-Path $repoRoot 'frontend'
    Invoke-Checked 'npm' @('ci', '--no-audit') $frontendPath
    Invoke-Checked 'npm' @('run', 'build') $frontendPath

    if (-not $env:JAVA_HOME -and (Test-Path 'D:\jdk-24\bin\java.exe')) {
        $env:JAVA_HOME = 'D:\jdk-24'
    }
    if (-not $MavenPath) {
        $maven = Get-Command mvn.cmd -ErrorAction SilentlyContinue
        if ($maven) {
            $MavenPath = $maven.Source
        } elseif (Test-Path 'D:\Apache\apache-maven-3.9.12\bin\mvn.cmd') {
            $MavenPath = 'D:\Apache\apache-maven-3.9.12\bin\mvn.cmd'
        } else {
            throw '找不到 Maven。请将 mvn.cmd 加入 PATH 或传入 -MavenPath。'
        }
    }
    Invoke-Checked $MavenPath @('-q', '-Pcvm', 'clean', 'package') (Join-Path $repoRoot 'backend')
}

$artifact = 'backend/target/interview-assistant-backend-0.1.0.jar'
if (-not (Test-Path -LiteralPath (Join-Path $repoRoot $artifact) -PathType Leaf)) {
    throw '找不到发布 JAR。请先运行完整构建。'
}

$tarArguments = @(
    '-czf', $bundlePath,
    '-C', $repoRoot,
    $artifact, 'deploy/Dockerfile', 'deploy/compose.yaml', 'infra/schema.sql', 'infra/seed.sql'
)
Invoke-Checked 'tar.exe' $tarArguments

$connectionOptions = @('-o', 'BatchMode=yes', '-o', 'ConnectTimeout=10', '-o', 'StrictHostKeyChecking=yes', '-o', 'ServerAliveInterval=15')
$sshOptions = @('-p', $DeployPort.ToString()) + $connectionOptions
$scpOptions = @('-P', $DeployPort.ToString()) + $connectionOptions
if (-not [string]::IsNullOrWhiteSpace($SshKeyPath)) {
    $keyOptions = @('-i', (Resolve-Path -LiteralPath $SshKeyPath).Path, '-o', 'IdentitiesOnly=yes')
    $sshOptions += $keyOptions
    $scpOptions += $keyOptions
}
$remoteTarget = "$DeployUser@$DeployHost"

$remoteScriptContent = @'
#!/usr/bin/env bash
set -euo pipefail
umask 077

REMOTE_PATH="$1"
BUNDLE_PATH="$2"
STAMP="$3"

fail() { echo "$1" >&2; exit 20; }
cd "$REMOTE_PATH"
test -f deploy/.env || fail "Missing $REMOTE_PATH/deploy/.env"
exec 9>deploy/.sync.lock
flock -n 9 || fail "Another deployment is already running"
install -d -m 700 .deploy-backups
backup="$REMOTE_PATH/.deploy-backups/$STAMP"
mkdir "$backup"
log="$backup/deploy.log"
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"; rm -f -- "$BUNDLE_PATH" "$0"' EXIT

cp deploy/.env "$backup/.env"
if [ -f deploy/compose.yaml ]; then cp deploy/compose.yaml "$backup/compose.yaml"; fi

if ! grep -q '^WORKSPACE_ENCRYPTION_KEY=' deploy/.env; then
  printf '\nWORKSPACE_ENCRYPTION_KEY=%s\n' "$(openssl rand -hex 32)" >> deploy/.env
fi

set -a
source deploy/.env
set +a

tar -xzf "$BUNDLE_PATH" -C "$stage"
echo "Building runtime image from the uploaded JAR"
image=localhost/interview-craft_app:latest
if podman image exists "$image"; then
  podman tag "$image" localhost/interview-craft_app:previous
fi
podman build --pull=missing -f "$stage/deploy/Dockerfile" -t "$image" "$stage" >"$log" 2>&1 \
  || fail "Image build failed. See $log on the server."

mysql=interview-craft_mysql_1
if podman container exists "$mysql"; then
  echo "Backing up the existing MySQL databases"
  podman start "$mysql" >>"$log" 2>&1
  mysql_ready=false
  for i in $(seq 1 30); do
    if podman exec "$mysql" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -Nse "SELECT 1"' >/dev/null 2>>"$log"; then
      mysql_ready=true
      break
    fi
    sleep 2
  done
  [ "$mysql_ready" = true ] || fail "Existing MySQL did not become ready. See $log."
  podman exec "$mysql" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --events --triggers --all-databases' \
    2>>"$log" | gzip > "$backup/mysql.sql.gz" || fail "MySQL backup failed. See $log."
  gzip -t "$backup/mysql.sql.gz"
fi

tar -xzf "$BUNDLE_PATH" -C "$REMOTE_PATH"
echo "Starting containers with the existing MySQL volume"
podman-compose -p interview-craft -f deploy/compose.yaml up -d --no-build --force-recreate >>"$log" 2>&1 \
  || fail "Compose startup failed. See $log on the server."

for i in $(seq 1 45); do
  if curl -fsS --max-time 5 http://127.0.0.1/actuator/health -o "$stage/health.json" 2>/dev/null \
      && grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"' "$stage/health.json" \
      && curl -fsS --max-time 5 http://127.0.0.1/ -o "$stage/index.html" 2>/dev/null \
      && grep -q 'Interview Craft' "$stage/index.html"; then
    cat "$stage/health.json"
    echo
    echo "Database backup and deployment log: $backup"
    exit 0
  fi
  sleep 3
done
podman logs --tail 120 interview-craft_app_1 >>"$log" 2>&1 || true
fail "Public app failed its local health check. See $log on the server."
'@
[System.IO.File]::WriteAllText($remoteScriptPath, $remoteScriptContent.Replace("`r`n", "`n") + "`n", [System.Text.UTF8Encoding]::new($false))

try {
    Invoke-Checked 'scp.exe' ($scpOptions + @($bundlePath, "${remoteTarget}:$remoteBundle"))
    Invoke-Checked 'scp.exe' ($scpOptions + @($remoteScriptPath, "${remoteTarget}:$remoteScript"))
    Invoke-Checked 'ssh.exe' ($sshOptions + @($remoteTarget, "bash $remoteScript '$DeployPath' '$remoteBundle' '$stamp'"))

    $publicUrl = "http://$DeployHost/"
    $health = Invoke-RestMethod -Uri ($publicUrl + 'actuator/health') -TimeoutSec 15
    if ($health.status -ne 'UP') { throw "公网健康检查未通过，服务器已执行部署。$publicUrl" }
    Write-Host "部署完成。公网地址 $publicUrl"
} finally {
    Remove-Item -LiteralPath $bundlePath, $remoteScriptPath -Force -ErrorAction SilentlyContinue
}
