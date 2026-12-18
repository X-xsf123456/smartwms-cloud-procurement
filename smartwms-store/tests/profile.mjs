import { chromium } from 'playwright-core'
import { preview } from 'vite'
import assert from 'node:assert/strict'
import { resolve } from 'node:path'

if (process.env.WMS_STORE_TEST !== '1')
  throw Error('Use an isolated test server on 8191 and set WMS_STORE_TEST=1')
const app = await preview({
  configFile: false,
  preview: { host: '127.0.0.1', port: 4190, strictPort: true, proxy: { '/api': 'http://127.0.0.1:8191' } },
})
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
page.setDefaultTimeout(8000)
page.on('dialog', (dialog) => dialog.accept())
const errors = []
page.on('pageerror', (err) => errors.push(err.message))
const username = 'profile' + Date.now()
const newUser = 'lin_' + username.slice(-6)
const password = 'ProfileTest!01'
const button = (name) => page.getByRole('button', { name, exact: true })
const field = (name) => page.getByLabel(name, { exact: true })
async function capture(filename) {
  if (process.env.CAPTURE)
    await page.screenshot({ path: resolve(process.env.CAPTURE, filename + '.png'), fullPage: true })
}
async function sign(login, create = false) {
  await button('登录 / 注册').click()
  if (create) {
    await button('没有账号？立即注册').click()
    await page.getByPlaceholder('请输入姓名或企业名称').fill('示例客户')
  }
  await page.locator('input[autocomplete=username]').fill(login)
  await page.getByPlaceholder('至少 8 位').fill(password)
  await button(create ? '注册并登录' : '登录').click()
  await page.getByTitle('个人中心').click()
  await field('显示名称').waitFor()
}
try {
  await page.goto('http://127.0.0.1:4190')
  await sign(username, true)
  await field('显示名称').fill('新昵称')
  await field('登录账号').fill('abc')
  await button('取消修改').click()
  assert.equal(await field('显示名称').inputValue(), '示例客户')
  assert.equal(await field('登录账号').inputValue(), username)
  const photo = await page.evaluate(() => {
    const c = document.createElement('canvas')
    c.width = 640
    c.height = 420
    const ctx = c.getContext('2d')
    ctx.fillStyle = '#82dace'
    ctx.fillRect(0, 0, c.width, c.height)
    ctx.fillStyle = '#fff1b4'
    ctx.beginPath()
    ctx.arc(392, 140, 64, 0, Math.PI * 2)
    ctx.fill()
    for (const [color, cx, cy] of [
      ['#16988d', 435, 430],
      ['#00594f', 132, 494],
    ]) {
      ctx.fillStyle = color
      ctx.beginPath()
      ctx.arc(cx, cy, 240, 0, Math.PI * 2)
      ctx.fill()
    }
    return c.toDataURL().split(',')[1]
  })
  const picker = page.waitForEvent('filechooser')
  await button('更换头像').click()
  await (
    await picker
  ).setFiles({ name: 'sample.png', mimeType: 'image/png', buffer: Buffer.from(photo, 'base64') })
  await button('放大').click()
  const stage = page.locator('canvas')
  const bounds = await stage.boundingBox()
  const before = await stage.evaluate((c) => c.toDataURL())
  await page.mouse.move(bounds.x + 100, bounds.y + 100)
  await page.mouse.down()
  await page.mouse.move(bounds.x + 73, bounds.y + 113)
  await page.mouse.up()
  assert.notEqual(await stage.evaluate((c) => c.toDataURL()), before)
  await button('使用头像').click()
  await field('显示名称').fill('林晓')
  await field('登录账号').fill(newUser)
  assert.ok(await button('保存修改').isDisabled())
  await field('当前密码').fill(password)
  await button('保存修改').click()
  await page.locator('header .buyer-avatar img').waitFor()
  assert.equal(await page.locator('.identity span').textContent(), '林晓')
  await page.reload()
  await page.locator('.preview img').waitFor()
  assert.equal(await field('登录账号').inputValue(), newUser)
  assert.equal(await field('显示名称').inputValue(), '林晓')
  await capture('account')
  await page.setViewportSize({ width: 390, height: 844 })
  await capture('account-mobile')
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390)
  await button('退出登录').click()
  await sign(newUser)
  await page.locator('header .buyer-avatar img').waitFor()
  await button('移除头像').click()
  await button('保存修改').click()
  await page.locator('header .buyer-avatar img').waitFor({ state: 'detached' })
  await page.reload()
  await field('显示名称').waitFor()
  assert.equal(await page.locator('header .buyer-avatar').innerText(), '林')
  assert.deepEqual(errors, [])
  console.log('Profile edit, crop, refresh, mobile, new login and avatar removal passed')
} finally {
  await browser.close()
  await app.close()
}
