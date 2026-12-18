# 测试与核对

## 真实数据库集成测试

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\local.ps1 -TestOnly
```

其他机器按部署文档设置服务环境变量，在 smartwms-server 执行 `mvn.cmd test`。WmsTest 使用 Spring Boot、JUnit 5 和 MockMvc，请求走完整 Spring Security 过滤链。数据库固定为 smartwms_test，Redis 前缀 wms-test:。每次运行创建不同 SKU、测试用户和单据，保留结果，不清空业务库。测试库需要原始种子账户及权限。

| 测试方法 | 断言 |
|---|---|
| authentication | 正确与错误口令、未登录、退出后拒绝访问 |
| permissions | 三角色、跨仓查询和跨仓执行、授权确认 |
| uniqueSku | 商品新增及重复拒绝 |
| purchase | 后端计价、重复审核、部分收货、超收、重复确认、收齐完成 |
| outbound | 正常扣减、重复操作、库存不足 |
| rollbackMultipleProducts | 后一商品不足时前一商品余额和流水回滚 |
| concurrentOutbound | 两线程同时对 10 件库存各出库 7 件，一成功一失败，最终 3 件 |
| stocktake | 正式确认前无变动、盘亏、拒绝重复和过期快照 |
| alertsAndLocks | 锁定、阻止超可用量出库、处理、解锁恢复 |
| idempotency | 重复请求键只建一张草稿 |
| disabledUserLosesSession | 停用立即撤销会话且不能再登录，保留管理者会话 |
| invisibleDraft | 操作员不能越权读草稿，未确认盘点不新增库存 |
| threshold | 调整安全库存立即计算预警 |
| statistics | 缓存失效，接口统计与数据库合计一致 |
| recyclePurchasePreservesHistoryAndInventory | 已完成采购单的明细、关联入库、数量和流水保留，重复删除和恢复被拒绝 |
| recycleBatchIsAtomicAndRejectsStaleChanges | 校验批量上限、去重、整批回滚、旧页面操作拦截和逐单审计 |
| recycleEnforcesPermissionsAndWarehouseScope | 操作员权限、跨仓查询及写入限制、盘点单恢复 |
| masterBatchRejectsReferencedRowsWithoutPartialRemoval | 基础资料批量删除、缺失记录时整批回滚及外键保护 |
| allMastersRecycleWithoutLosingState | 五类基础资料可回收和恢复，原停用状态与删除人准确，可从回收站彻底删除 |
| purgeOrdersKeepsPostedAmountsAndRelatedDocuments | 在用记录禁止直接清除，关联单据限制，原表和明细删除、历史归档、月度金额保留、批量回滚 |
| recycledStockCannotBeSoldOrErasedWithBalance | 锁定与非零库存保护，回收期间商城可售量、预警处理、清除条件 |
| purgeFlowPreservesDailyTotals | 彻底清除两笔流水后，库存余额、日汇总与趋势保持一致 |
| recycleStaffAndSecuritySettings | 账号回收和会话失效，受保护账号与权限，独立操作和登录日志 |
| recycledCustomerRequiresFreshLoginAndKeepsOrders | 有待办订单的客户保护、旧会话失效、恢复时保留商城订单 |
| recyclePermissionsAndRolesAffectsExistingSessions | 权限变动对现有会话生效、角色回收后撤销会话、已分配角色禁止清除 |
| shipAndReceive | 商城未签收出库单禁止删除，签收后可以移入回收站 |
| stocktakeRejectsOutdatedCountsAtSaveAndSubmit | 旧盘点草稿在保存和提交时检测版本冲突，重新盘点后可保存 |
| recycledBalanceIsNotAnEmptyBin | 回收库存不能按零余额创建盘点单 |
| checkoutRejectsDifferentContentsUnderSameRequestId | 相同请求重试不重复预留，内容不同则拒绝 |
| checkoutRequiresConfirmationOfChangedAddress | 地址变更后阻止按旧信息提交 |
| switchingDefaultAddressKeepsExactlyOne | 省略默认选项保留设置，取消或删除默认地址后自动补位 |
| listsArePrivateAndCannotOverwriteNewerEdits | 清单按账号隔离，重名、越权、过期编辑和删除保护 |
| listRetainsArchivedProductsAndValidatesLines | 数量与重复项校验，下架商品保留清单快照 |
| fillCartIsAtomicAndOnlyTopsUp | 只补差额、重复补齐、收藏保留、价格及库存冲突回滚，库存不预留 |

## 浏览器与构建

```powershell
Set-Location smartwms-web
npm.cmd run build
npm.cmd run smoke
node tests/preview.mjs
```

依赖已启动的本地 API 和 Edge。smoke 使用 5188，preview 使用打包后的 dist 和临时 4188 端口。可用 BROWSER 指定本机 Chrome 通道 chrome。脚本检查三种账号的路由、页面、可见按钮和弹窗，收集异常与失败响应。

以下写入测试使用独立数据库 smartwms_store_test 上的本地测试后端，监听 8191。先构建两端并确保上海中心仓的 SKU-1001 有库存。测试会创建单据和临时账号，请串行运行。

```powershell
$env:WMS_STORE_TEST='1'
$env:WMS_TEST_PASSWORD = (Get-Credential -UserName admin -Message "输入测试库管理员密码").GetNetworkCredential().Password
try {
  npm.cmd run workflow
  node tests/synchronization.mjs
} finally {
  Remove-Item Env:WMS_TEST_PASSWORD
  Remove-Item Env:WMS_STORE_TEST
}
```

workflow 在 4187 启动管理端预览，验证今日流水日期与方向筛选、采购审核、采购入库、销售出库及按原数量盘点。每次执行后从实时库存表读取数量并断言。synchronization 在 4185 和 4195 启动双端预览，验证盘点重填、可售量下降、结算时地址变更、下单成功后购物车刷新失败及登录失效后的页面恢复。对账可用 [数据库文档](DATABASE.md) 中的 SQL。

集成测试与浏览器验收没有覆盖持续压力、所有非法输入、服务中断恢复或外部安全审计。当前机器的执行记录见 [项目进度](../PROJECT_STATUS.md)。


## 管理端删除与恢复

先在独立数据库 smartwms_store_test 上运行测试后端，监听本机 8191 端口。在 smartwms-web 完成生产构建后，通过环境变量 WMS_TEST_PASSWORD 提供该库管理员的测试口令，设置 WMS_STORE_TEST=1 并执行 `node tests/removal.mjs`。脚本在 4188 启动预览，测试结束后关闭预览。

脚本创建三张采购单和一张关联入库单，核对不可选状态、勾选时表格位置、取消确认、单条及批量删除与恢复、库存数量和版本。然后创建 16 条临时商品，验证翻页清除选择、末页删除后回退、取消清除、恢复和单条及批量彻底删除。另创建一款商品及对应入库单，核对库存中心三个列表的删除和恢复。检查全部回收站入口、日志标签切换和关键系统记录保护。测试库保留业务测试单据和对应入库流水。

## 客户站回归

后端共 51 项测试，包括 49 项集成测试和 2 项验证码配置测试。客户站测试覆盖验证码用途隔离、重放拒绝、限流、连续错误、拒绝短信验证码、重置密码后旧会话失效，以及生产环境禁止演示码。新增客户列表和详情资料同步、收货人信息隔离、员工与客户头像独立保存及操作权限验证。登录与注册测试覆盖独立及组合注册、账号和手机号密码登录、邮箱验证码登录、拒绝邮箱密码登录、旧账号兼容，重复和无效输入，密码校验、绑定、解绑与冲突回滚。个人资料测试覆盖头像保存与移除、账号变更、旧账号失效、保留地址、重名与错误密码、无效头像以及事务回滚。新增客户与员工身份隔离、取消与驳回解锁、发货签收、价格及地址防篡改、并发抢购、超时释放 6 项。浏览器双端验收流程见 [独立客户站](STORE.md)。
