# 部署

## 当前 Windows 工作区

保留原有 3306 和 5173 服务。项目仅绑定本机，MySQL 8.4.11 使用 3308，Redis 使用 6388，后端使用 8180，管理端使用 5188，客户站使用 5190。

```powershell
Set-Location D:\codex1
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\local.ps1
```

脚本在端口空闲时启动项目服务，输出保存在 .local 中。MySQL 程序和数据在 .local/db8 与 .local/dbdata。Redis 使用本机已有 D:/redis/Redis-x64-3.2.100，配置在 .local/redis.conf，仅供本地演示。随机服务凭据保存在 .local/env.ps1、.local/mysql-root.txt 等私有文件，勿分享 .local。已运行时脚本不会替换进程。改动后端后可在任务管理器按 .local/api.pid 核对命令行并停止本项目 Java 进程，再重新启动。前端开发服务器支持热更新。

## 在另一台 Windows 机器开发

准备 JDK 17、Maven 3.9、Node 22.12+ 或 24、MySQL 8.4 和 Redis。以下示例默认使用该机器的 3306 和 6379。管理员在 MySQL 新建两个独立库，替换示例占位值。

```sql
CREATE DATABASE smartwms CHARACTER SET utf8mb4;
CREATE DATABASE smartwms_test CHARACTER SET utf8mb4;
CREATE USER 'smartwms'@'localhost' IDENTIFIED BY '<单独生成的强密码>';
GRANT ALL ON smartwms.* TO 'smartwms'@'localhost';
GRANT ALL ON smartwms_test.* TO 'smartwms'@'localhost';
```

在第一个 PowerShell 窗口从项目根目录执行

```powershell
$env:DB_PORT='3306'
$env:REDIS_PORT='6379'
$env:DB_PASSWORD=Read-Host 'MySQL password'
$env:REDIS_PASSWORD=Read-Host 'Redis password'
$env:JWT_SECRET=[guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
Set-Location smartwms-server
mvn.cmd spring-boot:run
```

开发配置默认启用，连接成功后自动建表并在空库写入种子。也可先按 schema.sql、data.sql 顺序手工导入。正式环境请保存固定随机密钥，至少 32 字节。重启后改变密钥会使旧令牌失效。可选 DB_HOST、DB_USER、DB_NAME、REDIS_HOST。生产配置 SPRING_PROFILES_ACTIVE=prod 禁止启动时自动建表及开放交互文档。

第二个窗口从项目根目录执行

```powershell
Set-Location smartwms-web
npm.cmd ci
npm.cmd run dev
```

访问 [SmartWMS](http://127.0.0.1:5188)。前端代理与默认后端端口匹配。向空库写入单据演示数据可从项目根目录执行 `node scripts/demo.mjs`。

另开窗口按 [商城部署](STORE.md) 安装并启动 smartwms-store。升级已有库时补执行 store.sql。采购清单使用其中新增的 store_list、store_list_item 两张表，开发模式启动时自动创建。

## Docker Compose 演示

需要 Docker Desktop 的 Linux 容器支持。根目录 PowerShell 执行以下命令创建本地凭据文件，已有 .env 时直接复用，勿覆盖持久卷对应的密码。

```powershell
if (!(Test-Path .env)) {
  $lines = foreach ($key in 'MYSQL_ROOT_PASSWORD','DB_PASSWORD','REDIS_PASSWORD','JWT_SECRET') {
    "$key=" + [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
  }
  $lines | Set-Content .env -Encoding ascii
}
docker compose config --quiet
docker compose up --build -d
docker compose logs api
```

后台访问 http://127.0.0.1:8088 ，客户站访问 http://127.0.0.1:8090 。独立 MySQL 卷仅首次初始化时执行三个 SQL。Nginx 代理 /api 并处理 Vue 路由回退。后端使用 prod 配置，但 Compose 导入了演示账号。停止使用 `docker compose down` 保留卷。此方案已检查 YAML 语法，当前机器没有 Docker，未实测镜像构建与启动。

## 升级已有数据库

回收站使用 `order_recycle`、`record_recycle`、`order_history` 和 `inventory_daily_removed` 四张表。本地 dev 模式启动时会自动创建。已有的生产库和 Docker 持久卷需要先备份，再在目标库执行 [schema.sql](../smartwms-server/src/main/resources/db/schema.sql) 中上述四张表的 `create table if not exists` 语句，然后更新后端和管理端。旧单据默认仍在原列表中，无需重建库或重新导入种子。

## 正式使用前

替换演示种子、关闭或修改所有演示用户、配置 TLS 与可信网络、使用受维护的 Redis、建立备份和恢复演练。为迁移和运行账户分别设置权限。不要提交真实凭据，禁止将 .local、.env 或数据库文件放入发布包。开发模式的演示数据和本机 Redis 不用于公网。
