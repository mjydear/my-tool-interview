# 本地后端开发环境（PowerShell）。用法：
#   cd D:\my-tool-interview
#   . .\scripts\env.ps1
# 之后即可直接执行 mvn / java，且依赖下载到 D 盘仓库。
# 说明：本机已有 D:\jdk-24（编译 --release 21）、D:\Apache\apache-maven-3.9.12、
#       本地仓库 D:\tools\repository，因此无需额外安装 JDK 与 Maven。

$env:JAVA_HOME = 'D:\jdk-24'
$env:MAVEN_HOME = 'D:\Apache\apache-maven-3.9.12'
$env:Path = "D:\Apache\apache-maven-3.9.12\bin;D:\jdk-24\bin;$env:Path"
# 本地仓库已由 settings.xml 指向 D:\Apache\apache-maven-3.9.11\repository（D 盘），
# 无需再手动指定 -Dmaven.repo.local。

# 项目相关的缓存与临时文件全部放 D 盘，避免写入 C 盘。
$npmCache = 'D:\tools\npm-cache'
if (-not (Test-Path $npmCache)) { New-Item -ItemType Directory -Path $npmCache -Force | Out-Null }
$env:npm_config_cache = $npmCache

$mavenTmp = 'D:\tools\tmp'
if (-not (Test-Path $mavenTmp)) { New-Item -ItemType Directory -Path $mavenTmp -Force | Out-Null }
$env:MAVEN_OPTS = "-Djava.io.tmpdir=$mavenTmp"

Write-Host "JAVA_HOME = $env:JAVA_HOME"
Write-Host "MAVEN_HOME = $env:MAVEN_HOME"
Write-Host "本地仓库 = D:\Apache\apache-maven-3.9.11\repository（settings.xml 已配置）"
Write-Host "npm cache = $npmCache"
Write-Host "Maven tmp = $mavenTmp"
