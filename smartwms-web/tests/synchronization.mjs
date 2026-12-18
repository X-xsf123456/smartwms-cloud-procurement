import { chromium } from 'playwright-core'
import { preview } from 'vite'
import { resolve } from 'node:path'
import { randomUUID } from 'node:crypto'
import assert from 'node:assert/strict'

if (process.env.WMS_STORE_TEST !== '1' || !process.env.WMS_TEST_PASSWORD)
  throw Error('Use isolated database on 8191 and set WMS_STORE_TEST=1 and WMS_TEST_PASSWORD')
const target = 'http://127.0.0.1:8191'
const site = (port, root) =>
  preview({
    root: resolve(root),
    configFile: false,
    preview: { host: '127.0.0.1', strictPort: true, port, proxy: { '/api': target } },
  })
const web = await site(4185, '.')
const store = await site(4195, '../smartwms-store')
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const page = await browser.newPage({ viewport: { width: 1450, height: 900 } })
page.setDefaultTimeout(10000)
page.on('dialog', (d) => d.accept())
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
const button = (root, name) => root.getByRole('button', { name, exact: true })
async function call(token, path, data) {
  const r = await fetch(target + '/api/v1' + path, {
    method: data ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: JSON.stringify(data),
  })
  assert.equal(r.status, 200, path)
  return (await r.json()).data
}
let staff, buyer
try {
  staff = (await call(null, '/auth/login', { username: 'admin', password: process.env.WMS_TEST_PASSWORD }))
    .token
  const admin = (path, data) => call(staff, path, data)
  const code = 'sync' + Date.now()
  const product = await admin('/master/product', {
    name: code,
    code,
    unit: '盒',
    category_id: 1,
    price: 5,
    cost: 2,
    enabled: true,
  })
  async function draft(kind, qty) {
    const no = await admin('/orders/' + kind, { warehouse_id: 1, items: [{ product_id: product, qty }] })
    const { rows } = await admin('/' + kind + '?q=' + no)
    return rows[0]
  }
  async function receive(qty) {
    const { id } = await draft('inbound', qty)
    for (const op of ['submit', 'approve', 'confirm']) await admin('/orders/inbound/' + id + '/' + op, {})
  }
  await receive(5)
  const take = await draft('stocktake', 4)
  await receive(3)
  await page.addInitScript((value) => {
    if (location.port === '4185') sessionStorage.setItem('wms', value)
  }, staff)
  await page.goto('http://127.0.0.1:4185/stocktake/list')
  await button(page.locator('tr').filter({ hasText: take.order_no }), '编辑').click()
  const dialog = page.locator('.el-dialog')
  await dialog.getByText('已变化', { exact: true }).waitFor()
  assert.ok(await button(dialog, '保存草稿').isDisabled())
  await button(dialog, '重新盘点变动商品').click()
  const input = dialog.locator('.el-input-number input')
  assert.equal(await input.inputValue(), '')
  await input.fill('7')
  await input.blur()
  await button(dialog, '保存草稿').click()
  await page.locator('.el-message-box .el-button--primary').click()
  await dialog.waitFor({ state: 'hidden' })
  const item = (await admin('/orders/stocktake/' + take.id)).items[0]
  assert.equal(item.book_qty, 8)
  assert.equal(item.qty, 7)
  console.log('Stale stocktake, recount and updated balance passed')
  buyer = (await call(null, '/store/register', { username: code, password: randomUUID(), name: code })).token
  const shop = (path, data) => call(buyer, '/store' + path, data)
  const address = { recipient: '测试收件人', address: '测试地址甲', phone: '10000000000' }
  const id = await shop('/addresses', address)
  await shop('/selection', { productId: product, qty: 12, favorite: true })
  await page.addInitScript((value) => {
    if (location.port === '4195') sessionStorage.setItem('shop-token', value)
  }, buyer)
  await page.goto('http://127.0.0.1:4195/cart')
  await page.locator('.step button').first().click()
  await page.waitForFunction(() => document.querySelector('.step input')?.value === '8')
  await button(page, '去结算').click()
  await page.getByText(address.address, { exact: true }).waitFor()
  await page.waitForFunction(() => !document.querySelector('.split aside .primary')?.disabled)
  await shop('/addresses', { ...address, id, address: '测试地址乙' })
  const rejected = page.waitForResponse(
    (r) => r.url().endsWith('/store/orders') && r.request().method() === 'POST',
  )
  await button(page, '提交订单').click()
  assert.equal((await rejected).status(), 409)
  await page.getByText('测试地址乙', { exact: true }).waitFor()
  assert.equal((await shop('/orders')).length, 0)
  let failedRefresh = false
  await page.route(
    '**/api/v1/store/selection',
    async (r) => {
      failedRefresh = true
      await r.abort()
    },
    { times: 1 },
  )
  await button(page, '提交订单').click()
  await page.locator('dialog .timeline').waitFor()
  assert.ok(failedRefresh)
  const placed = await shop('/orders')
  assert.equal(placed.length, 1)
  assert.equal((await shop('/selection'))[0].qty, 0)
  await button(page, '关闭').click()
  assert.equal(await page.locator('a[title="购物车"] em').count(), 0)
  console.log('Stock drop, address recheck and committed order after failed refresh passed')
  await shop('/orders/' + placed[0].id + '/cancel', {})
  await shop('/logout', {})
  buyer = null
  await button(page, '刷新').click()
  await page.locator('dialog .auth').waitFor()
  await button(page, '关闭').click()
  await page.waitForURL('http://127.0.0.1:4195/')
  await page.locator('.products .card').first().waitFor()
  assert.deepEqual(errors, [])
  console.log('Expired session recovery passed')
} finally {
  if (staff) await call(staff, '/auth/logout', {})
  if (buyer) await call(buyer, '/store/logout', {})
  await browser.close()
  await store.close()
  await web.close()
}
