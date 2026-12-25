# 腾讯云一键同步

## 首次准备

1. Windows 上安装 Node.js、JDK 21 或以上版本、Maven 和 OpenSSH。Maven 也可以通过 `-MavenPath` 指定。
2. 准备 CVM 的 SSH 私钥。在首次连接时和服务器控制台核对 SSH 主机指纹，再记录到本机的 `known_hosts`。
3. CVM 使用 Podman、Podman Compose 和 curl。服务端 `/opt/interview-craft/deploy/.env` 需由运维账号配置，格式参照 `deploy/.env.example`。服务器已有的数据库和加密密钥要继续复用。

## 执行同步

在项目根目录用 PowerShell 执行。

```powershell
.\scripts\deploy-to-cvm.ps1 -DeployHost '118.195.128.51' -SshKeyPath 'C:\Users\admin\.ssh\interview-craft_ed25519'
```

脚本在本机安装锁定的前端依赖、构建前端、运行后端测试，并把前端编入 JAR。服务器收到 JAR 和部署文件后构建运行镜像，备份 MySQL 和环境文件，重建容器并检查首页和健康接口。服务器日志和备份位于 `/opt/interview-craft/.deploy-backups/` 下按时间命名的目录。

以后开发完成后重复运行即可。CVM 公网 IP 变化时，以腾讯云控制台显示的地址更新 `-DeployHost`。
