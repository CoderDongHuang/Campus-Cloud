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
let maintenanceContracts = []
let maintenancePurchases = []
const maintenanceQuotes = []
const maintenanceInspectionPlans = []
const maintenanceInspectionTasks = []
const maintenanceReminders = []
const purchaseDetails = new Map()
const receiptRequests = new Map()
let loseReceiptResponse = true
const purchaseRequests = new Map()
let losePurchaseResponse = true
const purchasePaymentRequests = new Map()
const purchasePayments = []
const purchasePaymentApplications = []
let losePaymentResponse = true
let reconciliationPurchases = []
let failReconciliation = false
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
    if (path === '/auth/profile') return respond({id:'7',nickname:'测试同学',phone:'13800138000',avatar:null,cover:null})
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
    if (path === '/order/maintenance/admin/workers') return respond([{ id: '701', workerId: '9' }])
    if (path === '/order/maintenance/admin/worker-skills/pending') return respond([])
    if (path === '/order/maintenance/admin/worker-leaves/pending') return respond([])
    if (path === '/order/maintenance/admin/inspection-plans' && method === 'GET') return respond(maintenanceInspectionPlans)
    if (path === '/order/maintenance/admin/inspection-tasks') return respond(maintenanceInspectionTasks)
    if (path === '/order/maintenance/admin/maintenance-reminders') return respond(maintenanceReminders)
    if (path === '/order/maintenance/worker/scheduling') return respond({ workerId: '9', schedules: [], skills: [], areas: [], leaves: [] })
    if (path === '/order/maintenance/worker/inspection-tasks' && method === 'GET') return respond(maintenanceInspectionTasks)
    if (path === '/order/maintenance/admin/501/candidates') return respond([{ workerId: 9, available: true }])
    if (path === '/order/maintenance/materials' && method === 'GET') return respond(maintenanceMaterials)
    if (path === '/order/maintenance/admin/suppliers' && method === 'GET') return respond(maintenanceSuppliers)
    if (path === '/order/maintenance/admin/quotes' && method === 'GET') return respond({ records: maintenanceQuotes, total: maintenanceQuotes.length })
    if (path === '/order/maintenance/admin/quotes' && method === 'POST') {
      const quote = { ...body, id: String(951 + maintenanceQuotes.length), status: 'ACTIVE' }
      maintenanceQuotes.push(quote)
      return respond(quote)
    }
    if (/^\/order\/maintenance\/admin\/quotes\/\d+\/status$/.test(path) && method === 'PUT') {
      const quote = maintenanceQuotes.find(row => row.id === path.split('/').at(-2))
      quote.status = body.status
      return respond(quote)
    }
    if (path === '/order/maintenance/admin/quotes/compare') {
      const quantity = Number(url.searchParams.get('quantity'))
      const rows = maintenanceQuotes.filter(row => row.materialId === url.searchParams.get('materialId') && row.status === 'ACTIVE' && row.minQuantity <= quantity)
        .sort((a, b) => Number(a.unitPrice) - Number(b.unitPrice) || a.leadDays - b.leadDays)
        .map(row => ({ ...row, supplierName: maintenanceSuppliers.find(s => s.id === row.supplierId).name,
          materialName: maintenanceMaterials.find(m => m.id === row.materialId).name, unit: '个', totalAmount: (quantity * Number(row.unitPrice)).toFixed(2) }))
      return respond({ records: rows, total: rows.length })
    }
    if (path === '/order/maintenance/admin/suppliers/701/performance') {
      const items = [...purchaseDetails.values()].flatMap(detail => detail.items)
      const acceptedQuantity = items.reduce((sum, item) => sum + item.receivedQuantity, 0)
      const rejectedQuantity = items.reduce((sum, item) => sum + item.rejectedQuantity, 0)
      return respond({ supplier: maintenanceSuppliers[0], asOfDate: '2026-12-11', summary: {
        purchaseCount: maintenancePurchases.length, openCount: maintenancePurchases.filter(row => row.status === 'OPEN').length,
        partialCount: maintenancePurchases.filter(row => row.status === 'PARTIAL').length,
        receivedCount: maintenancePurchases.filter(row => row.status === 'RECEIVED').length,
        cancelledCount: maintenancePurchases.filter(row => row.status === 'CANCELLED').length,
        orderedAmount: maintenancePurchases.filter(row => row.status !== 'CANCELLED').reduce((sum, row) => sum + Number(row.totalAmount), 0).toFixed(2),
        acceptedQuantity, rejectedQuantity, acceptanceRate: acceptedQuantity / (acceptedQuantity + rejectedQuantity),
        onTimeEligibleCount: 1, onTimeCount: 1, onTimeRate: 1, overduePurchaseCount: 0,
      } })
    }
    if (path === '/order/maintenance/admin/suppliers/701/reconciliation' && method === 'GET') {
      if (failReconciliation) return respond(null, 500, 500)
      const sum = field => reconciliationPurchases.reduce((total, row) => total + Number(row[field]), 0).toFixed(2)
      const overdue = reconciliationPurchases.filter(row => row.overdue)
      const differences = reconciliationPurchases.filter(row => Number(row.differenceAmount) !== 0)
      const summary = {
        purchaseCount: reconciliationPurchases.length, totalAmount: sum('totalAmount'), paidAmount: sum('paidAmount'),
        remainingAmount: sum('remainingAmount'), ledgerAmount: sum('ledgerAmount'),
        overdueCount: overdue.length, overdueAmount: overdue.reduce((total, row) => total + Number(row.remainingAmount), 0).toFixed(2),
        differenceCount: differences.length, differenceAmount: differences.reduce((total, row) => total + Math.abs(Number(row.differenceAmount)), 0).toFixed(2),
      }
      const view = url.searchParams.get('view')
      const rows = reconciliationPurchases.filter(row => view === 'UNPAID' ? Number(row.remainingAmount) > 0
        : view === 'OVERDUE' ? row.overdue : view === 'DIFFERENCE' ? Number(row.differenceAmount) !== 0 : true)
      const current = Number(url.searchParams.get('page') || 1)
      return respond({ supplier: maintenanceSuppliers[0], asOfDate: '2026-12-11', summary,
        purchases: { records: rows.slice((current - 1) * 20, current * 20), total: rows.length, current, size: 20 } })
    }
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
    if (path === '/order/maintenance/admin/contracts' && method === 'GET') return respond({ records: maintenanceContracts, total: maintenanceContracts.length, current: 1, size: 20 })
    if (path === '/order/maintenance/admin/contracts' && method === 'POST') {
      const contract = { ...body, id: '751' }
      maintenanceContracts.push(contract)
      return respond(contract)
    }
    if (path === '/order/maintenance/admin/contracts/751' && method === 'PUT') {
      Object.assign(maintenanceContracts[0], body)
      return respond(maintenanceContracts[0])
    }
    if (path === '/order/maintenance/admin/purchases' && method === 'GET') {
      const rows = maintenancePurchases.filter(row => !url.searchParams.get('status') || row.status === url.searchParams.get('status'))
      return respond({ records: rows, total: rows.length, current: 1, size: 20 })
    }
    if (path === '/order/maintenance/admin/purchases' && method === 'POST') {
      assert.match(body.requestId, /^[\da-f-]{36}$/)
      assert.equal(body.supplierId, '701')
      assert.ok(body.lines.length > 0)
      const existing = purchaseRequests.get(body.requestId)
      if (existing) {
        assert.deepEqual(existing.body, body)
        return respond(existing.purchase)
      }
      const id = String(801 + maintenancePurchases.length)
      const items = body.lines.map((line, index) => {
        const material = maintenanceMaterials.find(row => row.id === line.materialId)
        return { ...line, id: `${id}${index}`, materialCode: material.materialCode, materialName: material.name,
          unit: material.unit, lineAmount: (line.quantity * Number(line.unitPrice)).toFixed(2), receivedQuantity: 0, rejectedQuantity: 0,
          quoteNo: maintenanceQuotes.find(quote => quote.id === line.quoteId)?.quoteNo }
      })
      const totalAmount = items.reduce((sum, item) => sum + Number(item.lineAmount), 0).toFixed(2)
      const purchase = { id, purchaseNo: `PO${id}`, supplierName: '校园维修供应商', supplierId: '701', contractId: body.contractId, contractNo: body.contractId ? 'CTR-UI-01' : null, expectedDeliveryOn: body.expectedDeliveryOn || (items.some(item => item.quoteId) ? '2026-12-13' : null), status: 'OPEN', totalAmount, paidAmount: '0.00', paymentStatus: null, note: body.note }
      purchaseDetails.set(id, { purchase, items, receipts: [], receiptLines: [] })
      purchaseRequests.set(body.requestId, { body, purchase })
      maintenancePurchases.push(purchase)
      if (losePurchaseResponse) {
        losePurchaseResponse = false
        return respond(null, 500, 500)
      }
      return respond(purchase)
    }
    if (/^\/order\/maintenance\/admin\/purchases\/\d+$/.test(path) && method === 'GET') {
      const detail = purchaseDetails.get(path.split('/').pop())
      return respond({ ...detail, payments: detail.purchase.id === '801' ? purchasePayments : [],
        paymentApplications: purchasePaymentApplications, paymentReversals: [],
        remainingAmount: (Number(detail.purchase.totalAmount) - Number(detail.purchase.paidAmount)).toFixed(2) })
    }
    if (path === '/order/maintenance/admin/purchases/803/receipts' && method === 'POST') {
      const previous = receiptRequests.get(body.requestId)
      if (previous) {
        assert.deepEqual(previous, body)
        return respond(maintenancePurchases[2])
      }
      const detail = purchaseDetails.get('803')
      const receiptId = String(1001 + detail.receipts.length)
      detail.receipts.push({ id: receiptId, receiverId: '7', note: body.note, createTime: '2026-12-11 10:00' })
      for (const line of body.lines) {
        const item = detail.items.find(item => item.id === line.itemId)
        assert.ok(line.acceptedQuantity + line.rejectedQuantity <= item.quantity - item.receivedQuantity)
        item.receivedQuantity += line.acceptedQuantity
        item.rejectedQuantity += line.rejectedQuantity
        maintenanceMaterials.find(material => material.id === item.materialId).stockQuantity += line.acceptedQuantity
        detail.receiptLines.push({ ...line, receiptId, id: `${receiptId}-${line.itemId}` })
      }
      detail.purchase.status = detail.items.every(item => item.receivedQuantity === item.quantity) ? 'RECEIVED' : 'PARTIAL'
      if (detail.purchase.status === 'RECEIVED') detail.purchase.paymentStatus = 'UNPAID'
      receiptRequests.set(body.requestId, body)
      if (loseReceiptResponse) {
        loseReceiptResponse = false
        return respond(null, 500, 500)
      }
      return respond(detail.purchase)
    }
    if (path === '/order/maintenance/admin/payment-applications' && method === 'GET') {
      return respond({ records: purchasePaymentApplications, total: purchasePaymentApplications.length, current: 1, size: 20 })
    }
    if (path === '/order/maintenance/admin/payment-reversals' && method === 'GET') {
      return respond({ records: [], total: 0, current: 1, size: 20 })
    }
    if (path === '/order/maintenance/admin/payment-reminders' && method === 'GET') return respond([])
    if (path === '/order/maintenance/admin/purchases/801/payment-applications' && method === 'POST') {
      assert.match(body.requestId, /^[\da-f-]{36}$/)
      const existing = purchasePaymentRequests.get(body.requestId)
      if (existing) {
        assert.deepEqual(existing.body, body)
        return respond(existing.application)
      }
      const application = { ...body, id: String(951 + purchasePaymentApplications.length), purchaseId: '801', applicantId: '7', status: 'PENDING_APPROVAL' }
      purchasePaymentApplications.push(application)
      purchasePaymentRequests.set(body.requestId, { body, application })
      if (losePaymentResponse) {
        losePaymentResponse = false
        return respond(null, 500, 500)
      }
      return respond(application)
    }
    if (/^\/order\/maintenance\/admin\/payment-applications\/\d+\/decision$/.test(path) && method === 'PUT') {
      const application = purchasePaymentApplications.find(row => row.id === path.split('/')[5])
      application.status = body.approved ? 'APPROVED' : 'REJECTED'
      application.reviewerId = '8'
      return respond(application)
    }
    if (/^\/order\/maintenance\/admin\/payment-applications\/\d+\/payout$/.test(path) && method === 'POST') {
      const application = purchasePaymentApplications.find(row => row.id === path.split('/')[5])
      const purchase = maintenancePurchases[0]
      const paid = Number(purchase.paidAmount) + Number(application.amount)
      if (paid > Number(purchase.totalAmount)) return respond(null, 400, 400)
      const payment = { id: String(901 + purchasePayments.length), purchaseId: '801', amount: application.amount,
        channel: 'mock', channelTradeNo: `MOCK-PAYOUT-${application.requestId}`, recorderId: '8', createTime: '2026-12-11 10:00' }
      purchasePayments.push(payment)
      application.status = 'PAID'
      application.channelTradeNo = payment.channelTradeNo
      purchase.paidAmount = paid.toFixed(2)
      purchase.paymentStatus = paid === Number(purchase.totalAmount) ? 'PAID' : 'PARTIAL'
      return respond(application)
    }
    if (path === '/order/maintenance/admin/purchases/801/receive' && method === 'PUT') {
      assert.equal(maintenancePurchases[0].status, 'OPEN')
      maintenancePurchases[0].status = 'RECEIVED'
      maintenancePurchases[0].paymentStatus = 'UNPAID'
      purchaseDetails.get('801').items.forEach(item => { item.receivedQuantity = item.quantity })
      maintenanceMaterials[0].stockQuantity += 3
      maintenanceMaterials[0].averageUnitCost = '2.5000'
      maintenanceMaterials[1].stockQuantity += 2
      maintenanceMaterials[1].averageUnitCost = '8.0000'
      return respond(maintenancePurchases[0])
    }
    if (path === '/order/maintenance/admin/purchases/802/cancel' && method === 'PUT') {
      assert.equal(body.reason, '预算调整')
      maintenancePurchases[1].status = 'CANCELLED'
      return respond(maintenancePurchases[1])
    }
    if (path === '/order/maintenance/admin/materials' && method === 'POST') {
      maintenanceMaterials.push({ ...body, id: String(601 + maintenanceMaterials.length), stockQuantity: 0, averageUnitCost: '0.0000', status: 'ACTIVE' })
      return respond(maintenanceMaterials.at(-1))
    }
    if (path === '/order/maintenance/admin/materials/601/stock' && method === 'PUT') {
      assert.match(body.operationId, /^[\da-f-]{36}$/)
      maintenanceMaterials[0].stockQuantity += body.quantity
      maintenanceMaterials[0].averageUnitCost = body.unitCost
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
    if (path === '/order/maintenance/501' && method === 'GET') return respond({request:maintenanceRequest,logs:[],materials:[]})
    if (path === '/order/maintenance/admin/501/quote' && method === 'PUT') { maintenanceRequest.feeAmount = body.amount; maintenanceRequest.status = Number(body.amount) ? 'PENDING_PAYMENT' : 'OPEN'; maintenanceRequest.paymentStatus = Number(body.amount) ? 'SIMULATED_PENDING' : 'NOT_REQUIRED'; return respond(null) }
    if (path === '/order/maintenance/501/simulate-payment' && method === 'PUT') { maintenanceRequest.status = 'OPEN'; maintenanceRequest.paymentStatus = 'SIMULATED_PAID'; return respond(null) }
    if (path === '/order/maintenance/admin/501/assign' && method === 'PUT') { assert.equal(body.durationMinutes, 60); assert.ok(body.scheduledStartAt); maintenanceRequest.status = 'ASSIGNED'; maintenanceRequest.workerId = body.workerId; maintenanceRequest.scheduledStartAt = body.scheduledStartAt; return respond(null) }
    if (path === '/order/maintenance/worker/scheduling/weekly' && method === 'PUT') return respond(body)
    if (path === '/order/maintenance/worker/scheduling/skills' && method === 'PUT') return respond([])
    if (path === '/order/maintenance/worker/scheduling/areas' && method === 'PUT') return respond([])
    if (path === '/order/maintenance/worker/scheduling/leaves' && method === 'POST') return respond({ ...body, id: '778', status: 'PENDING' })
    if (path === '/order/maintenance/worker/scheduling/leaves' && method === 'GET') return respond([])
    if (path === '/order/maintenance/admin/inspection-plans' && method === 'PUT') {
      const plan = { ...body, id: String(maintenanceInspectionPlans.length + 1), status: body.enabled ? 'ACTIVE' : 'PAUSED' }
      maintenanceInspectionPlans.push(plan)
      return respond(plan)
    }
    if (/^\/order\/maintenance\/admin\/maintenance-reminders\/\d+\/acknowledge$/.test(path) && method === 'PUT') return respond({ ...body, status: 'ACKNOWLEDGED' })
    if (/^\/order\/maintenance\/worker\/inspection-tasks\/\d+\/submit$/.test(path) && method === 'PUT') return respond({ ...body, status: body.checks.some((item) => !item.passed) ? 'ABNORMAL' : 'COMPLETED' })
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
    if (path === '/product/spu/list') return respond('宿舍保洁'.includes(url.searchParams.get('keyword') || '') ? [{ id: '1', name: '宿舍保洁', description: '预约保洁', categoryId: '1', salesCount: 0 }] : [])
    if (path === '/product/categories/tree') return respond([{ id: '1', name: '宿舍保洁' }])
    if (path === '/search/hot-keywords') return respond(['保洁'])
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
      if (path === '/payment/tips' && method === 'GET') return respond([])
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
    await run('首页搜索分类与实际规格入口', async () => {
      const ctx = await context(browser)
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${h5}/student`)
      await page.getByText('查看规格与价格', { exact: true }).waitFor()
      assert.equal(await page.getByText('¥59', { exact: true }).count(), 0)
      assert.equal(await page.getByText('仅剩 32 张 · 速抢', { exact: true }).count(), 0)
      await page.getByRole('textbox', { name: '搜索服务' }).fill('无匹配服务')
      await page.getByRole('button', { name: '搜索', exact: true }).click()
      await page.getByText('当前分类暂无已上架服务', {exact:true}).waitFor()
      await page.getByRole('textbox', {name:'搜索服务'}).fill('')
      await Promise.all([
        page.waitForResponse(response => response.url().includes('categoryId=1')),
        page.locator('.business-grid button').filter({hasText:'宿舍保洁'}).click(),
      ])
      assert.ok(calls.some(call => call.path === '/product/spu/list' && call.query.includes('categoryId=1')))
      await page.locator('.service-card').first().click()
      await page.waitForURL(`${h5}/student/service/1`)
      await page.getByText('¥12.50', { exact: true }).first().waitFor()
      await ctx.close()
    })
    await run('跨端会话写入后清除地址栏凭据并保留原路由', async () => {
      const ctx = await context(browser)
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      const session = { accessToken: 'session-access', refreshToken: 'session-refresh', userId: '7', userType: 'STUDENT', nickname: '测试学生' }
      await page.goto(`${h5}/student/addresses?source=login#session=${encodeURIComponent(JSON.stringify(session))}`)
      await page.waitForURL(`${h5}/student/addresses?source=login`)
      assert.equal(await page.evaluate(() => localStorage.getItem('accessToken')), session.accessToken)
      assert.equal(await page.evaluate(() => localStorage.getItem('refreshToken')), session.refreshToken)
      await page.reload()
      assert.equal(await page.evaluate(() => localStorage.getItem('userType')), 'STUDENT')
      await ctx.close()
    })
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
      await page.getByRole('button', { name: '立即预约' }).click()
      const appointment = new Date(Date.now()+2*86400000)
      await page.getByLabel('预约时间', {exact:true}).fill(new Date(appointment.getTime()-appointment.getTimezoneOffset()*60000).toISOString().slice(0,16))
      await page.getByRole('button', { name: '提交订单并去支付' }).click()
      await page.waitForURL('**/student/orders/ORD-UI?created=1')
      await page.getByRole('button', { name: '支付', exact: true }).click()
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
      await page.getByText('MNT-UI', { exact: false }).first().waitFor()
      await page.locator('.van-popup:visible').getByText('查看报修记录', {exact:true}).click()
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
      await operations.getByRole('textbox', { name: '输入补库数量，单位为 个' }).fill('3')
      await operations.locator('.el-message-box').filter({ hasText: '补充 10A 保险丝' }).getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByRole('textbox', { name: '输入本次补库的单位成本' }).fill('2.5000')
      await operations.locator('.el-message-box').filter({ hasText: '材料成本' }).getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByRole('row').filter({ has: operations.getByRole('cell', { name: 'FUSE-10A', exact: true }) })
        .getByRole('cell', { name: '3', exact: true }).waitFor()
      await operations.getByRole('button', { name: '检查 SLA 超时' }).click()
      await operations.getByRole('button', { name: '派单', exact: true }).click()
      await operations.getByRole('textbox', { name: '选择预约开始时间', exact: true }).fill('2026-12-12T10:00')
      await operations.locator('.el-message-box').filter({ hasText: '选择预约开始时间' }).getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByRole('textbox', { name: '预计服务时长（分钟）', exact: true }).fill('60')
      await operations.locator('.el-message-box').filter({ hasText: '预计服务时长（分钟）' }).getByRole('button', { name: '确定', exact: true }).click()
      await operations.getByRole('textbox', { name: '必需技能编号，可留空', exact: true }).fill('')
      await operations.locator('.el-message-box').filter({ hasText: '必需技能编号，可留空' }).getByRole('button', { name: '确定', exact: true }).click()
      await operations.locator('.el-message-box').filter({ hasText: '可派师傅：' }).locator('input').fill('9')
      await operations.locator('.el-message-box').filter({ hasText: '可派师傅：' }).getByRole('button', { name: '确定', exact: true }).click()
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
    await run('供应商合同、采购重试、入库、分次付款及取消', async () => {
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
      await selectPurchaseOption('供应商', '校园维修供应商')
      await page.getByLabel('合同编号', { exact: true }).fill('CTR-UI-01')
      await page.getByLabel('合同名称', { exact: true }).fill('校园维修年度合同')
      await page.getByLabel('开始日期', { exact: true }).fill('2026-01-01')
      await page.getByLabel('结束日期', { exact: true }).fill('2027-12-31')
      await page.getByLabel('账期天数', { exact: true }).fill('15')
      await page.getByLabel('合同条款', { exact: true }).fill('验收后 15 天结算')
      await page.getByRole('button', { name: '新增合同', exact: true }).click()
      await page.getByRole('cell', { name: 'CTR-UI-01', exact: true }).waitFor()
      await page.getByRole('button', { name: '编辑合同', exact: true }).click()
      await page.getByLabel('合同条款', { exact: true }).fill('验收后 15 天结算，按月对账')
      await page.getByRole('button', { name: '保存合同', exact: true }).click()
      assert.equal(maintenanceContracts[0].terms, '验收后 15 天结算，按月对账')
      async function selectPurchaseOption(label, name) {
        const input = page.getByRole('combobox', { name: label, exact: true })
        const listId = await input.getAttribute('aria-controls')
        await input.locator('xpath=ancestor::div[contains(@class, "el-select__wrapper")]').click()
        await page.locator(`[id="${listId}"]`).getByRole('option', { name, exact: true }).click()
      }
      async function fillPurchase() {
        await selectPurchaseOption('采购供应商', '校园维修供应商')
        await selectPurchaseOption('采购合同', 'CTR-UI-01 · 校园维修年度合同')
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
      assert.equal(createCalls[0].body.contractId, '751')
      await page.getByRole('button', { name: '采购详情', exact: true }).click()
      await page.getByRole('dialog').getByRole('cell', { name: '16.00', exact: true }).waitFor()
      await page.getByRole('dialog').locator('.el-dialog__headerbtn').click()
      await page.getByRole('button', { name: '验收入库', exact: true }).click()
      await page.locator('.el-message-box:visible').getByRole('button', { name: '确定', exact: true }).click()
      await page.getByRole('cell', { name: '已入库', exact: true }).waitFor()
      const stockRow = page.getByRole('row').filter({ has: page.getByRole('cell', { name: 'FUSE-10A', exact: true }) })
      await stockRow.getByRole('cell', { name: '6', exact: true }).waitFor()
      assert.equal(maintenanceMaterials[1].stockQuantity, 2)
      await page.getByRole('button', { name: '采购详情', exact: true }).click()
      const purchaseDialog = page.getByRole('dialog', { name: '采购详情' })
      await purchaseDialog.getByText('付款状态 待付款 · 已付 ¥0.00 · 待付 ¥23.50', { exact: true }).waitFor()
      await purchaseDialog.getByLabel('本次付款金额', { exact: true }).fill('23.50')
      await purchaseDialog.getByLabel('付款备注', { exact: true }).fill('首款')
      const failedPayment = page.waitForResponse(response => response.url().endsWith('/801/payment-applications') && response.request().method() === 'POST')
      await purchaseDialog.getByRole('button', { name: '提交付款申请', exact: true }).click()
      assert.equal((await failedPayment).status(), 500)
      await purchaseDialog.getByRole('button', { name: '提交付款申请', exact: true }).click()
      await purchaseDialog.getByRole('cell', { name: 'PENDING_APPROVAL', exact: true }).first().waitFor()
      const applicationCalls = calls.filter(call => call.path.endsWith('/801/payment-applications') && call.method === 'POST')
      assert.equal(applicationCalls.length, 2)
      assert.equal(applicationCalls[0].body.requestId, applicationCalls[1].body.requestId)
      assert.equal(purchasePaymentApplications.length, 1)
      await purchaseDialog.locator('.el-dialog__headerbtn').click()
      const applicationRow = page.getByRole('row').filter({ has: page.getByRole('cell', { name: 'PENDING_APPROVAL', exact: true }) }).first()
      await applicationRow.getByRole('button', { name: '批准', exact: true }).click()
      await page.locator('.el-message-box:visible input').fill('金额凭证已核对')
      await page.locator('.el-message-box:visible').getByRole('button', { name: '确定', exact: true }).click()
      await page.getByRole('cell', { name: 'APPROVED', exact: true }).waitFor()
      await page.getByRole('button', { name: '执行渠道打款', exact: true }).click()
      await page.getByRole('cell', { name: 'PAID', exact: true }).waitFor()
      await page.getByRole('button', { name: '采购详情', exact: true }).click()
      await purchaseDialog.getByText('付款状态 已付清 · 已付 ¥23.50 · 待付 ¥0.00', { exact: true }).waitFor()
      const paymentCalls = calls.filter(call => call.path.endsWith('/801/payment-applications') && call.method === 'POST')
      assert.equal(paymentCalls.length, 2)
      assert.equal(paymentCalls[0].body.requestId, paymentCalls[1].body.requestId)
      assert.equal(purchasePayments.length, 1)
      await purchaseDialog.getByLabel('采购付款流水', { exact: true }).getByRole('cell', { name: /MOCK-PAYOUT-/ }).waitFor()
      assert.equal(await purchaseDialog.getByRole('button', { name: '提交付款申请', exact: true }).count(), 0)
      await purchaseDialog.locator('.el-dialog__headerbtn').click()
      await fillPurchase()
      await page.getByRole('button', { name: '创建采购单', exact: true }).click()
      await page.getByRole('cell', { name: 'PO802', exact: true }).waitFor()
      await page.getByRole('button', { name: '取消采购', exact: true }).click()
      await page.locator('.el-message-box:visible input').fill('预算调整')
      await page.locator('.el-message-box:visible').getByRole('button', { name: '确定', exact: true }).click()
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
    await run('供应商汇总对账、分页、逾期差异筛选及失败重试', async () => {
      maintenancePurchases[0].paidAmount = '21.50'
      maintenancePurchases[0].paymentStatus = 'PARTIAL'
      reconciliationPurchases = Array.from({ length: 20 }, (_, index) => ({
        id: String(822 - index), purchaseNo: `PO${822 - index}`, totalAmount: '10.00', paidAmount: '10.00',
        ledgerAmount: '10.00', differenceAmount: '0.00', remainingAmount: '0.00', overdue: false,
      }))
      reconciliationPurchases.push({ id: '801', purchaseNo: 'PO801', contractNo: 'CTR-UI-01',
        totalAmount: '23.50', paidAmount: '21.50', ledgerAmount: '23.50', differenceAmount: '-2.00',
        remainingAmount: '2.00', overdue: true, paymentDueOn: '2026-12-10' })
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/maintenance`)
      await page.getByRole('button', { name: '供应商对账', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: '供应商对账', exact: true })
      await dialog.getByText('SUP-001 · 校园维修供应商 · 当前对账日期 2026-12-11（上海时区）', { exact: true }).waitFor()
      await dialog.getByRole('cell', { name: '223.50', exact: true }).first().waitFor()
      await dialog.getByRole('cell', { name: 'PO822', exact: true }).waitFor()
      await dialog.locator('.el-pagination .btn-next').click()
      await dialog.getByRole('cell', { name: 'PO801', exact: true }).waitFor()
      await dialog.getByRole('cell', { name: '-2.00', exact: true }).waitFor()
      assert.ok(calls.some(call => call.path.endsWith('/701/reconciliation') && call.query.includes('page=2')))
      await dialog.getByRole('button', { name: '查看采购', exact: true }).click()
      const purchaseDialog = page.getByRole('dialog', { name: '采购详情', exact: true })
      await purchaseDialog.getByLabel('采购付款流水', { exact: true })
        .getByRole('cell', { name: purchasePayments[0].channelTradeNo, exact: true }).waitFor()
      await purchaseDialog.locator('.el-dialog__headerbtn').click()
      async function selectReconciliationView(name) {
        const input = dialog.getByRole('combobox', { name: '对账明细筛选', exact: true })
        const listId = await input.getAttribute('aria-controls')
        await input.locator('xpath=ancestor::div[contains(@class, "el-select__wrapper")]').click()
        await page.locator(`[id="${listId}"]`).getByRole('option', { name, exact: true }).click()
      }
      await selectReconciliationView('逾期未付清')
      await dialog.getByRole('cell', { name: '已逾期', exact: true }).waitFor()
      assert.ok(calls.some(call => call.path.endsWith('/701/reconciliation') && call.query.includes('view=OVERDUE') && call.query.includes('page=1')))
      await selectReconciliationView('付款流水差异')
      await dialog.getByRole('cell', { name: '-2.00', exact: true }).waitFor()
      await selectReconciliationView('有待付余额')
      await dialog.getByRole('cell', { name: 'PO801', exact: true }).waitFor()
      failReconciliation = true
      const failed = page.waitForResponse(response => response.url().includes('/701/reconciliation') && response.status() === 500)
      await dialog.getByRole('button', { name: '刷新对账', exact: true }).click()
      await failed
      await dialog.getByRole('cell', { name: 'PO801', exact: true }).waitFor({ state: 'hidden' })
      failReconciliation = false
      await dialog.getByRole('button', { name: '刷新对账', exact: true }).click()
      await dialog.getByRole('cell', { name: 'PO801', exact: true }).waitFor()
      reconciliationPurchases = []
      await dialog.getByRole('button', { name: '刷新对账', exact: true }).click()
      await dialog.getByText('暂无数据', { exact: true }).waitFor()
      await dialog.locator('.el-dialog__headerbtn').click()
      await ctx.close()
    })
    await run('报价录入比价采用、分批拒收补送、验收重试及供应商绩效', async () => {
      maintenanceSuppliers[0].status = 'ACTIVE'
      const ctx = await context(browser, 'ADMIN')
      const page = await ctx.newPage()
      page.on('pageerror', error => failures.push(error.message))
      await page.goto(`${admin}/maintenance`)
      async function select(label, name) {
        const input = page.getByRole('combobox', { name: label, exact: true })
        const listId = await input.getAttribute('aria-controls')
        await input.locator('xpath=ancestor::div[contains(@class, "el-select__wrapper")]').click()
        await page.locator(`[id="${listId}"]`).getByRole('option', { name, exact: true }).click()
      }
      await select('报价供应商', '校园维修供应商')
      await select('报价材料', '10A 保险丝（个）')
      await page.getByLabel('报价编号', { exact: true }).fill('QT-UI-01')
      await page.getByLabel('含税到校单价', { exact: true }).fill('2.00')
      await page.getByLabel('起订数量', { exact: true }).fill('3')
      await page.getByLabel('交期天数', { exact: true }).fill('2')
      await page.getByLabel('报价生效日期', { exact: true }).fill('2026-01-01')
      await page.getByLabel('报价截止日期', { exact: true }).fill('2027-12-31')
      await page.getByRole('button', { name: '保存报价', exact: true }).click()
      await page.getByRole('cell', { name: 'QT-UI-01', exact: true }).waitFor()
      await page.getByRole('button', { name: '停用报价', exact: true }).click()
      await page.getByRole('button', { name: '启用报价', exact: true }).click()
      await page.getByRole('button', { name: '停用报价', exact: true }).waitFor()
      await select('比价材料', '10A 保险丝（个）')
      await page.getByLabel('比价数量', { exact: true }).fill('3')
      await page.getByRole('button', { name: '查询有效报价', exact: true }).click()
      await page.getByRole('cell', { name: '6.00', exact: true }).waitFor()
      await page.getByRole('button', { name: '采用报价', exact: true }).click()
      assert.equal(await page.getByLabel('采购单价 1', { exact: true }).inputValue(), '2.00')
      assert.equal(await page.getByLabel('采购单价 1', { exact: true }).isDisabled(), true)
      await page.getByRole('button', { name: '创建采购单', exact: true }).click()
      const purchaseRow = page.getByRole('row').filter({ has: page.getByRole('cell', { name: 'PO803', exact: true }) })
      await purchaseRow.getByRole('cell', { name: '2026-12-13', exact: true }).waitFor()
      const created = calls.filter(call => call.path === '/order/maintenance/admin/purchases' && call.method === 'POST').at(-1)
      assert.equal(created.body.lines[0].quoteId, '951')
      await purchaseRow.getByRole('button', { name: '采购详情', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: '采购详情', exact: true })
      await dialog.getByLabel('10A 保险丝本次合格', { exact: true }).fill('1')
      await dialog.getByLabel('10A 保险丝本次拒收', { exact: true }).fill('1')
      await dialog.getByLabel('验收说明', { exact: true }).fill('一件破损，待补送')
      const failed = page.waitForResponse(response => response.url().endsWith('/803/receipts') && response.status() === 500)
      await dialog.getByRole('button', { name: '提交本批次验收', exact: true }).click()
      await failed
      await dialog.getByRole('button', { name: '提交本批次验收', exact: true }).click()
      await purchaseRow.getByRole('cell', { name: '分批验收中', exact: true }).waitFor()
      const batches = calls.filter(call => call.path.endsWith('/803/receipts'))
      assert.equal(batches.length, 2)
      assert.equal(batches[0].body.requestId, batches[1].body.requestId)
      assert.equal(purchaseDetails.get('803').receipts.length, 1)
      assert.equal(maintenanceMaterials[0].stockQuantity, 7)
      assert.equal(await dialog.getByRole('button', { name: '提交付款申请', exact: true }).count(), 0)
      await dialog.getByRole('cell', { name: '一件破损，待补送', exact: true }).waitFor()
      await dialog.getByLabel('10A 保险丝本次合格', { exact: true }).fill('2')
      await dialog.getByRole('button', { name: '提交本批次验收', exact: true }).click()
      await purchaseRow.getByRole('cell', { name: '已入库', exact: true }).waitFor()
      await dialog.getByRole('button', { name: '提交付款申请', exact: true }).waitFor()
      assert.equal(maintenanceMaterials[0].stockQuantity, 9)
      assert.equal(purchaseDetails.get('803').receiptLines.length, 2)
      await dialog.locator('.el-dialog__headerbtn').click()
      await page.getByRole('button', { name: '供应商绩效', exact: true }).click()
      const performance = page.getByRole('dialog', { name: '供应商绩效', exact: true })
      await performance.getByText('88.89%', { exact: true }).waitFor()
      await performance.getByText('100.00%', { exact: true }).waitFor()
      await performance.getByRole('button', { name: '刷新绩效', exact: true }).click()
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
    console.log('Browser flow checks passed: 14. APIs were fixture-controlled.')
  } finally { await browser.close() }
})().catch(error => { console.error(error); console.error(JSON.stringify(calls.slice(-15), null, 2)); console.error(failures); process.exitCode = 1 })
