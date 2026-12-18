# 云仓优选 · SmartWMS 客户端

[客户商城](http://127.0.0.1:5190/) 和 [仓库管理后台](http://127.0.0.1:5188/) 是两个独立构建的 Vue 应用，共用 Spring Boot 的商品、库存与出库事务。可同时登录进行演示。

![商城首页](screens/store1440.png)

## 开始体验

本工作区的客户演示账号为 `buyer`，演示密码为 `WmsDemo!2026`。也可以在商城右上角「登录 / 注册」中选择「立即注册」。注册会建立独立登录账号和关联的线上客户资料。客户的显示名称可自行修改，客户管理和出库单会显示最新昵称，业务档案单独保留原名称。

1. **选品**。可按名称、分类、SKU 或规格搜索，筛选有货、按价格和库存排序。点商品图片查看详情。商品可购量为单个启用仓库可提供的最大数量，后台图片地址优先于演示插图。
2. **收藏和加购**。访客的收藏和购物车留在当前浏览器，登录时与账户合并。登录后保存至 MySQL，其他设备登录同一客户账号可读取。共享电脑使用后请退出账号。
3. **结算**。购物车结算全部商品，可改数量或移除。新增地址、指定默认地址、选择本次收货地址，填写可选备注。当前按线下结算处理，未接入支付、运费或发票服务。
4. **出库**。后台使用 admin 或授权仓管，在「出库管理」查找以 WE- 开头的单号。详情可查看收件信息。点「通过」，再「确认出库」。审核通过后客户不能自行取消，出库前仓管可取消。
5. **发货**。在已出库的线上订单点「登记发货」，填写承运方和运单号。前台展示承运数据和真实仓储事件。未接入快递公司实时位置和途经网点。
6. **签收**。客户的「我的订单」支持按状态筛选，查看单据、配送进度、确认收货或再买一次。复购按当前售价加入购物车，跳过下架或数量不足的商品。消息中心支持跳转订单和全部已读。前台可手动刷新订单，页面可见时每 30 秒更新消息和当前订单页。

| 手机商城 | 确认订单 | 查看进度 |
|---|---|---|
| ![商城](screens/store390.png) | ![结算](screens/checkout.png) | ![配送](screens/tracking.png) |

## 采购清单

进入 [采购清单](http://127.0.0.1:5190/lists)，按名称、SKU、分类或收藏选商品。也可从购物车或「我的订单」选择「转为采购清单」。填写名称后保存，登录同一账号时可以切换、改名、修改数量和删除清单。访客可临时编辑、导出和补货，点击「登录后保存」后完成登录即可将当前清单存入账号。未保存的编辑在刷新页面后会丢失。

「批量粘贴」可直接接收从 Excel 复制的 SKU 和数量两列，或使用空格、英文逗号、中文逗号分隔。重复 SKU 的数量与当前清单累计。出现无效行时会标出行号，需修正后再合并。每个账号最多保存 30 份，每份最多 100 款，每款 1 至 9999 件。CSV 包含当前价格、小计、可购数量和库存提示，前两列可复制回来。

```text
SKU 数量
SKU-1001 2
SKU-2001 8
```

「补齐到购物车」按目标数量增加缺口。例如目标为 8 包，购物车已有 3 包时只加 5 包。已经超过目标数量的款式保留原数。清单预估按当前售价计算，缺货项仍计入预估，下架项不计价。补齐时跳过缺货、下架项并请求确认。可购项从预览到提交之间如遇变价或库存不足，整批取消并刷新商品。实际下单时才会校验单仓能否配齐并预留库存。删除清单不影响购物车、收藏或历史订单。

[桌面清单预览](screens/lists-1440.png) · [手机清单预览](screens/lists-390.png)

## 登录与注册

在商城右上角选择「登录 / 注册」。手机号支持中国大陆 11 位号码，可带 +86。邮箱和账号不区分大小写。

- 注册时分栏填写账号、手机号、邮箱，至少一项，可同时填写。填写邮箱后需要 6 位验证码。姓名或企业名称、密码必填。没有提供账号时自动分配，可在个人中心查看或修改。
- 密码登录使用账号或手机号。验证码登录只使用已验证邮箱。收货电话不参与登录。
- 找回密码需要已验证的邮箱。密码重置后所有设备需要重新登录。
- 老用户可用账号或手机号和原密码登录，在个人中心验证邮箱。曾用本机演示码验证的邮箱切换到真实发信后需要重新验证。忘记密码且没有已验证邮箱时需联系管理员核实身份。

| 密码登录 | 邮箱验证码登录 | 找回密码 |
|---|---|---|
| ![登录](screens/auth-login.png) | ![验证码登录](screens/auth-code.png) | ![找回密码](screens/auth-reset.png) |

| 注册 | 邮箱注册 |
|---|---|
| ![注册](screens/auth-register.png) | ![邮箱注册](screens/auth-email.png) |

QQ 邮箱配置和本地测试方式见 [验证码配置](OTP.md)。

## 个人中心

点击右上角头像，进入 [个人中心](http://127.0.0.1:5190/account)。电脑端和手机端都可以预览资料，点击「保存修改」后生效。「取消修改」还原未保存的内容。

- 点击头像或「更换头像」，选择不超过 5 MB 的 JPG、PNG 或 WebP。拖动或使用方向键移动图片，调节缩放并点击「使用头像」。移除后恢复为显示名称的首个字符。
- 显示名称最长 60 个字符。修改后，后台客户管理会显示新名称，原有业务档案保持独立。
- 可添加手机号或邮箱，也可清空后保存以解除绑定。添加、更换和解绑均需输入当前密码，添加或更换邮箱还需验证新邮箱。手机号免验证码，仅作登录标识。不会自动使用收货地址中的电话。
- 登录账号为 3–40 位英文字母、数字、点、下划线或短横线，字母统一转成小写。更换时输入当前密码，之后用新账号和原密码登录。订单、收货地址和收藏仍绑定原客户 ID。

![个人中心](screens/account.png)

## 后台客户管理和头像

进入[客户管理](http://127.0.0.1:5188/customer/list)，可按账号、手机号、邮箱、名称或编号查询。线上客户的头像、显示名称、账号和绑定信息来自商城，切回后台窗口或打开详情时刷新。详情单独显示默认收货地址和业务档案，编辑业务联系人不会改变登录方式或历史单据。线下客户仍使用原有档案。

- 拥有基础资料权限的员工可查看客户详情。超级管理员可点击「更换头像」，裁剪、保存或移除线上客户的头像。确认后同步到商城，客户切回商城窗口或刷新即可看到。
- 每位员工可点击后台右上角头像更新自己的照片。员工头像独立保存，用户管理列表和详情同步展示。支持 JPG、PNG、WebP，文件上限 5 MB。
- 后台接口使用员工令牌。GET /api/v1/customer/{id} 读取详情，POST /api/v1/master/customer/{id}/avatar 更新线上客户头像。GET 和 POST /api/v1/auth/avatar 读取和修改本人头像。写入时 avatar 传 320 × 320 JPEG 的 Data URL，空字符串移除。

![员工头像设置](screens/staff-avatar.png)

## 运行与升级

本机项目根目录运行 `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\local.ps1` 即可启动数据库、Redis、后端和两个网站。新电脑先按 [部署说明](DEPLOYMENT.md) 准备 API 与管理端，然后在新窗口执行

```powershell
Set-Location smartwms-store
npm.cmd ci
npm.cmd run dev
```

新开发库启动后可在项目根目录先执行 `node scripts/demo.mjs` 经业务接口入库，再执行 `node scripts/store-demo.mjs` 创建可选的客户演示账号。当前机器已经完成初始化，无需重复执行。脚本仅用于隔离开发环境。

开发模式在基础表和种子就绪后执行 [store.sql](../smartwms-server/src/main/resources/db/store.sql)。已有生产库先备份、核对脚本再执行该增量 SQL。新版 store.sql 会创建 store_verification、store_password_epoch、sys_user_avatar、store_identity 并补录旧账号，原密码和客户 ID 保持不变。无需重跑 data.sql。Docker 空卷由 Compose 顺序加载三个 SQL，客户站映射 http://127.0.0.1:8090/ ，可自行注册。已有 Docker 卷须手工补执行 store.sql。

## 扩充演示商品

本机已导入 [60 款商品清单](../scripts/catalog.csv)，新增仓储用品、清洁用品及茶水用品三个分类。清单中的价格和数量均为演示数据，商品示意图由商城本地提供。此 CSV 包含两仓入库数量，供配套脚本使用，与后台商品导入模板不同。

新建演示库若需复现，可在完成初始演示单据后运行 [catalog.mjs](../scripts/catalog.mjs)。脚本连接本机 8180 端口，使用 WH-SH 和 WH-HZ 仓库，经商品导入和两张入库单写入数据。以下命令在项目根目录执行。

```powershell
$env:WMS_DEMO_PASSWORD = (Get-Credential -UserName admin -Message "输入本机演示管理员密码").GetNetworkCredential().Password
try {
  node scripts/catalog.mjs
  if ($LASTEXITCODE -eq 0) { node scripts/catalog.mjs --apply }
} finally {
  Remove-Item Env:WMS_DEMO_PASSWORD
}
```

省略 --apply 仅做预检。已完成的同批次入库单不会重复入库。全新演示库有 5 款初始商品，导入后共 65 款。本机另有 1 款手动添加的笔记本电脑。

## 数据与安全边界

| 数据 | 用途 |
|---|---|
| store_account | 独立 BCrypt 口令和关联 customer，员工角色不授予客户权限 |
| store_identity | 登录账号、手机号、邮箱全局唯一，每个客户账号每种最多一条，防止与旧数字账号重名 |
| store_verification | 通过验证码的联系方式及验证标识，解绑时级联删除，本地预览记录与真实验证分开 |
| store_password_epoch | 重置密码时更新会话版本 |
| store_avatar | 按客户账号 ID 保存一张经服务端校验和重新编码的 320 × 320 JPEG，客户本人及有基础资料权限的员工可读取 |
| sys_user_avatar | 员工头像按员工 ID 单独保存，员工可维护本人头像 |
| store_list、store_list_item | 按客户账号保存带版本的清单及上次保存的商品信息，商品下架后仍可识别原清单明细 |
| store_address | 按客户隔离，新增、编辑、默认和删除 |
| store_selection | 购物车数量和收藏标记，客户与商品组成主键 |
| store_order | 与 outbound_order 一对一，保存地址快照、幂等标识、快递和签收时间 |
| store_hold | 订单与库存行的预留明细。仓库手动解锁不能占用此部分 |
| store_event | 客户订单的时间线和已读状态 |

客户使用 8 小时 Redis 随机会话，员工继续使用原有 JWT。后台停用客户后，后续客户请求被拒绝。系统用不可登录、无角色的 @store 账号标记自助下单的制单与流水来源。订单归属由服务端会话决定，客户不能指定发货仓、操作人或最终金额。

提交时锁定客户行、检查 requestId、本人地址、商品和购物车。服务端从可一次配齐所有明细的启用仓库中选取 ID 最小者。没有可用单仓时提示减少数量或分单。服务端按商品 ID 升序锁定库存，校验报价，按数据库售价重算金额。保存 PENDING 出库单和明细，增加 locked 并记流水，实存 qty 保持不变。发生冲突时整单回滚。同一客户使用相同 `requestId` 重试时，只有商品、数量、报价、收货信息和备注均一致才返回原单号，内容变更返回 409。结算页通过 `destination` 传递用户看到的 `recipient`、`phone`、`address`。服务端从本人地址簿取值并比对，地址已修改时返回 409，已删除时返回 404，页面重新加载后需要用户确认。提交成功后直接跳转订单详情，即使刷新购物车失败也会保留成功结果。

地址簿非空时保留一个默认地址。编辑时省略 `preferred` 会保留原设置。取消默认或删除默认地址后，优先设最近新增的其他地址为默认。仅有一个地址时，该地址始终为默认。

客户取消、仓库驳回或取消会释放预留。STORE_HOLD_HOURS 默认 24，按整数小时配置，最低为 1。系统按当前配置计算待审核截止时间，每分钟检查最多 100 单，逐单加锁复核后取消超时订单。已通过审核的单据不再自动取消。确认出库时同一事务同步减少实存与预留并写入出库流水。WMS 的 COMPLETED 表示出库完成，客户侧继续据发货与签收时间显示配送状态。

## API

统一前缀 `/api/v1/store`，沿用 code、message、data、timestamp 返回结构。公开接口为 GET /catalog、POST /login、POST /register、POST /code、POST /code-login 和 POST /reset-password。其余需要客户 Bearer 令牌。

| 方法 | 相对路径 | 主要字段和用途 |
|---|---|---|
| POST | /register | username、phone、email 至少填一项，可组合。旧版 identifier 只可单独传入。另需 name 和 password。填写邮箱时必传 code。密码至少 8 位，最多 72 个 UTF-8 字节 |
| POST | /code | identifier 填邮箱，purpose 为 register、login 或 reset |
| POST | /binding-code | 需本人会话。identifier 填待绑定邮箱，purpose 为 bind |
| POST | /code-login | identifier、code，返回与密码登录相同的会话 |
| POST | /reset-password | identifier、code、password，成功后重新登录 |
| POST | /login | identifier 填手机号或账号，另需 password。兼容原 username 字段 |
| GET | /me、/policy | 当前客户、待审核预留小时数 |
| POST | /profile | name 必填。修改 username、phone 或 email 需传 currentPassword。新增或验证邮箱需附 emailCode。phone 和 email 省略保留，传空字符串解绑。avatar 传 320 × 320 JPEG 的 Data URL，省略保留头像，传空字符串移除。成功返回更新后的本人资料 |
| POST | /logout | 注销会话 |
| GET / POST | /addresses | 读取或保存 id、recipient、phone、address、preferred |
| POST | /addresses/{id}/remove | 移除本人地址 |
| GET / POST | /lists | 读取本人的全部清单，或提交 name 和 items 数组，每行含 productId、qty。编辑时带 id 和 revision。成功返回清单 ID |
| POST | /lists/{id}/remove | 携带 revision 删除本人的清单，版本过期返回 409 |
| POST | /selection/fill | 提交 items，每行含 productId、qty、price。整批补齐目标数量，返回最新购物车和收藏数据 |
| GET / POST | /selection | 读取选品或按 productId 更新 qty 和 favorite |
| GET / POST | /orders | 读取本人订单或以 addressId、requestId、note、items 和可选 destination 提交订单 |
| POST | /orders/{id}/cancel、/orders/{id}/receive | 自行取消、确认收货 |
| GET / POST | /messages、/messages/read | 读取时间线、全部已读 |

订单明细 items 每行包含 productId、qty 和 price。单次最多 100 款，每款 1 至 9999 个单位。员工发货通过 POST /api/v1/shipments/{id}，要求 execute 权限和对应仓库授权，提交 carrier 与 trackingNo。

## 回归测试

后端按 [测试说明](TESTING.md) 执行。浏览器脚本需要 Edge、两站生产构建及独立测试库。每次执行会新增测试账号、入库 5 件、出库 1 件并完成复购取消。清单脚本还会在 4196 端口验证清单保存、导入导出、补齐购物车和历史订单转清单，临时订单会取消。请给 smartwms 账号单独授权空库 smartwms_store_test。以下命令从根目录运行，其他电脑请用本地配置替换 .local/env.ps1。

```powershell
. .\.local\env.ps1
$env:DB_NAME='smartwms_store_test'
$env:STORE_OTP_PREVIEW='true'
if (Get-ChildItem Env: | Where-Object { $_.Name -match '^STORE_SMTP_' -and $_.Value }) { throw '请在未配置发信凭据的独立测试环境运行' }
Set-Location smartwms-server
mvn.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8191"
```

在第二个窗口运行

```powershell
Set-Location smartwms-web
npm.cmd run build
Set-Location ../smartwms-store
npm.cmd run build
$env:WMS_STORE_TEST='1'
npm.cmd test
```

浏览器脚本在 4188、4190、4196 临时预览两个 dist，代理到 8191。覆盖访客加购、合并收藏、注册、地址、订单预留、审核、出库、登记发货、签收、已读、重新登录、复购和取消。测试结束关闭临时预览。auth.mjs 检查手机号和邮箱注册、验证码绑定邮箱、重复注册、三种标识密码登录、两种验证码登录、重置密码及移动端布局。customer.mjs 覆盖客户资料跨端显示、双向头像更新、未保存字段保护及员工头像持久化和移除。profile.mjs 单独注册测试用户，检查头像裁剪、修改登录账号、刷新和重新登录、移动端及移除头像。
