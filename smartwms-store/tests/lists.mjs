import { chromium } from 'playwright-core'
import { preview } from 'vite'
import { randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import assert from 'node:assert/strict'

if (process.env.WMS_STORE_TEST !== '1')
  throw Error('Use the isolated database on port 8191 with WMS_STORE_TEST=1')
const target = 'http://127.0.0.1:8191'
const site = await preview({
  configFile: false,
  preview: { host: '127.0.0.1', port: 4196, strictPort: true, proxy: { '/api': target } },
})
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const errors = []
page.on('pageerror', (e) => errors.push(e.message))
page.on('dialog', (d) => d.accept())
page.setDefaultTimeout(9000)
const button = (name) => page.getByRole('button', { name, exact: true })
const link = (name) => page.getByRole('link', { name, exact: true })
const field = (name) => page.getByLabel(name, { exact: true })
const user = 'list' + Date.now(),
  password = randomUUID()
let token = '',
  orderId
async function api(path, body) {
  const response = await fetch(target + '/api/v1/store' + path, {
    method: body ? 'POST' : 'GET',
    body: body ? JSON.stringify(body) : undefined,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
  })
  assert.equal(response.status, 200, path)
  return (await response.json()).data
}
try {
  const product = (await api('/catalog')).find((p) => p.code === 'SKU-1001' && p.available >= 4)
  assert.ok(product, 'Seed SKU-1001 with at least 4 units')
  token = (await api('/register', { username: user, password, name: '清单测试' })).token
  await api('/selection', { productId: product.id, qty: 1, favorite: true })
  await page.goto('http://127.0.0.1:4196/')
  await link('采购清单').click()
  await field('在清单中查找商品').fill('SKU-1001')
  await page.locator('.choice').click()
  await button('批量粘贴').click()
  const paste = field('粘贴 SKU 和数量')
  await paste.fill('SKU-1001,0\nUNKNOWN-SKU 1')
  await page.getByText(/第 2 行/).waitFor()
  assert.ok(await button('合并到清单').isDisabled())
  await paste.fill('SKU\t数量\nsku-1001\t2\nSKU-1001，1')
  await button('合并到清单').click()
  assert.equal(await field('目标数量').inputValue(), '4')
  await field('清单名称').fill('办公补货')
  const download = page.waitForEvent('download')
  await button('导出 CSV').click()
  const csv = await download
  assert.equal(csv.suggestedFilename(), '办公补货.csv')
  assert.match(await readFile(await csv.path(), 'utf8'), /"SKU-1001","4"/)
  await button('登录后保存').click()
  await page.getByPlaceholder('请输入账号或手机号').fill(user)
  await page.locator('dialog input[type=password]').fill(password)
  await button('登录').click()
  await button('已保存').waitFor()
  assert.equal((await api('/lists'))[0].items[0].qty, 4)
  await page.reload()
  await button('已保存').waitFor()
  await button('只看收藏').click()
  assert.equal(await page.locator('.choice').count(), 1)
  await page.getByText(/待补 3/).waitFor()
  await button('补齐到购物车').click()
  await page.locator('.summary a').waitFor()
  const selection = (await api('/selection'))[0]
  assert.equal(selection.qty, 4)
  assert.ok(selection.favorite)
  await button('减少数量').click()
  await button('保存清单').click()
  await button('已保存').waitFor()
  assert.equal((await api('/lists'))[0].revision, 2)
  assert.equal((await api('/selection'))[0].qty, 4)
  console.log('Paste, invalid rows, CSV, login, saved quantities and cart top-up passed')
  await page.setViewportSize({ width: 375, height: 822 })
  await page.locator('.summary a').click()
  await link('转为采购清单').click()
  await field('清单名称').fill('购物车备份')
  assert.equal(await field('目标数量').inputValue(), '4')
  await button('保存清单').click()
  await button('已保存').waitFor()
  assert.equal((await api('/lists')).length, 2)
  const active = field('切换采购清单')
  await active.selectOption({ index: 2 })
  await page.waitForFunction(() => document.querySelector('[aria-label="目标数量"]')?.value === '3')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await button('删除清单').click()
  await page.waitForFunction(() => document.querySelectorAll('.switch option').length === 2)
  assert.equal((await api('/lists')).length, 1)
  assert.equal((await api('/selection'))[0].qty, 4)
  const addressId = await api('/addresses', { recipient: '验收', phone: '10000000000', address: '测试地址' })
  await api('/orders', {
    addressId,
    requestId: randomUUID(),
    items: [{ productId: product.id, qty: 4, price: product.price }],
  })
  orderId = (await api('/orders'))[0].id
  await api('/orders/' + orderId + '/cancel', {})
  orderId = null
  await link('我的订单').click()
  await link('转为采购清单').click()
  await field('清单名称').fill('历史订单')
  assert.equal(await field('目标数量').inputValue(), '4')
  await button('保存清单').click()
  await button('已保存').waitFor()
  assert.equal((await api('/lists')).length, 2)
  const guest = await browser.newPage({ viewport: { width: 360, height: 800 } })
  guest.setDefaultTimeout(8000)
  guest.on('pageerror', (e) => errors.push(e.message))
  guest.on('dialog', (d) => d.accept())
  await guest.goto('http://127.0.0.1:4196/lists')
  await guest.getByRole('button', { name: '批量粘贴' }).click()
  await guest.locator('textarea').fill('SKU-1001 2\nSKU-1002 9999')
  await guest.getByRole('button', { name: '合并到清单' }).click()
  await guest.getByRole('button', { name: '补齐可购商品' }).click()
  await guest.locator('.summary a').waitFor()
  assert.equal(await guest.locator('a[title="购物车"] em').innerText(), '2')
  await guest.close()
  assert.deepEqual(errors, [])
  console.log('Mobile cart and order import, switching and deletion passed')
} finally {
  await browser.close()
  await site.close()
  if (orderId) await api('/orders/' + orderId + '/cancel', {})
  if (token) await api('/logout', {})
}
