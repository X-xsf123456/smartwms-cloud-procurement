import assert from 'node:assert/strict'
import { resolve } from 'node:path'
import { chromium } from 'playwright-core'
import { preview } from 'vite'

if (process.env.WMS_STORE_TEST !== '1' || !process.env.WMS_TEST_PASSWORD)
  throw Error('Use the isolated test backend on 8191 and set WMS_STORE_TEST=1 and WMS_TEST_PASSWORD')
const target = 'http://127.0.0.1:8191'
const web = await preview({
  configFile: false,
  preview: { host: '127.0.0.1', port: 4188, strictPort: true, proxy: { '/api': target } },
})
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const page = await browser.newPage({ viewport: { width: 1500, height: 860 } })
page.setDefaultTimeout(10000)
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
page.on('response', (r) => {
  if (r.status() >= 400) errors.push(r.status() + ' ' + r.url())
})
const btn = (where, name) => where.getByRole('button', { name, exact: true })
const box = page.locator('.el-message-box')
const table = page.locator('.list .el-table')
const rows = table.locator('.el-table__row')
const row = (no) => rows.filter({ hasText: no })
const toggleAll = () => table.locator('thead .el-checkbox').first().click()
const batch = page.locator('.batch-action')
const capture = async (name) => {
  if (process.env.CAPTURE) {
    if (name !== 'recycle-failure') await page.waitForFunction(() => !document.querySelector('.el-message'))
    await page.screenshot({ path: resolve(process.env.CAPTURE, name + '.png'), animations: 'disabled' })
  }
}
async function confirm(label) {
  await btn(box, label).click()
  await box.waitFor({ state: 'hidden' })
  await page.waitForFunction(() => !document.querySelector('.el-loading-mask'))
}
let token = ''
async function api(path, data) {
  const r = await fetch(target + '/api/v1' + path, {
    method: data ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: JSON.stringify(data),
  })
  assert.equal(r.status, 200, path)
  return (await r.json()).data
}
const mark = 'd' + Date.now()
async function create(kind, partner, actions = [], product = 1) {
  const no = await api('/orders/' + kind, {
    warehouse_id: 1,
    partner_id: partner,
    remark: mark,
    items: [{ product_id: product, qty: 1 }],
  })
  const id = (await api('/' + kind + '?q=' + no)).rows[0].id
  for (const action of actions) await api('/orders/' + kind + '/' + id + '/' + action, {})
  return { no, id }
}
async function filter(text) {
  const input = page.locator('.toolbar .el-input__inner').first()
  await input.fill(text)
  await input.press('Enter')
}
try {
  token = (await api('/auth/login', { username: 'admin', password: process.env.WMS_TEST_PASSWORD })).token
  const a = await create('purchase', 1, ['submit', 'approve'])
  await create('inbound', a.id, ['submit', 'approve', 'confirm'])
  const b = await create('purchase', 1)
  const c = await create('purchase', 1, ['submit'])
  const before = (await api('/inventory?product=1&warehouse=1')).rows[0]
  await page.addInitScript((value) => sessionStorage.setItem('wms', value), token)
  await page.goto('http://127.0.0.1:4188/purchase/list')
  await row(c.no).waitFor()
  await filter(mark)
  await page.getByText('共 3 条').waitFor()
  assert.equal(await row(c.no).locator('input[type=checkbox]').isDisabled(), true)
  assert.equal(await btn(row(c.no), '删除').count(), 0)
  const firstRowTop = (await rows.first().boundingBox()).y
  await toggleAll()
  await page.getByText('清空选择').waitFor()
  assert.equal((await rows.first().boundingBox()).y, firstRowTop)
  assert.match(await batch.innerText(), /2/)
  await capture('recycle-select')
  await batch.click()
  assert.equal(await box.locator('li').count(), 2)
  await capture('recycle-confirm')
  await confirm('取消')
  assert.equal(await rows.count(), 3)
  await batch.click()
  await confirm('确认删除')
  await page.getByText('共 1 条').waitFor()
  assert.ok(await batch.isDisabled())
  await btn(page, '回收站').click()
  await row(a.no).waitFor()
  assert.equal(await btn(row(b.no), '编辑').count(), 0)
  await capture('recycle-list')
  await btn(row(a.no), '详情').click()
  await page.locator('.el-drawer').getByText('删除时间').waitFor()
  await page.locator('.el-drawer__close-btn').click()
  await page.locator('.el-drawer').waitFor({ state: 'hidden' })
  await btn(row(a.no), '恢复').click()
  await confirm('确认恢复')
  await row(a.no).waitFor({ state: 'detached' })
  await btn(page, '返回列表').click()
  await btn(row(a.no), '删除').click()
  await confirm('确认删除')
  await row(a.no).waitFor({ state: 'detached' })
  await btn(page, '回收站').click()
  await row(a.no).waitFor()
  await filter(mark)
  await page.getByText('共 2 条').waitFor()
  await toggleAll()
  await batch.click()
  await confirm('确认恢复')
  await page.getByText('共 0 条').waitFor()
  await btn(page, '返回列表').click()
  await row(a.no).getByText('已完成').waitFor()
  const after = (await api('/inventory?product=1&warehouse=1')).rows[0]
  assert.equal(before.qty, after.qty)
  assert.equal(before.version, after.version)
  await api('/orders/purchase/' + c.id + '/cancel', {})
  for (let i = 0; i < 16; i++)
    await api('/master/product', {
      name: '批量测试' + i,
      code: mark + '-' + i,
      category_id: 1,
      unit: '个',
      enabled: true,
      cost: 2,
      price: 3,
    })
  await page.locator('nav a[href="/product/list"]').click()
  await page.waitForURL('**/product/list')
  await filter(mark)
  await page.getByText('共 16 条').waitFor()
  await toggleAll()
  await page.locator('.btn-next').click()
  await row(mark + '-0').waitFor()
  assert.ok(await batch.isDisabled())
  await btn(row(mark + '-0'), '删除').click()
  await confirm('确认删除')
  await page.getByText('共 15 条').waitFor()
  await rows.nth(14).waitFor()
  await toggleAll()
  await batch.click()
  await confirm('确认删除')
  await page.getByText('共 0 条').waitFor()
  const purge = page.locator('.batch-purge')
  const count = async (n) => page.getByText('共 ' + n + ' 条', { exact: true }).waitFor()
  const openTrash = async (n, term = mark) => {
    await btn(page, '回收站').click()
    await page.waitForFunction(() => !document.querySelector('.el-loading-mask'))
    await filter(term)
    await count(n)
    await page.waitForFunction(() => !document.querySelector('.el-loading-mask'))
  }
  await openTrash(16)
  await rows.nth(14).waitFor()
  await toggleAll()
  await capture('master-recycle')
  await purge.click()
  await box.getByText(/无法撤销/).waitFor()
  await capture('purge-warning')
  await confirm('取消')
  assert.equal(await rows.count(), 15)
  await batch.click()
  await confirm('确认恢复')
  await count(1)
  await btn(row(mark + '-0'), '彻底删除').click()
  await confirm('确认彻底删除')
  await count(0)
  await btn(page, '返回列表').click()
  await filter(mark)
  await count(15)
  await toggleAll()
  await batch.click()
  await confirm('确认删除')
  await count(0)
  await openTrash(15)
  await toggleAll()
  await purge.click()
  await confirm('确认彻底删除')
  await count(0)
  for (const deleted of ['true', 'false'])
    assert.equal((await api('/product?q=' + mark + '&deleted=' + deleted)).total, 0)
  console.log('Master restore and permanent deletion passed')
  const name = '验收' + mark
  const testProduct = await api('/master/product', {
    name,
    code: mark,
    category_id: 1,
    unit: '件',
    enabled: true,
    cost: 1,
    price: 2,
  })
  await create('inbound', null, ['submit', 'approve', 'confirm'], testProduct)
  async function navigate(path) {
    await page.locator('nav a[href="' + path + '"]').click()
    await page.waitForURL('**' + path)
    await btn(page, '回收站').waitFor()
    await page.waitForFunction(() => !document.querySelector('.el-loading-mask'))
  }
  for (const [path, locked] of [
    ['/inventory/list', true],
    ['/inventory/transactions', false],
    ['/inventory/alerts', false],
  ]) {
    await navigate(path)
    await filter(mark)
    await count(1)
    await btn(row(name), '删除').click()
    await confirm('确认删除')
    await count(0)
    await openTrash(1)
    assert.equal(await btn(row(name), '彻底删除').isDisabled(), locked)
    if (locked) await capture('inventory-recycle')
    await btn(row(name), '恢复').click()
    await confirm('确认恢复')
    await count(0)
  }
  console.log('Inventory, transactions and alerts passed')
  for (const path of [
    '/warehouse/list',
    '/product/categories',
    '/supplier/list',
    '/customer/list',
    '/system/users',
    '/system/roles',
    '/system/permissions',
    '/system/logs',
    '/inbound/list',
    '/outbound/list',
    '/stocktake/list',
  ]) {
    await navigate(path)
    if (path.startsWith('/system/')) {
      await rows.first().waitFor()
      if (path === '/system/roles') assert.ok(await btn(row('SUPER_ADMIN'), '删除').isDisabled())
      if (path === '/system/permissions') assert.ok(await btn(row('system'), '删除').isDisabled())
      if (path === '/system/users')
        assert.ok(await btn(rows.filter({ hasText: 'admin' }).first(), '删除').isDisabled())
    }
    await btn(page, '回收站').click()
    await btn(page, '返回列表').waitFor()
    await page.waitForFunction(() => !document.querySelector('.el-loading-mask'))
    assert.ok(await purge.isDisabled())
    assert.ok(await batch.isDisabled())
    if (path === '/system/logs') {
      await Promise.all([
        page.waitForResponse((r) => r.url().includes('/api/v1/logins?') && r.status() === 200),
        page.getByText('登录日志', { exact: true }).click(),
      ])
      assert.ok(await purge.isDisabled())
    }
  }
  console.log('All management recycle pages passed')
  assert.deepEqual(errors, [])
  console.log(
    'Order selection, cancel, batch and single deletion/restore, history, stock, page fallback and master batch passed',
  )
} catch (error) {
  await capture('recycle-failure')
  throw error
} finally {
  if (token) await api('/auth/logout', {})
  await browser.close()
  await web.close()
}
