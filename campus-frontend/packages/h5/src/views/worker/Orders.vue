<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
import AftercarePanel from '@shared/components/AftercarePanel.vue'
const router = useRouter()
const pool = ref(true)
const orders = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const busy = ref('')
async function load(reset = false) {
  if (loading.value) return
  loading.value = true
  if (reset) { page.value = 1; orders.value = []; finished.value = false }
  try {
    const response = await http.get('/order/worker/orders', { params: { pool: pool.value, page: page.value, size: 20 } })
    const rows = response.data.data || []
    orders.value.push(...rows); page.value++; finished.value = rows.length < 20
  } catch (error: any) { showFailToast(error.message || '工单加载失败') }
  finally { loading.value = false }
}
async function accept(orderNo: string) {
  if (busy.value) return
  busy.value = orderNo
  try { await http.put(`/order/worker/orders/${orderNo}/accept`); showSuccessToast('接单成功'); await load(true) }
  catch (error: any) { showFailToast(error.message || '接单失败') }
  finally { busy.value = '' }
}
onMounted(() => load(true))
</script>
<template>
  <div>
    <van-nav-bar title="工单" left-arrow @click-left="router.push('/worker')" />
    <van-tabs @change="(name: string | number) => { pool = name === 0; load(true) }"><van-tab title="待接工单池" /><van-tab title="我的任务" /></van-tabs>
    <van-cell v-for="order in orders" :key="order.orderNo" :title="order.orderNo" :label="`预约 ${formatDateTime(order.appointmentTime)} · ${order.status}`" :value="`¥${order.actualAmount}`">
      <template #right-icon><van-button v-if="pool" size="small" type="primary" :loading="busy === order.orderNo" @click="accept(order.orderNo)">接单</van-button><van-button v-else size="small" @click="router.push(`/worker/orders/${order.orderNo}`)">详情</van-button></template>
    </van-cell>
    <van-empty v-if="!loading && !orders.length" description="暂无工单" />
    <van-button v-if="!finished" block :loading="loading" @click="load()">加载更多</van-button>
    <AftercarePanel />
  </div>
</template>
