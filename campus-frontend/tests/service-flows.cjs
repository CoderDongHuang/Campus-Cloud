const assert = require('node:assert/strict')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const h5 = process.env.CAMPUS_H5_URL || 'http://127.0.0.1:3001'
const admin = process.env.CAMPUS_ADMIN_URL || 'http://127.0.0.1:3000'
const largeId = '2073005678401105922'
const order = { orderId: largeId, orderNo: 'ORD-UI', userId: '7', workerId: '9', status: 'PENDING_PAY', actualAmount: '12.50', originalAmount: '15.00', discountAmount: '2.50', createTime: '2026-12-10 10:00', appointmentTime: '2026-12-11 10:00' }
const address = { id: largeId, contactName: '测试同学', contactPhone: '13800138000', campusName: '东校区', buildingName: '1栋', roomNumber: '101', isDefault: 1 }
const calls = []
const failures = []
let review = null
let addresses = [address]
let coupons = []
let refreshes = 0
let denyExpired = false
let denyRefresh = false
let createdTemplate = null
let aftercareCase = null
const aftercareLogs = []

async function context(browser, role = 'STUDENT') {
  const context = await browser.newContext({ viewport: { width: role === 'ADMIN' ? 1440 : 390, height: 900 } })
  await context.addInitScript(({ role }) => {
    if (!sessionStorage.getItem('fixture-seeded')) {
      for (const [key, value] of Object.entries({ accessToken: 'expired', refreshToken: 'refresh', userId: role === 'WORKER' ? '9' : '7', userType: role, nickname: '测试用户' })) localStorage.setItem(key, value)
      sessionStorage.setItem('fixture-seeded', '1')
    }
  }, { role })
  await context.route('**/api/v1/**', async route => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname.replace('/api/v1', '')
    const method = request.method()
    const body = request.postDataJSON()
    calls.push({ path, method, body, query: url.search })
    const respond = (data, code = 200, status = 200) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ code, data, message: code === 200 ? 'success' : 'fixture rejected' }) })
    if (path === '/auth/refresh') {
      refreshes++
      await new Promise(resolve => setTimeout(resolve, 150))
      return denyRefresh ? respond(null, 401, 401) : respond({ accessToken: 'fresh', refreshToken: 'new-refresh', userId: '7', userType: 'ADMIN', nickname: '管理员' })
    }
    if (denyExpired && request.headers().authorization === 'Bearer expired') return respond(null, 401, 401)
    if (path === '/order/aftercare' && method === 'GET') return respond(aftercareCase ? [aftercareCase] : [])
    if (path === '/order/aftercare' && method === 'POST') {
      assert.match(body.requestId, /^[\da-f-]{36}$/)
      aftercareCase = { ...body, id: '41', status: 'OPEN', workerId: '9' }
      aftercareLogs.push({ id: '1', status: 'OPEN', remark: body.reason })
      return respond(aftercareCase)
    }
    if (path === '/order/aftercare/41' && method === 'GET') return respond({ case: aftercareCase, logs: aftercareLogs })
    if (path === '/order/aftercare/41' && method === 'PUT') {
      const statuses = { ACCEPT: 'IN_PROGRESS', SUBMIT: 'WAIT_CONFIRM', CONFIRM: 'RESOLVED', APPEAL: 'APPEALED' }
      aftercareCase.status = statuses[body.action]
      aftercareLogs.push({ id: String(aftercareLogs.length + 1), status: aftercareCase.status, remark: body.remark })
      return respond(null)
    }
    if (path === '/user/address/list') return respond(addresses)
    if (path === '/user/address' && method === 'POST') { addresses.push({ ...body, id: '88' }); return respond(null) }
    if (/^\/user\/address\/\d+$/.test(path) && method === 'DELETE') { addresses = addresses.filter(item => item.id !== path.split('/').pop()); return respond(null) }
    if (/^\/user\/address\/\d+\/default$/.test(path)) return respond(null)
    if (path === '/coupon/templates') return respond([{ id: '1', name: '预约优惠', discountValue: '2.50', useThreshold: 10, totalStock: 3 }])
    if (path === '/coupon/my') return respond(coupons)
    if (path === '/coupon/admin/templates') return respond(createdTemplate ? [{ ...createdTemplate, id: '40' }] : [])
    if (path === '/coupon/admin/template' && method === 'POST') {
      assert.equal(body.type, 'FULL_REDUCTION')
      assert.equal(body.grabType, 'RECEIVE')
      createdTemplate = body
      return respond(null)
    }
    if (path === '/coupon/grab/1') { coupons = [{ id: '21', status: 'UNUSED', discountValue: '2.50' }]; return respond(null) }
    if (path === '/product/spu/1') return respond({ spu: { id: '1', name: '宿舍保洁', description: '预约保洁', status: 1 }, skus: [{ id: largeId, name: '标准服务', price: '12.50', stock: 4 }] })
    if (path === '/order/orders' && method === 'POST') { assert.equal(body.skuId, largeId); assert.equal(body.addressId, largeId); assert.match(body.appointmentTime, /:00$/); return respond(order) }
    if (path === '/order/orders' || path === '/order/admin/orders') return respond([order])
    if (path === '/order/admin/refunds') return respond([])
    if (path === '/order/orders/ORD-UI') return respond({ order, logs: [{ logId: '1', remark: '订单创建', createTime: order.createTime }] })
    if (path === '/payment/pay') { assert.equal(body.orderId, largeId); order.status = 'PENDING_ACCEPT'; return respond({ status: 'PAY_SUCCESS', channel: 'mock' }) }
    if (path === '/order/worker/orders') return respond([order])
    if (path === '/order/worker/orders/ORD-UI/accept') { order.status = 'IN_PROGRESS'; return respond(null) }
    if (path === '/order/worker/orders/ORD-UI/complete') { order.status = 'WAIT_CONFIRM'; return respond(null) }
    if (path === '/order/orders/ORD-UI/confirm') { order.status = 'COMPLETED'; return respond(null) }
    if (path === `/review/reviews/${largeId}`) return respond(review)
    if (path === '/review/reviews' && method === 'POST') { review = { ...body, id: '31', status: 'PENDING' }; return respond(null) }
    if (path.startsWith('/im/messages/')) return respond(method === 'GET' ? [] : null)
    if (path === '/settlement/admin/withdraws') return respond([])
    if (path === '/settlement/admin/reconciliation') return respond(method === 'GET' ? [{ order_no: 'ORD-UI', status: 'OPEN', detail: '支付与分账金额不一致' }] : null)
    if (path === '/tenant/admin/list') return respond([{ id: '3', name: '测试学校', status: 0 }])
    if (path === '/tenant/packages') return respond([{ id: '1', name: '校园试点', price: 0, maxOrders: 1000, maxWorkers: 100, maxStorageMb: 100 }])
    if (path === '/tenant/usage') return respond({ todayOrders: 2, usedBytes: 1048576, reservedBytes: 524288, objectCount: 3, storageMeasurement: 'MEASURED' })
    if (path === '/tenant/admin/3/audit') return respond(null)
    failures.push(`Unhandled ${method} ${path}`)
    return respond(null, 404, 404)
  })
  return context
}

async function clickConfirm(page) { await page.getByRole('button', { name: '确认', exact: true }).click() }
async function run(name, body) { await body(); console.log(`PASS ${name}`) }

;(async () => {
  const browser = await chromium.launch({ headless: true })
  try {
    await run('地址簿新增与删除', async () => {
      const ctx = await context(browser)
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${h5}/student/addresses`)
      await page.getByText('新增', { exact: true }).click()
      const fields = page.locator('.van-popup input')
      await fields.nth(0).fill('新增同学')
      await fields.nth(1).fill('13800138001')
      await fields.nth(2).fill('东校区')
      await fields.nth(3).fill('2栋')
      await fields.nth(4).fill('202')
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await page.getByText('新增同学 13800138001', { exact: true }).waitFor()
      await page.getByRole('button', { name: '删除', exact: true }).last().click()
      await clickConfirm(page)
      await page.getByText('新增同学 13800138001', { exact: true }).waitFor({ state: 'hidden' })
      await ctx.close()
    })
    await run('优惠券学生入口及领取刷新', async () => {
      const ctx = await context(browser)
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${h5}/student/coupon`)
      await page.getByRole('button', { name: '立即抢' }).click()
      await page.getByRole('tab', { name: '我的券' }).click()
      await page.getByText('可用', { exact: true }).waitFor()
      assert.ok(!calls.some(call => call.path === '/coupon/admin/templates'))
      await ctx.close()
    })
    await run('学生下单模拟支付、师傅完工、学生验收评价', async () => {
      const student = await context(browser)
      const page = await student.newPage()
      await page.goto(`${h5}/student/service/1`)
      await page.getByText('¥12.50', { exact: true }).first().waitFor()
      await page.getByRole('button', { name: '立即下单' }).click()
      await page.locator('input[type="datetime-local"]').fill('2026-12-11T10:00')
      await page.getByRole('button', { name: '提交订单' }).click()
      await page.waitForURL('**/student/orders')
      await page.getByText('ORD-UI', { exact: true }).click()
      await page.getByRole('button', { name: '模拟支付', exact: true }).click()
      await clickConfirm(page)
      await page.getByRole('button', { name: '申请退款', exact: true }).waitFor()
      const worker = await context(browser, 'WORKER')
      const task = await worker.newPage()
      await task.goto(`${h5}/worker/orders`)
      await task.getByRole('button', { name: '接单', exact: true }).click()
      await task.goto(`${h5}/worker/orders/ORD-UI`)
      await task.getByRole('button', { name: '提交完工' }).click()
      await clickConfirm(task)
      await task.getByText('待验收', { exact: true }).waitFor()
      await page.reload()
      await page.getByRole('button', { name: '验收通过' }).click()
      await clickConfirm(page)
      await page.locator('.van-field textarea').fill('服务已验收')
      await page.getByRole('button', { name: '提交评价' }).click()
      await page.getByText('待审核', { exact: true }).waitFor()
      assert.equal(review.orderId, largeId)
      await worker.close()
      await student.close()
    })
    await run('管理端订单详情、导出、对账和租户审核', async () => {
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/order`)
      await page.getByRole('button', { name: '详情', exact: true }).click()
      await page.getByRole('dialog').getByText('ORD-UI', { exact: true }).waitFor()
      await page.locator('.el-dialog__headerbtn').click()
      const download = page.waitForEvent('download')
      await page.getByRole('button', { name: '导出当前页' }).click()
      assert.match((await download).suggestedFilename(), /\.csv$/)
      await page.goto(`${admin}/settlement`)
      await page.getByRole('button', { name: '执行对账' }).click()
      await page.getByText('支付与分账金额不一致', { exact: true }).waitFor()
      await page.goto(`${admin}/tenant`)
      await page.getByText('今日订单 2').waitFor()
      await page.getByText('已存储 1.00 MB').waitFor()
      await page.getByText('上传预占 0.50 MB').waitFor()
      assert.ok(calls.some(call => call.path === '/tenant/usage' && call.query === '?tenantId=3'))
      await page.getByRole('button', { name: '通过', exact: true }).click()
      assert.ok(calls.some(call => call.path === '/tenant/admin/3/audit'))
      await ctx.close()
    })
    await run('后台创建优惠券携带必填类型并刷新列表', async () => {
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/coupon`)
      await page.getByRole('button', { name: '+ 创建券模板', exact: true }).click()
      await page.getByRole('dialog').locator('input').first().fill('后台测试券')
      await page.getByRole('dialog').getByRole('button', { name: '创建', exact: true }).click()
      await page.getByRole('cell', { name: '后台测试券', exact: true }).waitFor()
      await ctx.close()
    })
    await run('学生返修、后台受理、师傅处理、学生确认及申诉', async () => {
      const student = await context(browser)
      const page = await student.newPage()
      await page.goto(`${h5}/student/orders/ORD-UI`)
      await page.getByLabel('问题说明').fill('服务完成后再次故障')
      await page.getByRole('button', { name: '提交售后申请', exact: true }).click()
      await page.getByRole('button', { name: 'ORD-UI · 返修 · 待受理', exact: true }).waitFor()
      const adminContext = await context(browser, 'ADMIN')
      const operations = await adminContext.newPage()
      await operations.goto(`${admin}/order`)
      await operations.getByRole('button', { name: 'ORD-UI · 返修 · 待受理', exact: true }).click()
      await operations.getByLabel('处理说明').fill('已安排返修')
      await operations.getByRole('button', { name: '受理并派单', exact: true }).click()
      await operations.getByRole('button', { name: 'ORD-UI · 返修 · 处理中', exact: true }).waitFor()
      const worker = await context(browser, 'WORKER')
      const task = await worker.newPage()
      await task.goto(`${h5}/worker/orders`)
      await task.getByRole('button', { name: 'ORD-UI · 返修 · 处理中', exact: true }).click()
      await task.getByLabel('处理说明').fill('已处理完成')
      await task.getByRole('button', { name: '提交售后处理结果', exact: true }).click()
      await task.getByRole('button', { name: 'ORD-UI · 返修 · 待确认', exact: true }).waitFor()
      await page.reload()
      await page.getByRole('button', { name: 'ORD-UI · 返修 · 待确认', exact: true }).click()
      await page.getByLabel('处理说明').fill('确认恢复')
      await page.getByRole('button', { name: '确认售后解决', exact: true }).click()
      await page.getByRole('button', { name: 'ORD-UI · 返修 · 已解决', exact: true }).waitFor()
      await page.getByLabel('处理说明').fill('补充问题申诉')
      await page.getByRole('button', { name: '提交申诉', exact: true }).click()
      await page.getByRole('button', { name: 'ORD-UI · 返修 · 申诉中', exact: true }).waitFor()
      await student.close()
      await adminContext.close()
      await worker.close()
    })
    await run('并发401共享一次Token刷新并重发请求', async () => {
      denyExpired = true
      refreshes = 0
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/order`)
      await page.getByRole('button', { name: '详情', exact: true }).waitFor()
      assert.equal(refreshes, 1)
      assert.equal(await page.evaluate(() => localStorage.getItem('accessToken')), 'fresh')
      await ctx.close()
    })
    await run('刷新失败清理会话并返回登录', async () => {
      denyRefresh = true
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/order`)
      await page.waitForURL('**/login')
      assert.equal(await page.evaluate(() => localStorage.getItem('refreshToken')), null)
      await ctx.close()
    })
    assert.deepEqual(failures, [])
    console.log('Browser flow checks passed: 8. APIs were fixture-controlled.')
  } finally { await browser.close() }
})().catch(error => { console.error(error); console.error(JSON.stringify(calls.slice(-15), null, 2)); console.error(failures); process.exitCode = 1 })
