<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BillingPanel from '@/components/BillingPanel.vue'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
const router = useRouter()
const view = ref(useRoute().query.view === 'bills' ? 'bills' : 'orders')
const orders = ref<any[]>([])
const status = ref('')
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const statusMap: Record<string, string> = { PENDING_PAY: '待支付', PENDING_ACCEPT: '待接单', IN_PROGRESS: '服务中', WAIT_CONFIRM: '待验收', COMPLETED: '已完成', CANCELED: '已取消', REFUNDING: '退款中', REFUNDED: '已退款' }
async function load(reset = false) {
  if (loading.value) return
  loading.value = true
  if (reset) { page.value = 1; finished.value = false; orders.value = [] }
  try {
    const response = await http.get('/order/orders', { params: { page: page.value, size: 20, status: status.value || undefined } })
    const rows = response.data.data || []
    orders.value.push(...rows)
    page.value++
    finished.value = rows.length < 20
  } catch (error: any) { showFailToast(error.message || '订单加载失败') }
  finally { loading.value = false }
}
onMounted(() => load(true))
</script>
<template>
  <div class="page">
    <van-nav-bar title="我的订单" left-arrow @click-left="router.push('/student')" />
    <van-tabs v-model:active="view" color="#117e78"><van-tab title="服务订单" name="orders" /><van-tab title="收支账单" name="bills" /></van-tabs>
    <BillingPanel v-if="view === 'bills'" />
    <template v-else>
    <van-field label="订单状态"><template #input><select v-model="status" @change="load(true)"><option value="">全部状态</option><option v-for="(text, value) in statusMap" :key="value" :value="value">{{ text }}</option></select></template></van-field>
    <van-cell v-for="order in orders" :key="order.orderNo" :title="order.orderNo" :label="`${statusMap[order.status] || order.status} · ${formatDateTime(order.createTime)}`" :value="`¥${order.actualAmount}`" is-link @click="router.push(`/student/orders/${order.orderNo}`)" />
    <van-empty v-if="!loading && !orders.length" description="暂无订单" />
    <van-button v-if="!finished" block :loading="loading" @click="load()">加载更多</van-button>
    </template>
  </div>
</template>
<style scoped>.page { padding-bottom: 64px; }</style>
