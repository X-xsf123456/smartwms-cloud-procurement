# HTTP API

服务地址 http://127.0.0.1:8180/api/v1 。开发模式提供 [交互文档](http://127.0.0.1:8180/swagger-ui/index.html) 和 /v3/api-docs。

登录以外的业务请求需要 Authorization 头，格式为 Bearer 加空格和 JWT。写请求可带 Idempotency-Key，使用 8 到 100 位字母、数字、下划线或短横线。相同用户 5 分钟内重用同一标识会收到 409。

```powershell
$api = 'http://127.0.0.1:8180/api/v1'
$body = @{username='admin';password='WmsDemo!2026'} | ConvertTo-Json
$login = Invoke-RestMethod "$api/auth/login" -Method Post -Body $body -ContentType application/json
$headers = @{Authorization="Bearer $($login.data.token)"}
(Invoke-RestMethod "$api/inventory?warehouse=1&page=1&size=15" -Headers $headers).data
Invoke-RestMethod "$api/auth/logout" -Method Post -Headers $headers
```

响应包含 code、message、data、timestamp。分页数据为 rows 和 total。常用状态码为 200 成功、400 校验或业务冲突、401 无有效会话、403 无权限、404 资源不存在或在授权范围外、409 重复请求或并发冲突。

## 接口索引

下表中的 [/{id}] 代表编辑时附加的路径。无 ID 表示新增。

| 方法 | 路径 | 用途 |
|---|---|---|
| POST | /auth/login、/auth/logout | 登录与退出 |
| GET | /auth/me | 当前角色、权限、授权仓库 |
| GET | /{kind} | 分页查询 |
| POST | /master/{kind}[/{id}] | warehouse、product、category、supplier、customer |
| POST | /master/{kind}/{id}/{action}、/master/{kind}/batch/{action} | 基础资料移入、恢复或彻底删除 |
| POST | /recycle/{kind}/{id}/{action}、/recycle/{kind}/batch/{action} | 库存中心、系统设置各列表的回收站操作 |
| POST | /products/import | rows 数组，单次最多 500 条，事务内导入 |
| POST | /users[/{id}] | username、name、enabled、password、role_id、warehouses。编辑可省略密码 |
| POST | /roles/{id} | permissions 权限 ID 数组 |
| GET | /orders/{kind}/{id} | 单据及 items 明细 |
| POST | /orders/{kind}[/{id}] | purchase、inbound、outbound、stocktake 草稿，返回单号 |
| POST | /orders/{kind}/{id}/{action} | submit、approve、reject、cancel、confirm。采购自动完结 |
| POST | /orders/{kind}/{id}/{action}、/orders/{kind}/batch/{action} | 单据回收站操作，返回单号或单号列表 |
| GET | /{kind}?deleted=true | 查询该类型的回收站，含删除人 deleted_by 和删除时间 deleted_at |
| POST | /inventory/{id}/{action} | lock、unlock、safety，JSON 字段 qty |
| POST | /alerts/{id}/handle | note 为必填处理说明 |
| GET | /alerts/{id}/history | 触发、处理、恢复历史 |
| GET | /stats | 首页与统计数据，warehouse 可选 |

分页 kind 支持五类主数据、四类单据及 inventory、transactions、alerts、users、roles、permissions、logs、logins。参数 page 从 1 开始，size 默认 15，上限 500。q 按模块匹配名称、编号、操作人等。warehouse、product、partner、status 适用于对应业务。from 和 to 为包含边界的 YYYY-MM-DD 创建日期。

## 删除和恢复

列表默认排除已移入回收站的记录。传入 `deleted=true` 按删除时间从新到旧查看回收站，也能按原条件查询。删除按钮调用 `delete`，保留原记录。回收站提供 `restore` 和 `purge`。后者会永久删除源表中的记录，不能恢复。对未回收的数据发起恢复或彻底删除、重复移入操作均返回 409。

例如，单条商品依次使用 `POST /master/product/12/delete` 和 `POST /master/product/12/restore`。批量请求体形如 `{"ids":[12,18]}`，每次选择同一类型的 1 至 50 个不同正整数 ID。批量接口按 ID 顺序加锁，缺少记录、越权、状态不符或彻底删除时有引用的，整批回滚。成功后按 ID 或单号记录审计。非单据接口返回 ID 或 ID 列表。

| 接口分组 | kind | 规则 |
|---|---|---|
| orders | purchase、inbound、outbound、stocktake | 沿用单据读写权限和授权仓库。草稿、已驳回、已取消和已完成单据可移入，已完成的商城出库单还需签收。仍有关联入库单的采购单和商城订单不能彻底删除。清除非草稿时保留不可恢复的历史归档，库存和统计不冲销 |
| master | product、category、supplier、customer、warehouse | 需基础资料权限，仓库需系统权限及对应仓库权限。移入即暂停使用，恢复时沿用原启用状态。保留关联的单据、客户账号和商品。存在引用时禁止彻底删除 |
| recycle | inventory、transactions、alerts | 需库存管理权限及对应仓库授权。有锁定量的库存不能移入。回收期间停止出入库和配货，实物数量仍参与统计。彻底删除库存需余额为零且无预警、预留或在途盘点。流水清除后保留每日汇总。预警清除包含处理记录，若仍低于安全线，扫描会触发新预警 |
| recycle | users、roles、permissions | 需系统权限。保护当前用户、系统账号、超级管理员角色和账号、系统管理与基础读取权限。回收员工或角色会撤销对应登录会话。回收权限会暂停授权。彻底删除角色前需改派用户，清除权限会同时删除授权关系 |
| recycle | logs、logins | 仅超级管理员可操作。操作日志和登录日志各自独立。删除日志本身也会生成新的操作审计 |

## 采购草稿示例

```json
{
  "warehouse_id": 1,
  "partner_id": 1,
  "remark": "分两次收货",
  "items": [
    {"product_id":1, "qty":12, "price":110.00}
  ]
}
```

partner_id 在采购中为供应商 ID，在采购入库中为采购主单 ID，在销售出库中为客户 ID。其他出入库与盘点可省略。关联入库沿用采购行价格，前端不能提交总金额。盘点 qty 表示实盘数，其余单据必须为正整数。盘点明细可带 `book_version`，取自盘点时读取的库存 `version`，尚无库存记录时传 0。编辑已有明细时若未传版本，沿用已存的版本校验。保存或提交时若版本已变更或库存已移入回收站，接口返回 409。请先恢复被回收的库存，再读取最新账面数据、重填变动商品实盘数并传入新版本。草稿保存后可按单号 q 查询主键。完整调用示例见 [演示脚本](../scripts/demo.mjs)。


新增的客户身份、商城 API、库存预留、配送管理与增量 SQL 见 [独立客户站](STORE.md)。
