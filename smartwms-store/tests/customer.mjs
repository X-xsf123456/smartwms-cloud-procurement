import { chromium } from 'playwright-core'
import { preview } from 'vite'
import assert from 'node:assert/strict'
import { resolve } from 'node:path'

if (process.env.WMS_STORE_TEST !== '1')
  throw Error('Use an isolated test instance on port 8191 and set WMS_STORE_TEST=1')
const target = 'http://127.0.0.1:8191'
const site = (port, root) =>
  preview({
    root: resolve(root),
    configFile: false,
    preview: { host: '127.0.0.1', port, strictPort: true, proxy: { '/api': target } },
  })
const web = await site(4188, '../smartwms-web'),
  store = await site(4190, '.')
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const p = await browser.newPage({ viewport: { width: 390, height: 844 } }),
  staff = await browser.newPage({ viewport: { width: 1500, height: 960 } })
const errors = []
for (const page of [p, staff]) {
  page.setDefaultTimeout(9000)
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('response', (r) => {
    if (r.status() >= 400) errors.push(r.status() + ' ' + r.url())
  })
  page.on('dialog', (dialog) => dialog.accept())
}
let token = ''
async function api(path, data) {
  const res = await fetch(target + '/api/v1' + path, {
    method: data ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
    body: JSON.stringify(data),
  })
  const r = await res.json()
  assert.equal(r.code, 200, r.message)
  return r.data
}
async function capture(page, name) {
  if (process.env.CAPTURE)
    await page.screenshot({ path: resolve(process.env.CAPTURE, name + '.png'), fullPage: true })
}
const btn = (page, name) => page.getByRole('button', { name, exact: true })

const seed = String(Date.now())
const phone = '133' + seed.slice(-8)
const email = 'shop' + seed + '@example.org'
const photo = await p.evaluate(() => {
  const c = document.createElement('canvas')
  c.width = 320
  c.height = 320
  const ctx = c.getContext('2d')
  ctx.scale(2 / 3, 2 / 3)
  ctx.fillStyle = '#95d4fc'
  ctx.fillRect(0, 0, 480, 480)
  for (const [color, x, y, r] of [
    ['#fff6b0', 338, 133, 67],
    ['#2bb3a5', 110, 510, 301],
    ['#005472', 405, 510, 267],
  ]) {
    ctx.beginPath()
    ctx.fillStyle = color
    ctx.arc(x, y, r, 0, Math.PI * 2)
    ctx.fill()
  }
  return c.toDataURL('image/jpeg')
})
const upload = async () => {
  const dialog = staff.locator('.avatar-edit')
  await dialog.locator('input[type=file]').setInputFiles({
    name: 'avatar.jpg',
    mimeType: 'image/jpeg',
    buffer: Buffer.from(photo.split(',')[1], 'base64'),
  })
  await dialog.locator('canvas').waitFor()
  await dialog.getByLabel('头像缩放').press('End')
  await dialog.locator('canvas').press('ArrowUp')
  await dialog.getByLabel('头像缩放').press('PageDown')
  await btn(staff, '保存头像').click()
}
const confirm = async () => {
  await staff.locator('.el-message-box .el-button--primary').click()
  await staff.locator('.el-message-box').waitFor({ state: 'hidden' })
}
try {
  const buyer = await api('/store/register', {
    name: '示例客户',
    phone,
    password: 'StoreTest!01',
  })
  token = buyer.token
  const emailCode = (await api('/store/binding-code', { purpose: 'bind', identifier: email })).preview
  const updated = await api('/store/profile', {
    name: '夏小满',
    avatar: photo,
    email,
    emailCode,
    currentPassword: 'StoreTest!01',
  })
  await api('/store/addresses', {
    recipient: '示例收件人',
    phone: '10000000000',
    address: '云仓园区 3 号楼 · 示例收货点',
    preferred: true,
  })
  await p.addInitScript((t) => sessionStorage.setItem('shop-token', t), token)
  await p.goto('http://127.0.0.1:4190/account')
  await p.locator('.preview img').waitFor()
  await staff.goto('http://127.0.0.1:4188/login')
  await staff.getByPlaceholder('请输入登录账号').fill('admin')
  await staff.getByPlaceholder('请输入密码').fill('WmsDemo!2026')
  await staff.getByRole('button', { name: '登录系统' }).click()

  await staff.locator('nav a[href="/customer/list"]').click()
  const search = staff.getByPlaceholder('搜索名称、编号、账号、手机或邮箱')
  await search.fill(phone)
  await btn(staff, '查询').click()
  const row = staff.locator('.el-table__row').filter({ hasText: phone })
  await row.locator('.portrait img').waitFor()
  assert.equal(await row.locator('.portrait img').getAttribute('src'), updated.avatar)
  assert.ok((await row.innerText()).includes('夏小满'))
  await btn(row, '详情').click()
  const detail = staff.locator('.customer-profile')
  await detail.getByText(email).waitFor()
  assert.ok((await detail.innerText()).includes('示例收件人'))
  await staff.waitForTimeout(420)
  await capture(staff, 'customer-detail')
  await btn(detail, '更换头像').click()
  await upload()
  await confirm()
  await staff.waitForFunction(
    (prev) => document.querySelector('.customer-profile img')?.src !== prev,
    updated.avatar,
  )
  const after = await detail.locator('img').getAttribute('src')
  assert.ok(after)
  await p.getByLabel('显示名称').fill('未保存的字段')
  await p.evaluate(() => window.dispatchEvent(new Event('focus')))
  await p.waitForFunction((src) => document.querySelector('.preview img')?.src === src, after)
  assert.equal(await p.getByLabel('显示名称').inputValue(), '未保存的字段')
  await api('/store/profile', { name: '商城新昵称', avatar: '' })
  await staff.evaluate(() => window.dispatchEvent(new Event('focus')))
  await detail.getByText('商城新昵称').waitFor()
  assert.equal(await detail.locator('img').count(), 0)
  await staff.locator('.el-drawer__close-btn').click()
  await btn(staff, '更换我的头像').click()
  await upload()
  await staff.locator('.avatar-trigger img').waitFor()
  await staff.reload()
  await staff.locator('.avatar-trigger img').waitFor()
  await staff.locator('nav a[href="/system/users"]').click()
  await staff.locator('.el-table__row').filter({ hasText: 'admin' }).locator('img').waitFor()
  await btn(staff, '更换我的头像').click()
  await staff.locator('.avatar-edit').waitFor()
  await staff.waitForTimeout(420)
  await capture(staff, 'staff-avatar')
  await btn(staff, '移除头像').click()
  await confirm()
  await staff.locator('.avatar-trigger img').waitFor({ state: 'detached' })
  assert.deepEqual(errors, [])
  console.log(
    'Customer card, cross-site avatar updates, pending form, staff avatar save, reload and removal passed',
  )
} catch (e) {
  console.error(errors)
  await capture(staff, 'sync-fail')
  throw e
} finally {
  await browser.close()
  await store.close()
  await web.close()
}
