// Optional demo buyer for the isolated Windows installation. Does not create addresses or orders.
const base = 'http://127.0.0.1:8180/api/v1/store'
const body = JSON.stringify({ username: 'buyer', name: '演示客户', password: 'WmsDemo!2026' })
const res = await fetch(base + '/register', {
  method: 'POST', headers: { 'Content-Type': 'application/json' }, body,
})
const result = await res.json()
if (!res.ok) throw new Error(result.message)
const logout = await fetch(base + '/logout', {
  method: 'POST', headers: { Authorization: 'Bearer ' + result.data.token },
})
if (!logout.ok) throw new Error('无法退出演示会话')
console.log('本地客户演示账号 buyer 已创建')
