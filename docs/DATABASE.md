# 数据库关系

使用 MySQL 8.4、InnoDB、utf8mb4、BIGINT 主键及外键。主要业务表记录 created_at 和 updated_at。时间按东八区解释，数量为整件，单价 DECIMAL(14,2)，单据金额 DECIMAL(24,2)，服务端以 BigDecimal 计算。

| 关系 | 用途和约束 |
|---|---|
| sys_user → sys_user_role → sys_role | 每个账号分配一个角色。账号唯一，停用保留历史 |
| sys_role → sys_role_permission → sys_permission | 角色和权限多对多。超级管理员权限固定 |
| sys_user → sys_user_warehouse → warehouse | 普通角色按授权仓库过滤，超级管理员可访问全部 |
| sys_login_log、sys_operation_log | 登录、写操作及失败记录，按账号和模块建立时间索引 |
| product_category → product | 分类 parent_id 自引用，写入排除循环。商品 code 是 SKU，条码允许多个 NULL |
| supplier → purchase_order → purchase_order_item | 采购数量、价格、累计已收数量和状态 |
| purchase_order → inbound_order → inbound_order_item | 一单多次收货，无关联时为其他入库 |
| customer → outbound_order → outbound_order_item | 客户可空，空值代表其他出库 |
| stocktake_order → stocktake_order_item | 实盘 qty、账面 book_qty、快照 book_version、生成列 difference |
| order_recycle → sys_user | 单据类型 kind 与 order_id 为联合主键，记录删除人和时间。恢复仅移除该标记，操作日志保留 |
| record_recycle → sys_user | 基础资料、库存和系统记录按 kind 与 record_id 唯一标记，was_enabled 保留原状态 |
| order_history | 彻底删除非草稿时留存主单、明细和金额快照。按原仓库汇入历史报表，不提供恢复操作 |
| inventory_daily_removed | 彻底删除流水时累计仓库、商品、日期、类型对应的数量变化与锁定量变化，不含逐笔明细 |
| warehouse + product → inventory | 联合唯一，qty、locked、available、safety、version |
| inventory_transaction | 订单号与商品唯一，记录前后数量、变化量、锁定变化及操作人 |
| inventory → inventory_alert → inventory_alert_record | 每个库存组合一条当前预警，事件和处理记录一对多 |

四类业务主单均关联仓库和制单人，保存审核人、执行人和时间。每张单的商品不可重复。库存流水以单号和 kind 追溯来源。普通删除仅移入回收站。彻底删除前检查关联关系，非草稿单据在同一事务内保存历史归档。

## 对账查询

以下查询应返回零行。初始库存必须由入库或盘点建立。

```sql
SELECT i.warehouse_id, i.product_id, i.qty, i.locked,
       COALESCE(SUM(t.delta),0) AS ledger_qty,
       COALESCE(SUM(t.locked_delta),0) AS ledger_locked
FROM inventory i
LEFT JOIN (
  SELECT warehouse_id,product_id,delta,locked_delta FROM inventory_transaction
  UNION ALL
  SELECT warehouse_id,product_id,delta,locked_delta FROM inventory_daily_removed
) t
  ON i.warehouse_id=t.warehouse_id AND i.product_id=t.product_id
GROUP BY i.id
HAVING i.qty<>ledger_qty OR i.locked<>ledger_locked;
```

建表和索引见 [schema.sql](../smartwms-server/src/main/resources/db/schema.sql)。开发库种子见 [data.sql](../smartwms-server/src/main/resources/db/data.sql)。脚本面向空库，不承担在线结构迁移。


新增的客户身份、商城 API、库存预留、配送管理与增量 SQL 见 [独立客户站](STORE.md)。
