# SmartWMS
使用 Java 17、Spring Boot 3、MyBatis-Plus、MySQL 8、Redis 和 Vue 3 + TypeScript。先看 PROJECT_STATUS.md。
控制器只负责 HTTP，服务层执行授权和校验。仓库按登录身份过滤。金额用 BigDecimal。库存变更、单据状态和流水在同一事务中提交，必须防重复和超卖。保留历史单据。
开发环境与测试库隔离。禁止记录口令和令牌。使用真实接口，前端使用组合式 API。每阶段同步进度，执行 mvn test 与 npm.cmd run build 后据实记录。
