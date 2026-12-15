import { createRouter, createWebHistory } from 'vue-router'
import { appUrl } from '@shared/utils/navigation'
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/student' },
    { path: '/invite', component: () => import('@/views/student/Social.vue'), meta: { title: '校园邀请' } },
    { path: '/student/social/:mode', component: () => import('@/views/student/Social.vue'), meta: { title: '校园好友' } },
    { path: '/worker/social/:mode', component: () => import('@/views/student/Social.vue'), meta: { title: '校园好友' } },
    { path: '/student', component: () => import('@/views/student/Home.vue'), meta: { title: '校享云' } },
    { path: '/student/service/:id', component: () => import('@/views/student/ServiceDetail.vue'), meta: { title: '服务详情' } },
    { path: '/student/order/confirm', component: () => import('@/views/student/OrderConfirm.vue'), meta: { title: '确认订单' } },
    { path: '/student/addresses', component: () => import('@/views/student/Addresses.vue'), meta: { title: '地址簿' } },
    { path: '/student/orders/:orderNo', component: () => import('@/views/student/OrderDetail.vue'), meta: { title: '订单详情' } },
    { path: '/worker/orders/:orderNo', component: () => import('@/views/student/OrderDetail.vue'), meta: { title: '工单详情' } },
    { path: '/student/orders', component: () => import('@/views/student/Orders.vue'), meta: { title: '我的订单' } },
    { path: '/student/maintenance', component: () => import('@/views/student/Maintenance.vue'), meta: { title: '校园报修' } },
    { path: '/student/coupon', component: () => import('@/views/student/Coupon.vue'), meta: { title: '优惠券' } },
    { path: '/student/im/:sessionId', component: () => import('@/views/student/Chat.vue'), meta: { title: '消息' } },
    { path: '/student/im/:sessionId/info', component: () => import('@/views/student/ChatInfo.vue'), meta: { title: '聊天信息' } },
    { path: '/student/im/:sessionId/contact', component: () => import('@/views/student/ChatInfo.vue'), meta: { title: '联系人资料' } },
    { path: '/student/messages', component: () => import('@/views/student/Messages.vue'), meta: { title: '消息' } },
    { path: '/worker/messages', component: () => import('@/views/student/Messages.vue'), meta: { title: '消息' } },
    { path: '/worker/im/:sessionId', component: () => import('@/views/student/Chat.vue'), meta: { title: '消息' } },
    { path: '/worker/im/:sessionId/info', component: () => import('@/views/student/ChatInfo.vue'), meta: { title: '聊天信息' } },
    { path: '/worker/im/:sessionId/contact', component: () => import('@/views/student/ChatInfo.vue'), meta: { title: '联系人资料' } },
    { path: '/student/profile', component: () => import('@/views/student/Profile.vue'), meta: { title: '我的' } },
    { path: '/worker', component: () => import('@/views/worker/Home.vue'), meta: { title: '师傅端' } },
    { path: '/worker/orders', component: () => import('@/views/worker/Orders.vue'), meta: { title: '工单' } },
    { path: '/worker/maintenance', component: () => import('@/views/student/Maintenance.vue'), meta: { title: '维修工单' } },
    { path: '/worker/income', component: () => import('@/views/worker/Income.vue'), meta: { title: '收入' } },
    { path: '/worker/income/bills', component: () => import('@/views/worker/Bills.vue'), meta: { title: '收入账单' } },
    { path: '/worker/profile', component: () => import('@/views/student/Profile.vue'), meta: { title: '我的' } },
  ],
})
router.beforeEach((to, _from, next) => {
  if (to.path === '/login') {
    const userType = localStorage.getItem('userType')
    if (localStorage.getItem('accessToken')) {
      next(userType === 'WORKER' ? '/worker' : '/student')
    } else {
      window.location.assign(appUrl('admin', '/login').toString())
    }
    return
  }
  const fragment = new URLSearchParams(to.hash.slice(1))
  const encodedSession = fragment.get('session')
  if (encodedSession) {
    try {
      const session = JSON.parse(encodedSession)
      for (const key of ['accessToken', 'refreshToken', 'userId', 'userType', 'nickname']) {
        if (session[key] != null) localStorage.setItem(key, session[key])
      }
    } catch { localStorage.removeItem('accessToken') }
    next({ path: to.path, query: to.query, hash: '', replace: true })
    return
  }
  // Accept existing access-token links and remove credentials from the address bar.
  if (typeof to.query.token === 'string') {
    localStorage.setItem('accessToken', to.query.token)
    const query = { ...to.query }
    delete query.token
    next({ path: to.path, query, replace: true })
    return
  }
  if (!localStorage.getItem('accessToken')) {
    const login = appUrl('admin', '/login')
    if (to.path === '/invite' && typeof to.query.code === 'string' && /^[a-f0-9-]{36}$/.test(to.query.code)) {
      login.searchParams.set('invite', to.query.code)
    }
    window.location.assign(login.toString())
    return
  }
  if (to.path.startsWith('/worker') && localStorage.getItem('userType') !== 'WORKER') {
    next('/student')
    return
  }
  next()
})
export default router
