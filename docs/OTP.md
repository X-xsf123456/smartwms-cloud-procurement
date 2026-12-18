# 云仓优选邮箱验证码

## 本机 QQ 邮箱

在 Windows 项目根目录运行以下命令，按提示输入 QQ 邮箱和 SMTP 授权码。授权码输入时隐藏。不要把邮箱和授权码写入命令行。

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\configure-mail.ps1
```

使用 local.ps1 重启后端。Windows 将邮箱和授权码保存在 %LOCALAPPDATA%\SmartWMS\mail\配置编号\qq-smtp.xml。邮箱地址以明文保存，授权码由当前 Windows 用户加密。.local/mail-profile.txt 仅保存本机配置编号。旧项目没有编号时仍可读取原有 .local/qq-smtp.xml。启用真实邮件时关闭验证码预览。换电脑或轮换授权码后重新配置并重启。

## 测试与部署

本机无发信设置、仅监听 127.0.0.1、启用 dev 且 STORE_OTP_PREVIEW=true 时支持标明用途的本机演示码。生产环境及已配置邮箱的后端不会返回验证码。生产部署通过运行环境提供下列配置。发送失败时接口返回 503。

| 环境变量 | 说明 |
|---|---|
| STORE_SMTP_HOST | 发信服务器主机名 |
| STORE_SMTP_PORT | 默认 465 使用隐式 TLS，其他端口使用强制 STARTTLS，例如 587 |
| STORE_SMTP_USER | SMTP 登录账号 |
| STORE_SMTP_PASSWORD | SMTP 授权码或专用密码 |
| STORE_SMTP_FROM | 可选，默认使用 SMTP 登录账号作为发件地址 |

## 账号与验证码

- 服务端生成 6 位数字，5 分钟有效。同一用途、同一邮箱 60 秒内只能请求一次，每个邮箱每小时最多 10 次、每天最多 20 次，服务端观察到的每个源地址每 10 分钟最多 40 次。代理部署需注意多个用户可能共享源地址。
- Redis 保存带密钥的验证码摘要。验证成功立即消费，连续 5 次错误后失效。注册、登录、重置和绑定的验证码互不通用。绑定需本人会话、当前密码和新邮箱的验证码。
- 登录及找回密码只使用已验证且启用的账号。未验证的旧用户可用账号或手机号加原密码登录后点击「个人中心 → 去验证」。解绑后不再接受旧邮箱的验证码。
- 重置密码后，其他设备的原会话失效。相关设计参考 [OWASP 找回密码指南](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html)。
- 端到端测试使用独立数据库和本地演示码，不应配置外部发信服务。步骤见 [客户站回归测试](STORE.md#回归测试)。
