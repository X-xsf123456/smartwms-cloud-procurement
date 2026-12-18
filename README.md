# SmartWMS 智能仓库管理系统

面向中小型仓储团队的全栈项目。采购到货、销售发货、库存盘点和低库存处理共用同一套仓库授权、单据及库存流水。服务端负责计价、状态校验和库存写入。

> 本项目默认用于本机演示。Compose 即使启用 `prod`，首次建库仍会导入公开的演示管理员账号。请勿将演示服务直接暴露到公网。新环境请按[部署说明](docs/DEPLOYMENT.md)单独设置数据库、Redis 和 JWT 凭据，发信账号按[邮箱说明](docs/OTP.md)配置。

![仓储概览](docs/screens/dashboard.png)

## 独立客户网站

打开 [云仓优选](http://127.0.0.1:5190/) 浏览商品、收藏、下单、跟踪发货、签收与复购。当前工作区已配置客户演示账号 `buyer`，密码 `WmsDemo!2026`，也可以自行注册。后台用员工账号在出库管理处理客户订单。客户站采用线下结算，运单由仓库登记。详见 [客户站操作、接口与部署](docs/STORE.md)。

![云仓优选](docs/screens/store1440.png)

## 快速体验

当前 Windows 工作区已配置独立的 MySQL 8.4、Redis、开发库和测试库。在项目根目录执行

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\local.ps1
```

打开 [工作台](http://127.0.0.1:5188) 或 [OpenAPI](http://127.0.0.1:8180/swagger-ui/index.html)。首次在其他机器使用请看 [Windows 和 Docker 部署](docs/DEPLOYMENT.md)。本地脚本依赖被 Git 忽略的私有配置及本机服务程序。

| 账号 | 初始演示密码 | 授权 |
|---|---|---|
| admin | WmsDemo!2026 | 全部仓库、系统配置、所有业务 |
| manager | WmsDemo!2026 | 上海和杭州两仓业务、统计和个人日志 |
| operator | WmsDemo!2026 | 上海中心仓已审核任务、库存、商品及个人日志 |

演示账号只用于隔离的开发环境。不要直接用默认账号上线。

## 演示路径

1. 登录 manager，在采购管理新建采购单，选仓库、供应商和商品。保存草稿后提交，再审核通过。
2. 点「创建入库」。明细默认带出未收数量，可减少数量或移除本次未到货的商品。提交并审核。操作员仅能确认授权仓库的作业。
3. 签收后查看实时库存和库存流水。剩余采购数量可继续入库，全部签收后原采购单自动完成。
4. 创建出库单并通过审核。确认时检查可用库存。锁定一部分库存后，可以演示超额出库整单回滚。
5. 创建盘点单、录入实盘数、提交、通过、确认。若中途库存版本发生变化，取消旧单并重盘。
6. 在实时库存设置安全库存，查看触发、处理与恢复记录。统计页展示近 7 日趋势、分类、仓库分布、库存排行和已完成单据金额。
7. 仓储作业、库存中心、基础资料和系统设置均可使用回收站。点击单条「删除」或选中当前页后点击「批量删除」，确认后进入回收站。回收站支持单条和批量恢复、彻底删除。彻底删除无法撤销，请核对清单。可查看[商品回收站](docs/screens/master-recycle.png)、[彻底删除确认](docs/screens/purge-warning.png)和[各模块限制](docs/API.md#删除和恢复)。

## 技术与结构

- `smartwms-server` 使用 JDK 17、Spring Boot 3.5.12、Spring MVC、Security、JWT、MyBatis-Plus、JdbcTemplate、Validation、Lombok、AOP、Scheduler、Springdoc、JUnit 5、MockMvc。
- `smartwms-web` 使用 Vue 3、TypeScript、Vite 7、Element Plus、Pinia、Vue Router、Axios、ECharts、SCSS。
- `smartwms-store` 是独立 Vue 3 + TypeScript 客户站，使用 Pinia、Axios、Vue Router，支持手机和桌面浏览器。
- MySQL 8.4 保存业务数据。Redis 维护会话、授权、统计、预警、仓库查询缓存与请求去重。
- [建表 SQL](smartwms-server/src/main/resources/db/schema.sql) 和 [初始化 SQL](smartwms-server/src/main/resources/db/data.sql) 在开发模式自动执行，种子仅在角色表为空时加载。
- 空白演示库启动后可执行 `node scripts/demo.mjs`。脚本经业务接口建立演示单据，已有流水或采购记录时拒绝重复初始化。当前工作区已初始化。

## 验证

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\local.ps1 -TestOnly
Set-Location smartwms-web
npm.cmd run build
npm.cmd run smoke
```

测试需要独立的 smartwms_test 数据库。浏览器验收使用 Edge，详细条件见 [测试说明](docs/TESTING.md)。

## 设计和维护

[架构与事务](docs/ARCHITECTURE.md) · [数据关系](docs/DATABASE.md) · [接口](docs/API.md) · [部署](docs/DEPLOYMENT.md) · [开发与展示](docs/DEVELOPMENT_GUIDE.md) · [开发记录](PROJECT_STATUS.md)

![登录页](docs/screens/login.png)

![实时库存](docs/screens/inventory.png)
