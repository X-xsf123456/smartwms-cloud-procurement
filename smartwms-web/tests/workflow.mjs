import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { preview } from 'vite'
const isolated = process.env.WMS_STORE_TEST === '1'
if (isolated && !process.env.WMS_TEST_PASSWORD)
  throw Error('Set WMS_TEST_PASSWORD for the isolated test server')
if (!isolated && process.env.WMS_DEMO !== '1')
  throw Error('Set WMS_DEMO=1 to create orders in the local demo')
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const p = await browser.newPage({ viewport: { width: 1500, height: 960 } })
const testWeb = isolated
  ? await preview({
      configFile: false,
      preview: {
        host: '127.0.0.1',
        port: 4187,
        strictPort: true,
        proxy: { '/api': 'http://127.0.0.1:8191' },
      },
    })
  : undefined
const base = isolated ? 'http://127.0.0.1:4187' : 'http://127.0.0.1:5188'
p.setDefaultTimeout(10000)
p.on('pageerror', (e) => console.error(e))
p.on('response', (r) => {
  if (r.status() >= 400) console.log(r.status(), r.url())
})
const dialog = p.locator('.el-dialog')
const row = p.locator('.list .el-table__row').first()
const btn = (loc, name) => loc.getByRole('button', { name, exact: true })
const option = async (select, value) => {
  await select.click()
  await p.locator('.el-select-dropdown__item:visible').filter({ hasText: value }).first().click()
}
const confirm = async () => {
  const response = p.waitForResponse((r) => r.url().includes('/orders/') && r.request().method() === 'POST')
  await p.locator('.el-message-box .el-button--primary').click()
  const result = await (await response).json()
  assert.equal(result.code, 200, result.message)
  await p.locator('.el-message-box').waitFor({ state: 'hidden' })
  await row.filter({ hasText: result.data }).waitFor()
  console.log(result.data)
}
const save = async (kind) => {
  await dialog.getByPlaceholder('单据备注（可选）').fill('浏览器验收')
  await btn(dialog, '保存草稿').click()
  await confirm()
  await dialog.waitFor({ state: 'hidden' })
  for (const action of ['提交', '通过', ...(kind === '采购' ? [] : ['确认' + kind])]) {
    await btn(row, action).click()
    await confirm()
  }
  await row.getByText(kind === '采购' ? '已审核' : '已完成').waitFor()
}
const create = async (kind) => {
  const path = { 采购: 'purchase', 出库: 'outbound', 盘点: 'stocktake' }[kind]
  await p.locator('nav a[href="/' + path + '/list"]').click()
  await btn(p, '新建' + kind + '单').click()
  await dialog.locator('.el-table__row').waitFor()
  await option(dialog.locator('.el-form .el-select').first(), '上海中心仓')
  if (kind === '采购') await option(dialog.locator('.el-form .el-select').nth(1), '远航供应链')
  if (kind === '出库') await option(dialog.locator('.el-form .el-select').nth(1), '青禾科技')
  await option(dialog.locator('.el-table .el-select').first(), 'SKU-1001')
  await save(kind)
}
const qty = async () => {
  await Promise.all([
    p.waitForResponse(
      (r) => r.url().includes('/api/v1/inventory?') && new URL(r.url()).searchParams.has('page'),
    ),
    p.locator('nav a[href="/inventory/list"]').click(),
  ])
  const search = p.getByPlaceholder('搜索名称或编号', { exact: true })
  await search.fill('SKU-1001')
  await Promise.all([
    p.waitForResponse(
      (r) => r.url().includes('/api/v1/inventory?') && new URL(r.url()).searchParams.get('q') === 'SKU-1001',
    ),
    btn(p.locator('.toolbar'), '查询').click(),
  ])
  await p.locator('.el-loading-mask:visible').first().waitFor({ state: 'hidden' })
  const record = p.locator('.el-table__row').filter({ hasText: '上海中心仓' }).filter({ hasText: 'SKU-1001' })
  await record.waitFor()
  const headers = await p.locator('.list thead th').allInnerTexts()
  const index = headers.findIndex((t) => t.trim() === '库存量')
  assert.ok(index >= 0)
  const value = Number(await record.locator('td').nth(index).innerText())
  assert.ok(Number.isSafeInteger(value))
  return value
}
try {
  await p.goto(base + '/login')
  await p.getByPlaceholder('请输入登录账号').fill('admin')
  await p.getByPlaceholder('请输入密码').fill(isolated ? process.env.WMS_TEST_PASSWORD : 'WmsDemo!2026')
  await p.getByRole('button', { name: '登录系统' }).click()
  await p.waitForURL('**/dashboard')
  await p.locator('.metric').first().waitFor()
  const day = await p.locator('.heading .date').innerText()
  assert.match(day, /^\d{4}-\d{2}-\d{2}$/)
  for (const [label, status] of [
    ['今日入库数量', 'inbound'],
    ['今日出库数量', 'outbound'],
  ]) {
    const list = p.waitForResponse(
      (r) => r.url().includes('/api/v1/transactions?') && new URL(r.url()).searchParams.has('page'),
    )
    await p.locator('.metric').filter({ hasText: label }).click()
    const query = new URL((await list).url()).searchParams
    assert.equal(query.get('status'), status)
    assert.equal(query.get('from'), day)
    assert.equal(query.get('to'), day)
    await p.locator('nav a[href="/dashboard"]').click()
  }
  console.log('Daily movement filters passed')
  const before = await qty()
  await create('采购')
  await btn(row, '创建入库').click()
  await dialog.locator('.el-table__row').waitFor()
  await save('入库')
  assert.equal(await qty(), before + 1)
  await create('出库')
  assert.equal(await qty(), before)
  await create('盘点')
  assert.equal(await qty(), before)
  console.log('Verified', before, before + 1, before, before)
} finally {
  await browser.close()
  await testWeb?.close()
}
