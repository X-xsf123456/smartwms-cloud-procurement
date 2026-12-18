# 开发与项目展示

## 修改模块

1. 在 db/schema.sql 中维护字段、唯一键和引用关系。为现有库提供单独迁移并备份。开发库启动时不会改写已有表结构。
2. 在 dto/Forms 添加请求约束。列表查询集中在 Queries，库存写入统一经过 Stock。新增业务类型先增加权限检查与仓库范围测试，再开放路由。
3. 主数据前端配置位于 src/schema.ts，路由和图标在 pages.ts。Grid 管理分页、搜索与详情，Editor 管理资料，OrderEditor 管理多行单据。Axios 统一处理令牌、接口错误和重复请求标识。
4. 变更后运行后端测试、前端构建和页面验收。结构或行为变更同步到 docs。

## CSV

管理员从商品管理导出 UTF-8 CSV 后保留表头，填写新编码后导入。code、name、category_id、unit、cost 和 price 必填。category_id 使用分类详情的 ID，enabled 使用 true 或 false，图片目前使用 HTTP(S) URL。单批最多 500 条，文件上限 2 MB。重复 SKU、条码冲突或无效分类导致整批回滚。导出适合演示规模，会在浏览器汇总分页结果。

## 展示建议

先展示工作台、两仓库存与待处理预警，再演示部分收货、锁定后拦截出库、盘点期间库存变化导致重盘。切换 operator 展示仓库隔离。最后打开 WmsTest 的并发测试和数据库对账查询，说明业务失败时如何核对余额和流水。

简历描述可按实际参与情况调整。使用 Spring Boot 3、Vue 3、MySQL 和 Redis 实现仓储管理系统，支持多仓授权、采购分批收货、出库和盘点。通过订单行锁、版本条件更新、唯一约束与事务保证库存和流水一致，使用 MockMvc 和真实数据库验证并发扣减与失败回滚。

## GitHub

提交源码、SQL、package-lock.json、Dockerfile、Compose、测试与文档。提交前检查 git status 和 git diff --cached，确认 .local、.env、target、dist、node_modules、日志、真实用户信息和令牌未暂存。仓库截图只使用演示数据。根据团队要求决定许可证和发布范围。


新增的客户身份、商城 API、库存预留、配送管理与增量 SQL 见 [独立客户站](STORE.md)。
