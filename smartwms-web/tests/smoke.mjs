import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const base = process.env.WMS_URL || 'http://127.0.0.1:5188'
const errors = []
try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 960 } })
  page.setDefaultTimeout(30000)
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('response', (r) => {
    if (r.status() >= 400) errors.push(r.status() + ' ' + r.url())
  })
  page.on('console', (m) => {
    if (m.type() === 'error' || m.text().includes('[Vue warn]')) errors.push(m.text().slice(0, 130))
  })
  for (const user of ['admin', 'manager', 'operator']) {
    await page.goto(base + '/login', { waitUntil: 'networkidle' })
    await page.getByPlaceholder('请输入登录账号').fill(user)
    await page.getByPlaceholder('请输入密码').fill('WmsDemo!2026')
    await page.getByRole('button', { name: '登录系统' }).click()
    await page.waitForURL('**/' + (user === 'operator' ? 'inbound/list' : 'dashboard'))
    await page.waitForSelector('nav a')
    const hrefs = await page.locator('nav a').evaluateAll((links) => links.map((a) => a.getAttribute('href')))
    console.log(user, hrefs.length)
    assert.equal(hrefs.includes('/system/users'), user === 'admin')
    assert.equal(hrefs.includes('/purchase/list'), user !== 'operator')
    if (user === 'admin') assert.equal(hrefs.length, 18)
    for (const path of hrefs) {
      await page.locator('nav a[href="' + path + '"]').click()
      await page.waitForURL(base + path)
      const dashboard = ['/dashboard', '/statistics/index'].includes(path)
      await page.waitForSelector(dashboard ? '.chart canvas' : '.list .el-table')
      await page.waitForTimeout(330)
      await page.waitForSelector('.el-loading-mask', { state: 'hidden' })
      if (
        ['warehouse/list', 'product/list', 'system/users', 'system/roles', 'system/permissions'].includes(
          path.slice(1),
        ) &&
        user === 'admin'
      )
        await page.waitForSelector('.el-table__row')
      console.log(path, await page.locator('h2').innerText(), await page.locator('.el-table__row').count())
      if (user === 'operator') assert.equal(await page.locator('.heading .el-button--primary').count(), 0)
      if (user === 'admin') {
        if (process.env.CAPTURE && ['/inventory/list', '/inbound/list', '/dashboard'].includes(path)) {
          await page.waitForTimeout(1000)
          await page.screenshot({
            path: process.env.CAPTURE + '/' + path.split('/')[1] + '.png',
            fullPage: true,
          })
        }
        if (await page.locator('.heading .el-button--primary').count()) {
          await page.locator('.heading .el-button--primary').click()
          await page.waitForSelector('.el-dialog')
          await page.waitForLoadState('networkidle')
          await page.locator('.el-dialog__headerbtn').click()
          await page.waitForSelector('.el-dialog', { state: 'hidden' })
        }
        const detail = page.getByRole('button', { name: '详情', exact: true }).first()
        if (await detail.count()) {
          await detail.click()
          await page.waitForSelector('.el-drawer')
          await page.locator('.el-drawer__close-btn').click()
          await page.waitForSelector('.el-drawer', { state: 'hidden' })
        }
      }
    }
    await page.getByTitle('退出登录').click()
    await page.locator('.el-message-box .el-button--primary').click()
    await page.waitForURL('**/login')
  }
  assert.deepEqual(errors, [])
} finally {
  console.log('Browser errors', errors.slice(0, 5))
  await browser.close()
}
