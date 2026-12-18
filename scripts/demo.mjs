// Run once against a fresh local demo database.
const base = 'http://127.0.0.1:8180/api/v1'
let token = ''
async function api(path, data) {
  const response = await fetch(base + path, {
    method: data ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', Authorization: token ? 'Bearer ' + token : '' },
    body: JSON.stringify(data),
  })
  const result = await response.json()
  if (!response.ok) throw Error(path + ' ' + result.message)
  return result.data
}
token = (await api('/auth/login', { username: 'admin', password: 'WmsDemo!2026' })).token
if ((await api('/transactions')).total || (await api('/purchase')).total)
  throw Error('Demo requires an empty order history')
async function order(type, wh, counts, partner = null, confirm = true) {
  const items = counts.flatMap((qty, i) => (qty ? [{ product_id: i + 1, qty }] : []))
  const no = await api('/orders/' + type, {
    warehouse_id: wh,
    partner_id: partner,
    items,
    remark: '演示单据',
  })
  const id = (await api('/' + type + '?q=' + no)).rows[0].id
  for (const action of ['submit', 'approve', ...(type !== 'purchase' && confirm ? ['confirm'] : [])])
    await api('/orders/' + type + '/' + id + '/' + action, {})
  return id
}
try {
  const q = [120, 80, 300, 850, 65]
  const p = await order('purchase', 1, q, 1)
  await order('inbound', 1, q, p)
  await order('inbound', 2, [82, 55, 120, 310, 38])
  await order('outbound', 1, [13, 72, 46, 125, 12], 1)
  await order('outbound', 2, [77, 5, 21, 53, 34], 1)
  await order('inbound', 1, [20, 30], null, false)
  await order('outbound', 1, [4, 0, 8], 1, false)
  console.log('Demo inventory:', (await api('/stats')).qty)
} finally {
  await api('/auth/logout', {})
}
