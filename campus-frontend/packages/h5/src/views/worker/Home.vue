<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import axios from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
const wallet = ref<any>({ pendingAmount: 0, availableAmount: 0, totalEarned: 0 })
const orders = ref<any[]>([])
const recommendations = ref<any[]>([])
const recommended = ref(true)
const recommendationError = ref(false)
const pendingOrders = computed(() => recommended.value && !recommendationError.value
  ? recommendations.value : orders.value.filter(order => order.status === 'PENDING_ACCEPT'))
const activeOrders = computed(() => orders.value.filter((x:any) => x.status === 'IN_PROGRESS'))
const loading = ref(false)
const error = ref('')
const busy = ref('')
async function load() {
  loading.value = true
  error.value = ''
  try {
    const [w, pending, active, suggestions] = await Promise.all([
      axios.get('/settlement/wallet'),
      axios.get('/order/worker/orders', { params: { pool: true, page: 1, size: 20 } }),
      axios.get('/order/worker/orders', { params: { status: 'IN_PROGRESS', page: 1, size: 20 } }),
      axios.get('/order/worker/recommendations').catch(() => null),
    ])
    recommendationError.value = !suggestions
    recommendations.value = (suggestions?.data.data || []).map((item:any) => ({
      ...item.order, appointmentText:formatDateTime(item.order.appointmentTime),
      reason:item.matched ? '技能匹配' : '预约时间优先',
    }))
    wallet.value = w.data.data || {}
    orders.value = [...(pending.data.data || []), ...(active.data.data || [])]
      .map(order => ({ ...order, appointmentText: formatDateTime(order.appointmentTime) }))
  } catch (failure:any) {
    error.value = failure.message || '工作台加载失败'
  } finally {
    loading.value = false
  }
}
async function updateOrder(orderNo: string, action: 'accept' | 'complete') {
  if (busy.value) return
  busy.value = orderNo
  try {
    await showConfirmDialog({ title: action === 'accept' ? '确认接单' : '提交完工',
      message: action === 'accept' ? '确认可以按预约时间提供本次服务？' : '确认已完成服务并通知学生验收？' })
    await axios.put(`/order/worker/orders/${orderNo}/${action}`)
    showSuccessToast(action === 'accept' ? '接单成功' : '已通知学生验收')
    await load()
  } catch (failure:any) {
    if (failure !== 'cancel' && failure !== 'close') showFailToast(failure.message || '操作失败')
  } finally {
    busy.value = ''
  }
}
onMounted(load)
</script>
<template>
  <div class="page">
    <van-loading v-if="loading" />
    <van-cell v-if="error" :title="error" value="重新加载" clickable @click="load" />
    <div class="wallet-card">
      <div class="w-today">累计收入</div>
      <div class="w-amount">¥{{ Number(wallet.totalEarned || 0).toFixed(2) }}</div>
      <div class="w-row">
        <span>待结算 ¥{{ Number(wallet.pendingAmount || 0).toFixed(2) }}</span>
        <span>可提现 ¥{{ Number(wallet.availableAmount || 0).toFixed(2) }}</span>
      </div>
    </div>
    <div class="income-entry">
      <van-cell title="收入与提现" label="查看到账统计、收入明细和提现进度" is-link to="/worker/income" />
    </div>
    <div class="quick-grid">
      <button @click="$router.push('/worker/messages')">
        <van-icon name="chat-o" size="25" /><span>消息与学生联系</span>
      </button>
      <button @click="$router.push('/worker/profile')">
        <van-icon name="contact" size="25" /><span>我的资料与服务技能</span>
      </button>
      <button @click="$router.push('/worker/orders')">
        <van-icon name="orders-o" size="25" /><span>待接工单池与任务</span>
      </button>
      <button @click="$router.push('/worker/orders?type=maintenance')">
        <van-icon name="setting-o" size="25" /><span>校园维修工单</span>
      </button>
    </div>
    <van-tabs>
      <van-tab title="待接单">
        <div class="ranking">
          <van-button size="small" :type="recommended ? 'primary' : 'default'" @click="recommended=true">为我推荐</van-button>
          <van-button size="small" :type="recommended ? 'default' : 'primary'" @click="recommended=false">最新发布</van-button>
          <van-button size="small" plain @click="$router.push('/worker/orders')">全部工单</van-button>
        </div>
        <p v-if="recommended && recommendationError" class="o-detail">推荐暂时不可用，已显示最新工单</p>
        <div v-for="order in pendingOrders" :key="order.orderNo" class="order-card" @click="$router.push('/worker/orders/' + order.orderNo)">
          <div class="order-main">
            <van-tag v-if="order.reason" type="primary" plain>{{ order.reason }}</van-tag>
            <div class="o-name">{{ order.serviceName?.replace(/[（(]演示[）)]/g, '') || '服务预约' }} · {{ order.skuName || '待确认规格' }}</div>
            <div class="o-detail">{{ order.orderNo }}</div>
            <div class="o-detail">{{ order.addressText || '查看工单详情' }}</div>
            <div class="o-detail">预约 {{ order.appointmentText || '待确认' }}</div>
            <div v-if="order.serviceRequest" class="o-detail">需求 {{ order.serviceRequest }}</div>
          </div>
          <div class="order-side">
            <div class="o-price">¥{{ Number(order.actualAmount || 0).toFixed(2) }}</div>
            <van-button size="small" round type="primary" :loading="busy === order.orderNo" :disabled="!!busy" @click.stop="updateOrder(order.orderNo, 'accept')">接单</van-button>
          </div>
        </div>
        <van-empty v-if="!loading && !pendingOrders.length" :description="recommended ? '暂无可推荐的预约，可查看全部工单' : '暂无新工单'" />
      </van-tab>
      <van-tab title="进行中">
        <div v-for="order in activeOrders" :key="order.orderNo" class="order-card" @click="$router.push('/worker/orders/' + order.orderNo)">
          <div class="order-main">
            <div class="o-name">{{ order.serviceName?.replace(/[（(]演示[）)]/g, '') || '服务预约' }} · {{ order.skuName || '待确认规格' }}</div>
            <div class="o-detail">{{ order.orderNo }}</div>
            <div class="o-detail">{{ order.addressText || '查看工单详情' }}</div>
            <div class="o-detail">预约 {{ order.appointmentText || '待确认' }}</div>
            <div v-if="order.serviceRequest" class="o-detail">需求 {{ order.serviceRequest }}</div>
          </div>
          <div class="order-side">
            <van-button size="small" round type="success" :loading="busy === order.orderNo" :disabled="!!busy" @click.stop="updateOrder(order.orderNo, 'complete')">完成服务</van-button>
          </div>
        </div>
        <van-empty v-if="!loading && !activeOrders.length" description="暂无进行中的工单" />
      </van-tab>
    </van-tabs>
  </div>
</template>
<style scoped>
.ranking { display:flex; gap:10px; padding:14px 0 4px; }.ranking button:last-child { margin-left:auto; }.page{padding-bottom:50px}.wallet-card{margin:16px;padding:24px;background:linear-gradient(135deg,#1565C0,#1976D2);border-radius:16px;color:#fff}.w-today{font-size:13px;opacity:.8}.w-amount{font-size:36px;font-weight:700;margin:4px 0}.w-row{display:flex;gap:24px;font-size:12px;opacity:.7}.income-entry{margin:0 16px;border-radius:14px;overflow:hidden}.quick-grid{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:14px 16px 18px}.quick-grid button{min-height:92px;border:0;border-radius:14px;background:#fff;color:#356d63;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:10px;font-size:12px}.order-card{display:flex;align-items:center;justify-content:space-between;gap:12px;margin:8px 16px;padding:15px;background:#fff;border-radius:12px}.order-main{min-width:0;flex:1}.order-side{display:flex;flex-direction:column;align-items:flex-end;gap:10px}.o-name{font-weight:600}.o-detail{color:#718189;font-size:12px;margin-top:6px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.o-price{color:#FF6B6B;font-weight:600}</style>
