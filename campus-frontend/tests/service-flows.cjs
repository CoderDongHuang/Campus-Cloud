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
const maintenanceSpaces = [{ id: '101', spaceCode: 'BLD-A', name: '一号宿舍楼', spaceType: 'BUILDING' }]
const maintenanceAssets = [{ id: '201', spaceId: '101', assetCode: 'PUB-1', name: '公共热水器', category: '热水设备', publicFacility: true, status: 'ACTIVE' }]
const maintenancePolicies = [{ id: '301', priority: 'NORMAL', responseMinutes: 60, arrivalMinutes: 180, resolutionMinutes: 1440 }]
let maintenanceMaterials = []
let maintenanceSuppliers = []
let maintenancePurchases = []
const purchaseRequests = new Map()
let losePurchaseResponse = true
const maintenanceMaterialLogs = []
const materialReturnOperations = new Map()
let loseMaterialReturnResponse = true
let maintenanceRequest = null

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
    let body = null
    try { body = request.postDataJSON() } catch { /* multipart uploads have no JSON body */ }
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
    if (path === '/order/maintenance/spaces') return respond(maintenanceSpaces)
    if (path === '/order/maintenance/assets') return respond(maintenanceAssets)
    if (path === '/order/maintenance/admin/sla') return respond(maintenancePolicies)
    if (path === '/order/maintenance/materials' && method === 'GET') return respond(maintenanceMaterials)
    if (path === '/order/maintenance/admin/suppliers' && method === 'GET') return respond(maintenanceSuppliers)
    if (path === '/order/maintenance/admin/suppliers' && method === 'POST') {
      assert.equal(body.status, 'ACTIVE')
      const supplier = { ...body, id: '701' }
      maintenanceSuppliers.push(supplier)
      return respond(supplier)
    }
    if (path === '/order/maintenance/admin/suppliers/701' && method === 'PUT') {
      Object.assign(maintenanceSuppliers[0], body)
      return respond(maintenanceSuppliers[0])
    }
    if (path === '/order/maintenance/admin/purchases' && method === 'GET') {
      const rows = maintenancePurchases.filter(row => !url.searchParams.get('status') || row.status === url.searchParams.get('status'))
      return respond({ records: rows, total: rows.length, current: 1, size: 20 })
    }
    if (path === '/order/maintenance/admin/purchases' && method === 'POST') {
      assert.match(body.requestId, /^[\da-f-]{36}$/)
      assert.equal(body.supplierId, '701')
      assert.equal(body.lines.length, 2)
      const existing = purchaseRequests.get(body.requestId)
      if (existing) {
        assert.deepEqual(existing.body, body)
        return respond(existing.purchase)
      }
      const id = String(801 + maintenancePurchases.length)
      const purchase = { id, purchaseNo: `PO${id}`, supplierName: '校园维修供应商', supplierId: '701', status: 'OPEN', totalAmount: '23.50', note: body.note }
      purchaseRequests.set(body.requestId, { body, purchase })
      maintenancePurchases.push(purchase)
      if (losePurchaseResponse) {
        losePurchaseResponse = false
        return respond(null, 500, 500)
      }
      return respond(purchase)
    }
    if (path === '/order/maintenance/admin/purchases/801' && method === 'GET') return respond({ purchase: maintenancePurchases[0], items: [{ materialCode: 'FUSE-10A', materialName: '10A 保险丝', quantity: 3, unit: '个', unitPrice: '2.50', lineAmount: '7.50' }, { materialCode: 'TAPE-01', materialName: '绝缘胶带', quantity: 2, unit: '卷', unitPrice: '8.00', lineAmount: '16.00' }] })
    if (path === '/order/maintenance/admin/purchases/801/receive' && method === 'PUT') {
      assert.equal(maintenancePurchases[0].status, 'OPEN')
      maintenancePurchases[0].status = 'RECEIVED'
      maintenanceMaterials[0].stockQuantity += 3
      maintenanceMaterials[1].stockQuantity += 2
      return respond(maintenancePurchases[0])
    }
    if (path === '/order/maintenance/admin/purchases/802/cancel' && method === 'PUT') {
      assert.equal(body.reason, '预算调整')
      maintenancePurchases[1].status = 'CANCELLED'
      return respond(maintenancePurchases[1])
    }
    if (path === '/order/maintenance/admin/materials' && method === 'POST') {
      maintenanceMaterials.push({ ...body, id: String(601 + maintenanceMaterials.length), stockQuantity: 0, status: 'ACTIVE' })
      return respond(maintenanceMaterials.at(-1))
    }
    if (path === '/order/maintenance/admin/materials/601/stock' && method === 'PUT') {
      assert.match(body.operationId, /^[\da-f-]{36}$/)
      maintenanceMaterials[0].stockQuantity += body.quantity
      return respond(maintenanceMaterials[0])
    }
    if (path === '/order/maintenance/worker/501/materials' && method === 'POST') {
      assert.match(body.operationId, /^[\da-f-]{36}$/)
      maintenanceMaterials[0].stockQuantity -= body.quantity
      maintenanceMaterialLogs.push({ ...body, id: String(maintenanceMaterialLogs.length + 1), action: 'CONSUME', requestId: '501', actorId: '9' })
      return respond(maintenanceMaterials[0])
    }
    if (path === '/order/maintenance/worker/501/materials/return' && method === 'POST') {
      assert.match(body.operationId, /^[\da-f-]{36}$/)
      assert.equal(body.materialId, '601')
      assert.ok(['IN_PROGRESS', 'WAIT_CONFIRM'].includes(maintenanceRequest.status))
      const previous = materialReturnOperations.get(body.operationId)
      if (previous) assert.deepEqual(body, previous)
      else {
        materialReturnOperations.set(body.operationId, body)
        maintenanceMaterials[0].stockQuantity += body.quantity
        maintenanceMaterialLogs.push({ ...body, id: String(maintenanceMaterialLogs.length + 1), action: 'RETURN', requestId: '501', actorId: '9' })
      }
      if (loseMaterialReturnResponse) {
        loseMaterialReturnResponse = false
        return respond(null, 500, 500)
      }
      return respond(maintenanceMaterials[0])
    }
    if (path === '/order/maintenance/admin/materials/601/history') return respond(maintenanceMaterialLogs)
    if (path === '/file/upload' && method === 'POST') return respond(`https://files.example/evidence-${calls.length}.jpg`)
    if (path === '/order/maintenance' && method === 'POST') {
      maintenanceRequest = { ...body, id: '501', requestNo: 'MNT-UI', userId: '7', payer: 'SCHOOL', feeAmount: '0.00', paymentStatus: 'NOT_REQUIRED', status: 'OPEN', priority: body.priority, slaState: 'ON_TRACK', escalationLevel: 0 }
      return respond(maintenanceRequest)
    }
    if (path === '/order/maintenance' && method === 'GET') return respond(maintenanceRequest ? [maintenanceRequest] : [])
    if (path === '/order/maintenance/admin/501/quote' && method === 'PUT') { maintenanceRequest.feeAmount = body.amount; maintenanceRequest.status = Number(body.amount) ? 'PENDING_PAYMENT' : 'OPEN'; maintenanceRequest.paymentStatus = Number(body.amount) ? 'SIMULATED_PENDING' : 'NOT_REQUIRED'; return respond(null) }
    if (path === '/order/maintenance/501/simulate-payment' && method === 'PUT') { maintenanceRequest.status = 'OPEN'; maintenanceRequest.paymentStatus = 'SIMULATED_PAID'; return respond(null) }
    if (path === '/order/maintenance/admin/501/assign' && method === 'PUT') { maintenanceRequest.status = 'ASSIGNED'; maintenanceRequest.workerId = body.workerId; return respond(null) }
    if (path.startsWith('/order/maintenance/worker/501/') && method === 'PUT') {
      const action = path.split('/').pop()
      if (action === 'checkin') assert.match(body.photo, /^https:\/\/files\.example\//)
      if (action === 'complete') {
        assert.match(body.beforePhotos, /^https:\/\/files\.example\//)
        assert.match(body.afterPhotos, /^https:\/\/files\.example\//)
      }
      maintenanceRequest.status = { accept: 'ACCEPTED', checkin: 'IN_PROGRESS', complete: 'WAIT_CONFIRM' }[action]
      return respond(null)
    }
    if (path === '/order/maintenance/501/confirm' && method === 'PUT') { maintenanceRequest.status = body.accepted ? 'COMPLETED' : 'REWORK'; return respond(null) }
    if (path === '/order/maintenance/admin/escalate' && method === 'POST') return respond(0)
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
  const launchOptions = { headless: true }
  if (process.env.CAMPUS_CHROMIUM_EXECUTABLE) launchOptions.executablePath = process.env.CAMPUS_CHROMIUM_EXECUTABLE
  const browser = await chromium.launch(launchOptions)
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
      await page.locator('.van-field input').fill('2026-12-11T10:00')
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
    await run('校园免费报修、模拟报价、师傅签到、完工证据及学生验收', async () => {
      const student = await context(browser)
      const page = await student.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${h5}/student/maintenance`)
      await page.locator('select').nth(0).selectOption('101')
      await page.getByLabel('故障标题').fill('公共热水器故障')
      await page.getByLabel('问题描述').fill('公共热水器不能加热')
      await page.getByRole('button', { name: '提交报修' }).click()
      await page.getByText('MNT-UI', { exact: false }).waitFor()
      assert.equal(maintenanceRequest.payer, 'SCHOOL')

      const adminContext = await context(browser, 'ADMIN')
      const operations = await adminContext.newPage()
      operations.on('pageerror', error => failures.push(error.message))
      await operations.goto(`${admin}/maintenance`)
      await operations.getByLabel('材料编号').fill('FUSE-10A')
      await operations.getByLabel('材料名称').fill('10A 保险丝')
      await operations.getByLabel('单位').fill('个')
      await operations.getByRole('button', { name: '新增材料' }).click()
      await operations.getByText('FUSE-10A', { exact: true }).waitFor()
      await operations.getByRole('button', { name: '补库', exact: true }).click()
      await operations.locator('.el-message-box input').fill('3')
      await operations.getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByText('3', { exact: true }).waitFor()
      await operations.getByRole('button', { name: '检查 SLA 超时' }).click()
      await operations.getByRole('button', { name: '派单', exact: true }).click()
      await operations.locator('.el-message-box input').fill('9')
      await operations.getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByText('已派单', { exact: true }).waitFor()

      const worker = await context(browser, 'WORKER')
      const task = await worker.newPage()
      task.on('pageerror', error => failures.push(error.message))
      await task.goto(`${h5}/worker/maintenance`)
      const uploaders = task.locator('.van-uploader__input')
      for (let index = 0; index < 3; index++) {
        const uploaded = task.waitForResponse(response => response.url().includes('/api/v1/file/upload'))
        await uploaders.nth(index).setInputFiles({ name: `evidence-${index}.jpg`, mimeType: 'image/jpeg', buffer: Buffer.from('test-image') })
        await uploaded
      }
      await task.getByRole('button', { name: '响应', exact: true }).click()
      await task.getByRole('button', { name: '到场签到', exact: true }).click()
      await task.locator('.worker-evidence select').selectOption('601')
      await task.getByLabel('材料数量').fill('2')
      await task.getByRole('button', { name: '登记材料领用', exact: true }).click()
      await task.locator('.worker-evidence select').getByRole('option', { name: '10A 保险丝 · 库存 1 个' }).waitFor({ state: 'attached' })
      await task.getByLabel('材料数量').fill('1')
      await task.getByRole('button', { name: '登记材料退回', exact: true }).click()
      await task.locator('.worker-evidence select').getByRole('option', { name: '10A 保险丝 · 库存 2 个' }).waitFor({ state: 'attached' })
      await task.getByRole('button', { name: '登记材料退回', exact: true }).click()
      await task.getByText('材料退回已登记', { exact: true }).waitFor()
      assert.equal(maintenanceMaterials[0].stockQuantity, 2)
      const returnCalls = calls.filter(call => call.path.endsWith('/materials/return'))
      assert.equal(returnCalls.length, 2)
      assert.equal(returnCalls[0].body.operationId, returnCalls[1].body.operationId)
      assert.notEqual(returnCalls[0].body.operationId, calls.find(call => call.path === '/order/maintenance/worker/501/materials').body.operationId)
      await task.getByRole('button', { name: '提交完工', exact: true }).click()
      await task.getByText('待验收', { exact: false }).waitFor()
      await task.getByRole('button', { name: '登记材料退回', exact: true }).click()
      await task.locator('.worker-evidence select').getByRole('option', { name: '10A 保险丝 · 库存 3 个' }).waitFor({ state: 'attached' })
      assert.equal(materialReturnOperations.size, 2)
      await operations.getByRole('button', { name: '材料流水', exact: true }).click()
      await operations.getByRole('dialog').getByText('工单退料', { exact: true }).first().waitFor()
      assert.equal(await operations.getByRole('dialog').getByText('工单退料', { exact: true }).count(), 2)
      await page.reload()
      await page.getByRole('button', { name: '验收通过', exact: true }).click()
      assert.equal(maintenanceRequest.status, 'COMPLETED')
      await student.close(); await adminContext.close(); await worker.close()
    })
    await run('供应商建档、采购重试、多材料入库及取消', async () => {
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/maintenance`)
      await page.getByLabel('材料编号').fill('TAPE-01')
      await page.getByLabel('材料名称').fill('绝缘胶带')
      await page.getByLabel('单位', { exact: true }).fill('卷')
      await page.getByRole('button', { name: '新增材料', exact: true }).click()
      await page.getByRole('cell', { name: 'TAPE-01', exact: true }).waitFor()
      await page.getByLabel('供应商编号', { exact: true }).fill('SUP-001')
      await page.getByLabel('供应商名称', { exact: true }).fill('校园维修供应商')
      await page.getByLabel('联系人', { exact: true }).fill('张师傅')
      await page.getByLabel('联系电话', { exact: true }).fill('13800138000')
      await page.getByRole('button', { name: '新增供应商', exact: true }).click()
      await page.getByRole('cell', { name: '校园维修供应商', exact: true }).waitFor()
      async function selectPurchaseOption(label, name) {
        const input = page.getByRole('combobox', { name: label, exact: true })
        const listId = await input.getAttribute('aria-controls')
        await input.locator('xpath=ancestor::div[contains(@class, "el-select__wrapper")]').click()
        await page.locator(`[id="${listId}"]`).getByRole('option', { name, exact: true }).click()
      }
      async function fillPurchase() {
        await selectPurchaseOption('采购供应商', '校园维修供应商')
        await selectPurchaseOption('采购材料 1', '10A 保险丝（个）')
        await page.getByLabel('采购数量 1', { exact: true }).fill('3')
        await page.getByLabel('采购单价 1', { exact: true }).fill('2.50')
        await page.getByRole('button', { name: '添加采购材料', exact: true }).click()
        await selectPurchaseOption('采购材料 2', '绝缘胶带（卷）')
        await page.getByLabel('采购数量 2', { exact: true }).fill('2')
        await page.getByLabel('采购单价 2', { exact: true }).fill('8.00')
      }
      await fillPurchase()
      const failedCreate = page.waitForResponse(response => response.url().endsWith('/admin/purchases') && response.request().method() === 'POST')
      await page.getByRole('button', { name: '创建采购单', exact: true }).click()
      assert.equal((await failedCreate).status(), 500)
      await page.getByRole('button', { name: '创建采购单', exact: true }).click()
      await page.getByRole('cell', { name: 'PO801', exact: true }).waitFor()
      const createCalls = calls.filter(call => call.path === '/order/maintenance/admin/purchases' && call.method === 'POST')
      assert.equal(createCalls.length, 2)
      assert.equal(createCalls[0].body.requestId, createCalls[1].body.requestId)
      await page.getByRole('button', { name: '采购详情', exact: true }).click()
      await page.getByRole('dialog').getByRole('cell', { name: '16.00', exact: true }).waitFor()
      await page.getByRole('dialog').locator('.el-dialog__headerbtn').click()
      await page.getByRole('button', { name: '验收入库', exact: true }).click()
      await page.locator('.el-message-box').getByRole('button', { name: '确定', exact: true }).click()
      await page.getByRole('cell', { name: '已入库', exact: true }).waitFor()
      const stockRow = page.getByRole('row').filter({ has: page.getByRole('cell', { name: 'FUSE-10A', exact: true }) })
      await stockRow.getByRole('cell', { name: '6', exact: true }).waitFor()
      assert.equal(maintenanceMaterials[1].stockQuantity, 2)
      await fillPurchase()
      await page.getByRole('button', { name: '创建采购单', exact: true }).click()
      await page.getByRole('cell', { name: 'PO802', exact: true }).waitFor()
      await page.getByRole('button', { name: '取消采购', exact: true }).click()
      await page.locator('.el-message-box input').fill('预算调整')
      await page.locator('.el-message-box').getByRole('button', { name: '确定', exact: true }).click()
      await page.getByRole('cell', { name: '已取消', exact: true }).waitFor()
      assert.equal(maintenanceMaterials[0].stockQuantity, 6)
      await page.getByRole('button', { name: '编辑供应商', exact: true }).click()
      await page.getByLabel('供应范围', { exact: true }).fill('电气材料与配件')
      await page.getByRole('button', { name: '保存供应商', exact: true }).click()
      await page.getByRole('cell', { name: '电气材料与配件', exact: true }).waitFor()
      await selectPurchaseOption('采购状态筛选', '已入库')
      await page.getByRole('cell', { name: 'PO802', exact: true }).waitFor({ state: 'hidden' })
      await page.getByRole('cell', { name: 'PO801', exact: true }).waitFor()
      await selectPurchaseOption('采购状态筛选', '已取消')
      await page.getByRole('cell', { name: 'PO801', exact: true }).waitFor({ state: 'hidden' })
      await page.getByRole('cell', { name: 'PO802', exact: true }).waitFor()
      await page.getByRole('button', { name: '编辑供应商', exact: true }).click()
      await selectPurchaseOption('供应商状态', '停用')
      await page.getByRole('button', { name: '保存供应商', exact: true }).click()
      await page.getByRole('cell', { name: '停用', exact: true }).waitFor()
      assert.equal(maintenanceSuppliers[0].status, 'DISABLED')
      await ctx.close()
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
    console.log('Browser flow checks passed: 10. APIs were fixture-controlled.')
  } finally { await browser.close() }
})().catch(error => { console.error(error); console.error(JSON.stringify(calls.slice(-15), null, 2)); console.error(failures); process.exitCode = 1 })
