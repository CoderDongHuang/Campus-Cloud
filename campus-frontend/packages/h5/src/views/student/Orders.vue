<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'

interface CampusOrder {
  orderNo: string
  status: string
  actualAmount: number
  createTime: string
}

const orders = ref<CampusOrder[]>([])
const loading = ref(false)
const statusMap: Record<string, string> = {
  PENDING_PAY: '待支付', PENDING_ACCEPT: '待接单', IN_PROGRESS: '服务中',
  COMPLETED: '已完成', CANCELED: '已取消', REFUNDING: '退款中', REFUNDED: '已退款',
}

async function loadOrders() {
  loading.value = true
  try {
    const { data } = await http.get('/order/orders', { params: { page: 1, size: 20 } })
    orders.value = data.data ?? []
  } catch {
    showFailToast('订单加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(loadOrders)
</script>

<template>
  <div class="page">
    <van-nav-bar title="我的订单" />
    <van-pull-refresh v-model="loading" @refresh="loadOrders">
      <div v-for="order in orders" :key="order.orderNo" class="order-card">
        <div class="o-header"><span class="o-no">{{ order.orderNo }}</span>
          <span class="o-status">{{ statusMap[order.status] || order.status }}</span></div>
        <div class="o-amount">¥{{ Number(order.actualAmount).toFixed(2) }}</div>
        <div class="o-time">{{ order.createTime }}</div>
      </div>
      <van-empty v-if="!loading && !orders.length" description="暂无订单" />
    </van-pull-refresh>
  </div>
</template>

<style scoped>
.page { padding-bottom: 50px; }
.order-card { margin: 12px 16px; padding: 16px; background: #fff; border-radius: 12px; }
.o-header { display: flex; justify-content: space-between; margin-bottom: 8px; }
.o-no { font-size: 12px; color: #999; }
.o-status { font-size: 12px; color: #1989fa; }
.o-amount { font-size: 20px; font-weight: 700; color: #ee0a24; }
.o-time { margin-top: 4px; color: #999; font-size: 12px; }
</style>
