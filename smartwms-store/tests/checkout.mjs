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
const user = 'buyer' + Date.now()
try {
  token = (await api('/auth/login', { username: 'admin', password: 'WmsDemo!2026' })).token
  const no = await api('/orders/inbound', { warehouse_id: 1, items: [{ product_id: 1, qty: 5 }] })
  const id = (await api('/inbound?q=' + no)).rows[0].id
  for (const step of ['submit', 'approve', 'confirm']) await api('/orders/inbound/' + id + '/' + step, {})
  const stock = async () => (await api('/inventory?warehouse=1&product=1')).rows[0]
  const initial = await stock()
  await p.goto('http://127.0.0.1:4190')
  await p.getByLabel('搜索商品').fill('SKU-1001')
  await p.waitForURL('**/?q=SKU-1001')
  assert.equal(await p.locator('.card').count(), 1)
  await btn(p, '收藏商品').first().click()
  await btn(p, '加入购物车').first().click()
  await p.getByTitle('购物车', { exact: true }).click()
  await btn(p, '去结算').click()
  await btn(p, '没有账号？立即注册').click()
  await p.locator('input[autocomplete="username"]').fill(user)
  await p.getByPlaceholder('请输入姓名或企业名称').fill('示例客户')
  await p.getByPlaceholder('至少 8 位').fill('StoreTest!01')
  await btn(p, '注册并登录').click()
  await p.waitForURL('**/checkout')
  await btn(p, '新增地址').click()
  await p.getByPlaceholder('收货人姓名').fill('演示收件人')
  await p.getByPlaceholder('联系电话').fill('10000000000')
  await p.getByPlaceholder('省市区、街道和门牌号').fill('上海市 · 演示地址 1 号')
  await btn(p, '保存地址').click()
  await p.locator('dialog').waitFor({ state: 'hidden' })
  await p.locator('.toast').waitFor({ state: 'hidden' })
  await capture(p, 'checkout')
  await btn(p, '提交订单').click()
  await p.locator('dialog .timeline').waitFor()
  const order = (await p.locator('dialog .stack .row b').first().innerText()).trim()
  assert.match(order, /^WE-/)
  assert.equal((await stock()).locked, initial.locked + 1)
  assert.equal((await stock()).qty, initial.qty)
  console.log('Order reserved', order)
  await staff.goto('http://127.0.0.1:4188/login')
  await staff.getByPlaceholder('请输入登录账号').fill('admin')
  await staff.getByPlaceholder('请输入密码').fill('WmsDemo!2026')
  await staff.getByRole('button', { name: '登录系统' }).click()
  await staff.locator('nav a[href="/outbound/list"]').click()
  const row = staff.locator('.el-table__row').filter({ hasText: order })
  const accept = async () => {
    await staff.locator('.el-message-box .el-button--primary').click()
    await staff.locator('.el-message-box').waitFor({ state: 'hidden' })
  }
  for (const step of ['通过', '确认出库']) {
    await btn(row, step).click()
    await accept()
  }
  await btn(row, '登记发货').click()
  await staff.getByPlaceholder('承运方名称').fill('演示配送中心')
  await staff.getByPlaceholder('运单号').fill('TEST-1001')
  await btn(staff, '确认发货').click()
  await accept()
  await row.getByText('已发货').waitFor()
  assert.equal((await stock()).qty, initial.qty - 1)
  assert.equal((await stock()).locked, initial.locked)
  console.log('Approved, deducted and dispatched')
  await p.reload()
  await p.getByText(/TEST-1001/).waitFor()
  await capture(p, 'tracking')
  await btn(p.locator('dialog'), '确认收货').click()
  await p.locator('dialog').getByText('已签收', { exact: true }).waitFor()
  await btn(p, '关闭').click()
  await p.getByTitle('消息中心').click()
  await btn(p, '全部已读').click()
  await btn(p, '全部已读').waitFor({ state: 'hidden' })
  await p.getByTitle('个人中心').click()
  await btn(p, '退出登录').click()
  await btn(p, '登录 / 注册').click()
  await p.locator('input[autocomplete="username"]').fill(user)
  await p.getByPlaceholder('至少 8 位').fill('StoreTest!01')
  await btn(p, '登录').click()
  await p.getByTitle('个人中心').waitFor()
  await p.getByText('我的收藏').click()
  await p.locator('.card').waitFor()
  assert.equal(await p.locator('.card').count(), 1)
  await p.getByText('我的订单').click()
  await btn(p, '再买一次').click()
  await btn(p, '去结算').click()
  await btn(p, '提交订单').click()
  await btn(p.locator('dialog'), '取消订单').click()
  await p.locator('dialog').getByText('已取消', { exact: true }).waitFor()
  assert.equal((await stock()).locked, initial.locked)
  assert.equal((await stock()).qty, initial.qty - 1)
  assert.deepEqual(errors, [])
  console.log('Received, read, re-login, favorite, reorder and cancel passed')
} catch (e) {
  console.error(errors, (await p.locator('body').innerText()).slice(-420))
  await capture(p, 'fail')
  await capture(staff, 'fail-staff')
  throw e
} finally {
  await browser.close()
  await store.close()
  await web.close()
}
