const assert = require('node:assert/strict')
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const base = process.env.CAMPUS_H5_URL || 'http://127.0.0.1:3001'
const errors = []
const order = {orderId:'101',orderNo:'ORD-INTERACTION',status:'PENDING_PAY',actualAmount:29,appointmentTime:'2026-12-14T10:30:00',createTime:'2026-12-11T18:00:00'}

async function setup(browser) {
  const context = await browser.newContext({viewport:{width:390,height:844}})
  await context.addInitScript(() => {
    for (const [key,value] of Object.entries({accessToken:'test',refreshToken:'test',userId:'7',userType:'STUDENT'})) localStorage.setItem(key,value)
  })
  const state = {profile:{id:'7',nickname:'测试同学',phone:'18800003101',avatar:'',cover:''}, unread:3, posts:0, orderPayload:null, sentMessages:[], pay:0, uploads:0, images:{}, rejectUpload:false, rejectOrder:false}
  await context.route('**/api/v1/**', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname.replace('/api/v1','')
    const method = request.method()
    const respond = (data,code=200) => route.fulfill({contentType:'application/json',body:JSON.stringify({code,data,message:code === 200 ? 'success' : '测试请求失败，请重试'})})
    if (path === '/auth/profile') {
      if (method === 'PUT') Object.assign(state.profile,request.postDataJSON())
      return respond(state.profile)
    }
    if (path === '/user/school/profile') return respond(null)
    if (path === '/user/address/list') return respond([{id:'1',contactName:'测试同学',contactPhone:'18800003101',campusName:'主校区',buildingName:'1栋',roomNumber:'101',isDefault:1}])
    if (path === '/product/spu/1') return respond({spu:{id:'1',name:'保洁服务',description:'宿舍清洁服务',status:1},skus:[
      {id:'2',name:'基础服务',price:29,stock:100,duration:30},
      {id:'3',name:'标准服务',price:49,stock:50,duration:60},
      {id:'4',name:'深度服务',price:79,stock:20,duration:90},
      {id:'5',name:'售罄服务',price:99,stock:0,duration:120},
    ]})
    if (path === '/coupon/my') return respond([])
    if (path === '/order/orders' && method === 'POST') { state.posts++; state.orderPayload=request.postDataJSON(); return respond(order,state.rejectOrder ? 500 : 200) }
    if (path === '/order/orders') return respond([order])
    if (path === '/order/orders/' + order.orderNo) return respond({order,logs:[{logId:'1',remark:'订单创建',createTime:order.createTime}]})
    if (path === '/payment/pay') {state.pay++; return respond({channel:'mock',status:'PAY_SUCCESS'})}
    if (path === '/im/sessions') return respond([{sessionId:'support-7',title:'校享客服',type:'support',unread:state.unread,lastMessage:'你好',updatedAt:'2026-12-11T10:00:00Z'}])
    if (path === '/im/sessions/support-7') return respond({sessionId:'support-7',title:'校享客服',type:'support',readOnly:false})
    if (path === '/im/messages/support-7/read') {state.unread=0; return respond(null)}
    if (path === '/im/messages/support-7' && method === 'POST') { state.sentMessages.push(request.postDataJSON()); return respond(null) }
    if (path === '/im/messages/support-7') return respond([
      {id:'1',senderId:'8',content:'你好',createdAt:'2026-12-11T10:00:00Z'},
      ...state.sentMessages.map((item,index) => ({id:item.id,senderId:'7',content:item.content,createdAt:`2026-12-11T10:${String(index+1).padStart(2,'0')}:00Z`})),
    ])
    if (path === '/file/upload') {
      state.uploads++
      if (state.rejectUpload) return respond(null,500)
      const body = request.postDataBuffer()
      const start = body.indexOf(Buffer.from([137,80,78,71,13,10,26,10]))
      assert.ok(start >= 0)
      const end = body.indexOf(Buffer.from([73,69,78,68]),start) + 8
      const kind = body.includes(Buffer.from('filename="cover.png"')) ? 'cover' : 'avatar'
      state.images[kind] = body.subarray(start,end)
      assert.equal(state.images[kind].readUInt32BE(16),kind === 'avatar' ? 512 : 1200)
      assert.equal(state.images[kind].readUInt32BE(20),kind === 'avatar' ? 512 : Math.round(1200 * 270 / 390))
      return respond('/api/v1/file/0_7_' + kind + '.png')
    }
    if (path.startsWith('/file/0_7_')) return route.fulfill({contentType:'image/png',body:state.images[path.includes('cover') ? 'cover' : 'avatar']})
    throw new Error('Unhandled ' + method + ' ' + path)
  })
  const page = await context.newPage()
  page.on('pageerror',error => errors.push(error.message))
  return {context,page,state}
}

async function main() {
  const browser = await chromium.launch({headless:true,...(process.env.CAMPUS_CHROMIUM_EXECUTABLE ? {executablePath:process.env.CAMPUS_CHROMIUM_EXECUTABLE} : {})})
  try {
    const {context,page,state} = await setup(browser)
    // Loading Popup and Field routes first catches late component CSS overriding Toast and Dialog.
    await page.goto(base + '/student/profile')
    await page.getByText('修改密码',{exact:true}).click()
    await page.locator('.van-popup:visible').getByRole('button',{name:'确认修改密码'}).click()
    const toast = page.locator('.van-toast')
    await toast.getByText('新密码至少 8 个字符且不超过 72 字节',{exact:true}).waitFor()
    assert.equal(await toast.evaluate(el => getComputedStyle(el).backgroundColor),'rgba(0, 0, 0, 0.7)')
    await page.locator('.van-popup:visible').filter({hasText:'确认新密码'}).locator('.van-popup__close-icon').click()
    await page.goto(base + '/student/addresses')
    await page.getByRole('button',{name:'删除',exact:true}).click()
    const dialog = page.locator('.van-dialog')
    await dialog.getByText('确认删除该地址？',{exact:true}).waitFor()
    assert.equal(await dialog.evaluate(el => getComputedStyle(el).color),'rgb(51, 51, 51)')
    await dialog.getByRole('button',{name:'取消',exact:true}).click()
    await dialog.waitFor({state:'hidden'})
    console.log('PASS lazy-route popup, readable toast, dialog content and cancel action')

    await page.goto(base + '/student/service/1')
    const detailSkus = page.locator('.sku-option')
    await detailSkus.nth(1).click()
    assert.equal(await detailSkus.nth(1).getAttribute('aria-pressed'),'true')
    assert.equal(await detailSkus.nth(0).getAttribute('aria-pressed'),'false')
    assert.equal(await detailSkus.nth(3).isDisabled(),true)
    await detailSkus.nth(3).click({force:true})
    assert.equal(await detailSkus.nth(1).getAttribute('aria-pressed'),'true')
    await page.getByRole('button',{name:'立即预约'}).click()
    await page.waitForURL('**/student/order/confirm?spuId=1&skuId=3')
    await page.getByRole('button',{name:/标准服务/}).waitFor()
    assert.equal(await page.getByRole('button',{name:/标准服务/}).getAttribute('aria-pressed'),'true')
    const confirmSkus = page.locator('.sku-option')
    await confirmSkus.nth(2).click()
    assert.equal(await confirmSkus.nth(2).getAttribute('aria-pressed'),'true')
    assert.equal(await page.locator('.sku-option').nth(2).getAttribute('aria-pressed'),'true')
    await page.getByRole('button',{name:'提交订单并去支付'}).click()
    await page.getByRole('alert').getByText('请选择未来 30 天内的预约时间',{exact:true}).waitFor()
    assert.equal(state.posts,0)
    const appointment = new Date(Date.now() + 86400000)
    await page.getByLabel('预约时间',{exact:true}).fill(new Date(appointment.getTime()-appointment.getTimezoneOffset()*60000).toISOString().slice(0,16))
    state.rejectOrder=true
    await page.getByRole('button',{name:'提交订单并去支付'}).click()
    await page.getByRole('alert').getByText('测试请求失败，请重试',{exact:true}).waitFor()
    state.rejectOrder=false
    await page.getByRole('button',{name:'提交订单并去支付'}).click()
    await page.waitForURL('**/student/orders/' + order.orderNo + '?created=1')
    await page.getByText('订单已创建，下一步请支付',{exact:true}).waitFor()
    assert.equal(state.posts,2)
    assert.equal(state.orderPayload.skuId,'4')
    assert.ok(!(await page.locator('body').innerText()).includes('T10:30'))
    await page.getByRole('button',{name:'支付',exact:true}).click()
    await dialog.getByText('确认继续支付订单？支付结果将在本页更新。',{exact:true}).waitFor()
    await dialog.getByRole('button',{name:'取消',exact:true}).click()
    assert.equal(state.pay,0)
    await page.getByRole('button',{name:'支付',exact:true}).waitFor({state:'visible'})
    console.log('PASS required appointment, persistent API failure, order navigation, next-step feedback and date display')

    await page.goto(base + '/student/messages')
    const badge = page.locator('.avatar .unread-badge')
    await badge.getByText('3',{exact:true}).waitFor()
    const rects = await badge.evaluate(el => ({badge:el.getBoundingClientRect().toJSON(),avatar:el.parentElement.getBoundingClientRect().toJSON()}))
    assert.ok(rects.badge.width <= 25 && rects.badge.height <= 22)
    assert.ok(rects.badge.x > rects.avatar.x && rects.badge.y < rects.avatar.y)
    const read = page.waitForResponse(r => r.url().endsWith('/support-7/read'))
    await page.getByText('校享客服',{exact:true}).click()
    await page.getByText('你好',{exact:true}).waitFor()
    await read
    await page.getByLabel('消息内容',{exact:true}).fill('我想咨询服务时间')
    await page.getByRole('button',{name:'发送',exact:true}).click()
    await page.getByText('我想咨询服务时间',{exact:true}).waitFor()
    assert.equal(state.sentMessages.length,1)
    assert.equal(state.sentMessages[0].content,'我想咨询服务时间')
    await page.locator('.van-nav-bar__left').click()
    await page.getByText('校享客服',{exact:true}).waitFor()
    assert.equal(await badge.count(),0)
    console.log('PASS avatar-corner unread count, clearing after reading and message send')

    await page.goto(base + '/student/profile')
    const png = Buffer.from(await page.evaluate(() => {
      const canvas=document.createElement('canvas');canvas.width=600;canvas.height=300
      const ctx=canvas.getContext('2d');ctx.fillStyle='#ff0000';ctx.fillRect(0,0,300,300);ctx.fillStyle='#0000ff';ctx.fillRect(300,0,300,300)
      return canvas.toDataURL('image/png').split(',')[1]
    }),'base64')
    const image = {name:'wide-avatar.png',mimeType:'image/png',buffer:png}
    await page.getByLabel('头像文件',{exact:true}).setInputFiles(image)
    const crop = page.getByRole('dialog',{name:'裁剪头像'})
    const canvas = crop.getByLabel('头像裁剪区域')
    await crop.getByRole('button',{name:'保存',exact:true}).waitFor()
    await crop.getByRole('button',{name:'取消',exact:true}).click()
    assert.equal(state.uploads,0)
    await page.getByLabel('头像文件',{exact:true}).setInputFiles(image)
    await page.waitForFunction(() => !document.querySelector('.crop-actions .save').disabled)
    assert.equal(await crop.getByRole('slider').count(),0)
    const layout = await crop.evaluate(el => ({page:el.getBoundingClientRect().toJSON(),actions:el.querySelector('.crop-actions').getBoundingClientRect().toJSON(),frame:el.querySelector('.crop-mask').getBoundingClientRect().toJSON()}))
    assert.equal(layout.page.width,390)
    assert.equal(layout.page.height,844)
    assert.ok(layout.actions.y > layout.frame.bottom)
    assert.ok(Math.abs(layout.frame.x + layout.frame.width/2 - 195) < 1)
    await page.waitForFunction(() => document.querySelector('.crop-mask').classList.contains('preview'))
    await page.waitForFunction(() => getComputedStyle(document.querySelector('.crop-mask')).boxShadow.includes('rgb(30, 30, 30)'))
    const before = await canvas.evaluate(el => el.toDataURL())
    const box = await canvas.boundingBox()
    await canvas.hover()
    await page.mouse.wheel(0,-200)
    await page.waitForFunction(() => !document.querySelector('.crop-mask').classList.contains('preview'))
    await page.mouse.move(box.x+box.width/2,box.y+box.height/2)
    await page.mouse.down()
    await page.mouse.move(box.x+box.width*.75,box.y+box.height/2,{steps:10})
    await page.mouse.up()
    assert.notEqual(await canvas.evaluate(el => el.toDataURL()),before)
    const cdp = await context.newCDPSession(page)
    const center = {x:box.x+box.width/2,y:box.y+box.height/2}
    const beforePinch = await canvas.evaluate(el => el.toDataURL())
    await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{id:1,x:center.x-25,y:center.y},{id:2,x:center.x+25,y:center.y}]})
    await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{id:1,x:center.x-40,y:center.y},{id:2,x:center.x+40,y:center.y}]})
    await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]})
    assert.notEqual(await canvas.evaluate(el => el.toDataURL()),beforePinch)
    await cdp.detach()
    await page.waitForFunction(() => document.querySelector('.crop-mask').classList.contains('preview'))
    state.rejectUpload=true
    await crop.getByRole('button',{name:'保存',exact:true}).click()
    await crop.getByRole('alert').waitFor()
    state.rejectUpload=false
    await crop.getByRole('button',{name:'保存',exact:true}).click()
    await crop.waitFor({state:'hidden'})
    await page.reload()
    await page.waitForFunction(() => document.querySelector('.avatar img')?.naturalWidth === 512)
    assert.equal(state.uploads,2)
    console.log('PASS fullscreen avatar crop, bottom actions, idle preview, drag, wheel and pinch zoom, upload retry and persistence')
    await page.getByLabel('封面文件',{exact:true}).setInputFiles(image)
    const coverCrop = page.getByRole('dialog',{name:'裁剪封面'})
    await page.waitForFunction(() => !document.querySelector('.crop-actions .save').disabled)
    assert.equal(state.uploads,2)
    assert.equal(await coverCrop.locator('.crop-mask.round').count(),0)
    const coverBox = await coverCrop.locator('.crop-mask').boundingBox()
    assert.ok(Math.abs(coverBox.width / coverBox.height - 390/270) < 0.01)
    await page.waitForFunction(() => document.querySelector('.crop-mask').classList.contains('preview'))
    await coverCrop.getByRole('button',{name:'取消',exact:true}).click()
    assert.equal(state.uploads,2)
    await page.getByLabel('封面文件',{exact:true}).setInputFiles(image)
    await page.waitForFunction(() => !document.querySelector('.crop-actions .save').disabled)
    await coverCrop.locator('.crop-stage').press('+')
    await coverCrop.locator('.crop-stage').press('ArrowLeft')
    await coverCrop.getByRole('button',{name:'保存',exact:true}).click()
    await coverCrop.waitFor({state:'hidden'})
    await page.reload()
    await page.waitForFunction(() => document.querySelector('.cover')?.style.backgroundImage.includes('blob:'))
    assert.equal(state.uploads,3)
    console.log('PASS shared cover crop, profile aspect ratio, cancel, keyboard adjustment and persisted 1200px cover')
    assert.deepEqual(errors,[])
    await context.close()
  } finally {await browser.close()}
}
main().catch(error => {console.error(error);process.exitCode=1})
