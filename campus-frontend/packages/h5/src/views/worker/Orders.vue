<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Maintenance from '@/views/student/Maintenance.vue'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
const router = useRouter()
const route = useRoute()
const orderType = computed(() => {
  if (route.query.type === 'maintenance') return 'maintenance'
  return route.query.type === 'tasks' ? 'tasks' : 'pool'
})
const pool = computed(() => orderType.value === 'pool')
function selectTab(type:string | number) {
  router.replace({path:'/worker/orders', query:type === 'pool' ? {} : {type}})
}
const orders = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const busy = ref('')
const statusNames: Record<string, string> = { PENDING_ACCEPT:'待接单', IN_PROGRESS:'服务中', WAIT_CONFIRM:'待验收', COMPLETED:'已完成', CANCELED:'已取消', REFUNDING:'退款处理中', REFUNDED:'已退款' }
let generation = 0
async function load(reset = false) {
  if (loading.value && !reset) return
  const current = reset ? ++generation : generation
  loading.value = true
  if (reset) { page.value = 1; orders.value = []; finished.value = false }
  try {
    const response = await http.get('/order/worker/orders', { params: { pool: pool.value, page: page.value, size: 20 } })
    if (current !== generation) return
    const rows = response.data.data || []
    orders.value.push(...rows); page.value++; finished.value = rows.length < 20
  } catch (error: any) { if (current === generation) showFailToast(error.message || '工单加载失败') }
  finally { if (current === generation) loading.value = false }
}
async function accept(orderNo: string) {
  if (busy.value) return
  busy.value = orderNo
  try { await http.put(`/order/worker/orders/${orderNo}/accept`); showSuccessToast('接单成功'); await load(true) }
  catch (error: any) { showFailToast(error.message || '接单失败') }
  finally { busy.value = '' }
}
watch(orderType, type => {
  if (type !== 'maintenance') load(true)
  else generation++
}, {immediate:true})
</script>
<template>
  <div>
    <van-tabs :active="orderType" @change="selectTab">
      <van-tab title="待接工单" name="pool" />
      <van-tab title="我的任务" name="tasks" />
      <van-tab title="校园维修" name="maintenance" />
    </van-tabs>
    <Maintenance v-if="orderType === 'maintenance'" embedded />
    <template v-else>
    <article v-for="order in orders" :key="order.orderNo" class="order-card">
      <button class="order-info" @click="router.push(`/worker/orders/${order.orderNo}`)">
        <strong>{{ order.serviceName?.replace(/[（(]演示[）)]/g, '') || '服务预约' }} · {{ order.skuName || '待确认规格' }}</strong>
        <span>{{ statusNames[order.status] || order.status }} · {{ order.orderNo }}</span>
        <span>地址 {{ order.addressText || '查看工单详情' }}</span>
        <span>预约 {{ formatDateTime(order.appointmentTime) || '待确认' }}</span>
        <span v-if="order.serviceRequest">需求 {{ order.serviceRequest }}</span>
      </button>
      <div class="order-actions"><strong>¥{{ Number(order.actualAmount || 0).toFixed(2) }}</strong>
        <van-button size="small" @click="router.push(`/worker/orders/${order.orderNo}`)">查看详情</van-button>
        <van-button v-if="pool" size="small" type="primary" :disabled="!!busy" :loading="busy === order.orderNo" @click="accept(order.orderNo)">接单</van-button>
      </div>
    </article>
    <van-empty v-if="!loading && !orders.length" description="暂无工单" />
    <van-button v-if="!finished" block :loading="loading" @click="load()">加载更多</van-button>
    </template>
  </div>
</template>
<style scoped>
.order-card{margin:14px 16px;padding:16px;background:#fff;border-radius:14px}.order-info{display:flex;flex-direction:column;gap:9px;width:100%;padding:0;border:0;background:none;text-align:left;color:#26383d}.order-info strong{font-size:15px}.order-info span{font-size:12px;color:#718189;overflow-wrap:anywhere;line-height:1.6}.order-actions{display:flex;align-items:center;gap:10px;margin-top:16px}.order-actions>strong{flex:1;color:#117e78}
</style>
