// One local demo batch. Business inventory is posted only via the inbound workflow.
import { readFile } from 'node:fs/promises'
import assert from 'node:assert/strict'

const base = 'http://127.0.0.1:8180/api/v1'
const commit = process.argv.includes('--apply')
const password = process.env.WMS_DEMO_PASSWORD
assert.ok(password, '请设置本机演示管理员的 WMS_DEMO_PASSWORD')
const batch = '云仓示例商品 60 款 v1'
const source = await readFile(new URL('./catalog.csv', import.meta.url), 'utf8')
const items = source
  .trim()
  .split(/\r?\n/)
  .slice(1)
  .map((line) => {
    const cells = line.split(',')
    const [code, category, name, spec, unit, cost, price, sh, hz] = cells
    assert.ok(cells.length === 9 && cells.every(Boolean) && /^SKU-[1-6]1(0[1-9]|10)$/.test(code))
    assert.ok(+cost > 0 && +price > +cost && [sh, hz].every((n) => Number.isSafeInteger(+n) && +n > 0))
    return {
      code,
      category,
      name,
      spec,
      unit,
      cost: +cost,
      price: +price,
      stock: { 'WH-SH': +sh, 'WH-HZ': +hz },
    }
  })
assert.equal(items.length, 60)
assert.equal(new Set(items.map((x) => x.code)).size, 60)
let token
async function api(path, body) {
  const res = await fetch(base + path, {
    method: body ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: JSON.stringify(body),
  })
  const result = await res.json()
  if (!res.ok || result.code !== 200) throw Error(path + ' ' + result.message)
  return result.data
}
async function all(kind, params = '') {
  const rows = []
  for (let page = 1; ; page++) {
    const r = await api('/' + kind + '?size=500&page=' + page + params)
    rows.push(...r.rows)
    if (!r.rows.length || rows.length >= r.total) return rows
  }
}
async function inbound(warehouse, products) {
  const remark = batch + ' ' + warehouse.code
  const lines = items.map((x) => ({ product_id: products.get(x.code).id, qty: x.stock[warehouse.code] }))
  const find = async () =>
    (await all('inbound', '&q=' + encodeURIComponent(remark))).filter((x) => x.remark === remark)
  let existing = await find()
  if (!existing.length) {
    const stocks = await all('inventory', '&warehouse=' + warehouse.id)
    assert.ok(
      !stocks.some((row) => lines.some((line) => line.product_id === row.product_id)),
      '已有库存，避免重复入库',
    )
    await api('/orders/inbound', { warehouse_id: warehouse.id, items: lines, remark })
    existing = await find()
  }
  assert.equal(existing.length, 1, '请核对该批次入库单')
  const order = existing[0]
  assert.equal(order.warehouse_id, warehouse.id)
  const detail = await api('/orders/inbound/' + order.id)
  assert.equal(detail.items.length, lines.length)
  for (const line of lines)
    assert.equal(detail.items.find((x) => x.product_id === line.product_id)?.qty, line.qty)
  const steps = { DRAFT: 'submit', PENDING: 'approve', APPROVED: 'confirm' }
  let state = order.status
  while (steps[state]) {
    await api('/orders/inbound/' + order.id + '/' + steps[state], {})
    const next = (await api('/orders/inbound/' + order.id)).status
    assert.notEqual(next, state)
    state = next
  }
  assert.equal(state, 'COMPLETED')
  console.log(
    warehouse.name,
    order.order_no,
    state,
    lines.reduce((s, l) => s + l.qty, 0),
  )
}

try {
  token = (await api('/auth/login', { username: 'admin', password })).token
  const warehouses = await all('warehouse')
  const targets = ['WH-SH', 'WH-HZ'].map((code) => warehouses.find((w) => w.code === code && w.enabled))
  assert.ok(targets.every(Boolean), '未找到两个启用的演示仓库')
  const categories = await all('category')
  const products = await all('product')
  const additions = items.filter((x) => {
    const old = products.find((p) => p.code === x.code)
    if (old) assert.ok(old.remark === batch && old.name === x.name, 'SKU 已被使用 ' + x.code)
    const barcode = 'DEMO-' + x.code.slice(4)
    assert.ok(!products.some((p) => p.barcode === barcode && p.code !== x.code), '条码冲突 ' + barcode)
    return !old
  })
  const planned = [...new Set(items.map((x) => x.category))].map((name, index) => {
    const code = 'C0' + (index + 1)
    const current = categories.find((c) => c.name === name)
    if (current) assert.ok(current.enabled, '分类已停用 ' + name)
    else assert.ok(!categories.some((c) => c.code === code), '分类编码冲突 ' + code)
    return { name, code, id: current?.id }
  })
  console.log(
    '已有商品',
    products.length,
    '待添加商品',
    additions.length,
    '待添加分类',
    planned.filter((x) => !x.id).length,
  )
  if (commit) {
    for (const c of planned)
      if (!c.id) c.id = await api('/master/category', { name: c.name, code: c.code, enabled: true })
    const rows = additions.map(({ category, stock, ...p }) => ({
      ...p,
      category_id: planned.find((c) => c.name === category).id,
      barcode: 'DEMO-' + p.code.slice(4),
      enabled: true,
      remark: batch,
    }))
    if (rows.length) await api('/products/import', { rows })
    const byCode = new Map((await all('product')).map((p) => [p.code, p]))
    for (const warehouse of targets) await inbound(warehouse, byCode)
    const catalog = await api('/store/catalog')
    console.log(
      '管理端商品',
      byCode.size,
      '商城商品',
      catalog.length,
      '本批有货',
      items.filter((x) => catalog.some((p) => p.code === x.code && p.available > 0)).length,
    )
  }
} finally {
  if (token) await api('/auth/logout', {})
}
