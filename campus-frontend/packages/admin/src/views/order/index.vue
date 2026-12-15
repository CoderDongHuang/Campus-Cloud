<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage, ElMessageBox } from 'element-plus'
import AftercarePanel from '@shared/components/AftercarePanel.vue'
import { formatBusinessText } from '@shared/utils/businessText'
import { formatDateTime } from '@shared/utils/date'

const orders = ref<any[]>([])
const refunds = ref<any[]>([])
const loading = ref(false)
const page = ref(1)
const status = ref('')
const details = ref<any>(null)
async function detail(orderNo: string) {
  try { details.value = (await http.get(`/order/orders/${orderNo}`)).data.data }
  catch (error: any) { ElMessage.error(error.message || '详情加载失败') }
}

async function assign(orderNo: string) {
  try {
    const worker = await ElMessageBox.prompt('请输入已认证师傅的用户编号', '派单 / 转派', { inputPattern: /^\d+$/, inputErrorMessage: '请输入有效用户编号' })
    const reason = await ElMessageBox.prompt('请输入原因', '派单记录', { inputValidator: (value: string) => !!value?.trim() || '请填写原因' })
    await http.put(`/order/admin/orders/${orderNo}/assign`, { workerId: worker.value, reason: reason.value })
    ElMessage.success('派单成功'); await fetchOrders()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}
function exportPage() {
  const cell = (value: unknown) => '"' + String(value ?? '').replace(/^[=+@-]/, "'").replace(/"/g, '""') + '"'
  const rows = [['订单号','用户编号','师傅编号','状态','实付金额','创建时间'], ...orders.value.map((order) => [order.orderNo,order.userId,order.workerId,order.status,order.actualAmount,order.createTime])]
  const url = URL.createObjectURL(new Blob(['\uFEFF' + rows.map((row) => row.map(cell).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' }))
  const anchor = document.createElement('a'); anchor.href = url; anchor.download = `订单-第${page.value}页.csv`; anchor.click(); URL.revokeObjectURL(url)
}
async function fetchOrders() {
  loading.value = true
  try {
    const [oRes, rRes] = await Promise.all([
      http.get('/api/v1/order/admin/orders', { params: { page: page.value, size: 20, status: status.value || undefined } }),
      http.get('/api/v1/order/admin/refunds'),
    ])
    orders.value = oRes.data.data || []
    refunds.value = rRes.data.data || []
  } catch (error: any) { ElMessage.error(error.message || '订单加载失败') }
  loading.value = false
}

async function approveRefund(refundId: number) {
  try { await http.put(`/api/v1/order/admin/refunds/${refundId}/approve`); ElMessage.success('退款审核已处理，请查看结果'); await fetchOrders() }
  catch (error: any) { ElMessage.error(error.message || '退款处理失败') }
}

const statusMap: Record<string, string> = {
  PENDING_PAY: '待支付', PENDING_ACCEPT: '待接单', IN_PROGRESS: '服务中', WAIT_CONFIRM: '待验收',
  COMPLETED: '已完成', CANCELED: '已取消', REFUNDING: '退款中', REFUNDED: '已退款',
}

onMounted(fetchOrders)
</script>

<template>
  <div>
    <div class="page-header"><h2>订单管理</h2></div>
    <AftercarePanel />

    <!-- 退款审核区 -->
    <el-card v-if="refunds.length" header="⏳ 待审核退款" style="margin-bottom:20px">
      <el-table :data="refunds" size="small">
        <el-table-column prop="refundId" label="退款ID" width="100" />
        <el-table-column prop="orderNo" label="订单号" />
        <el-table-column prop="refundAmount" label="退款金额" width="100" />
        <el-table-column prop="reason" label="原因" /><el-table-column prop="status" label="处理状态" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button size="small" type="success" @click="approveRefund(row.refundId)">通过</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-button @click="exportPage">导出当前页</el-button>
    <!-- 订单列表 -->
    <el-card>
      <el-select v-model="status" placeholder="订单状态" clearable @change="page = 1; fetchOrders()"><el-option v-for="(label, value) in statusMap" :key="value" :label="label" :value="value" /></el-select>
      <el-table :data="orders" v-loading="loading">
        <el-table-column prop="orderNo" label="订单号" width="220" />
        <el-table-column prop="userId" label="用户ID" width="100" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">{{ statusMap[row.status] || row.status }}</template>
        </el-table-column>
        <el-table-column prop="actualAmount" label="金额(¥)" width="80" />
        <el-table-column prop="createTime" label="创建时间" width="180" />
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button size="small" text @click="detail(row.orderNo)">详情</el-button><el-button v-if="['PENDING_ACCEPT','IN_PROGRESS'].includes(row.status)" size="small" text @click="assign(row.orderNo)">派单 / 转派</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-button :disabled="page === 1" @click="page--; fetchOrders()">上一页</el-button><span>第 {{ page }} 页</span><el-button :disabled="orders.length < 20" @click="page++; fetchOrders()">下一页</el-button>
    </el-card>
    <el-dialog :model-value="!!details" title="订单详情" @close="details = null"><template v-if="details"><el-descriptions :column="1" border><el-descriptions-item label="订单号">{{ details.order.orderNo }}</el-descriptions-item><el-descriptions-item label="状态">{{ statusMap[details.order.status] }}</el-descriptions-item><el-descriptions-item label="师傅编号">{{ details.order.workerId || '待分派' }}</el-descriptions-item><el-descriptions-item label="预约">{{ formatDateTime(details.order.appointmentTime) }}</el-descriptions-item></el-descriptions><el-timeline><el-timeline-item v-for="item in details.logs" :key="item.logId" :timestamp="formatDateTime(item.createTime)">{{ formatBusinessText(item.remark) }}</el-timeline-item></el-timeline></template></el-dialog>
  </div>
</template>

<style scoped>
.page-header { margin-bottom: 20px; }
.page-header h2 { margin: 0; font-size: 20px; }
</style>
