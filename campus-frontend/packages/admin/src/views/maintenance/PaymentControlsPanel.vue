<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '@shared/utils/request'

const suppliers = ref<any[]>([])
const applications = ref<any[]>([])
const reversals = ref<any[]>([])
const reminders = ref<any[]>([])
const statements = ref<any[]>([])
const supplierId = ref('')
const period = ref('')
const busy = ref(false)
const details = ref<any>(null)
const emit = defineEmits<{ updated: [] }>()

async function load() {
  const [supplierRows, applicationRows, reversalRows, reminderRows] = await Promise.all([
    http.get('/api/v1/order/maintenance/admin/suppliers'),
    http.get('/api/v1/order/maintenance/admin/payment-applications', { params: { page: 1 } }),
    http.get('/api/v1/order/maintenance/admin/payment-reversals', { params: { page: 1 } }),
    http.get('/api/v1/order/maintenance/admin/payment-reminders'),
  ])
  suppliers.value = supplierRows.data.data || []
  applications.value = applicationRows.data.data.records || []
  reversals.value = reversalRows.data.data.records || []
  reminders.value = reminderRows.data.data || []
  if (supplierId.value) await loadStatements()
}

async function loadStatements() {
  if (!supplierId.value) return
  const result = await http.get(`/api/v1/order/maintenance/admin/suppliers/${supplierId.value}/statements`, { params: { page: 1 } })
  statements.value = result.data.data.records || []
}

async function decide(path: string, approved: boolean) {
  busy.value = true
  try {
    const note = await ElMessageBox.prompt(approved ? '审批备注' : '驳回原因', '审核', { inputValue: approved ? '' : '材料或金额需重新核对' })
    await http.put(`/api/v1/order/maintenance/admin/${path}/decision`, { approved, note: note.value })
    ElMessage.success('审核结果已保存')
    await load()
  } catch (error: any) { if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '审核失败') }
  finally { busy.value = false }
}

async function payout(id: string) {
  busy.value = true
  try { await http.post(`/api/v1/order/maintenance/admin/payment-applications/${id}/payout`); ElMessage.success('渠道打款已完成'); await load(); emit('updated') }
  catch (error: any) { ElMessage.error(error.message || '渠道打款失败') }
  finally { busy.value = false }
}

async function acknowledge(id: string) {
  try { await http.put(`/api/v1/order/maintenance/admin/payment-reminders/${id}/acknowledge`); await load() }
  catch (error: any) { ElMessage.error(error.message || '提醒处理失败') }
}

async function archive() {
  if (!supplierId.value || !/^\d{4}-\d{2}$/.test(period.value)) return ElMessage.error('请选择供应商并填写 YYYY-MM 账期')
  busy.value = true
  try { await http.post(`/api/v1/order/maintenance/admin/suppliers/${supplierId.value}/statements`, { period: period.value }); await loadStatements(); ElMessage.success('历史账期快照已归档') }
  catch (error: any) { ElMessage.error(error.message || '归档失败') }
  finally { busy.value = false }
}

async function openStatement(id: string) {
  try { details.value = (await http.get(`/api/v1/order/maintenance/admin/statements/${id}`)).data.data }
  catch (error: any) { ElMessage.error(error.message || '对账单加载失败') }
}

const refreshOnPaymentUpdate = () => { load().catch((error: any) => ElMessage.error(error.message || '付款管理加载失败')) }
onMounted(() => { refreshOnPaymentUpdate(); window.addEventListener('procurement-payment-updated', refreshOnPaymentUpdate) })
onBeforeUnmount(() => window.removeEventListener('procurement-payment-updated', refreshOnPaymentUpdate))
</script>

<template>
  <el-card header="采购付款审批与逾期提醒" class="section">
    <el-table :data="applications" aria-label="采购付款申请">
      <el-table-column prop="id" label="申请编号" /><el-table-column prop="purchaseId" label="采购单" />
      <el-table-column prop="amount" label="申请金额（元）" /><el-table-column prop="status" label="状态" />
      <el-table-column prop="channelTradeNo" label="渠道交易号" />
      <el-table-column label="操作" min-width="180"><template #default="{ row }">
        <el-button v-if="row.status === 'PENDING_APPROVAL'" link type="primary" :disabled="busy" @click="decide(`payment-applications/${row.id}`, true)">批准</el-button>
        <el-button v-if="row.status === 'PENDING_APPROVAL'" link type="danger" :disabled="busy" @click="decide(`payment-applications/${row.id}`, false)">驳回</el-button>
        <el-button v-if="row.status === 'APPROVED'" link type="success" :disabled="busy" @click="payout(row.id)">执行渠道打款</el-button>
      </template></el-table-column>
    </el-table>
    <el-table :data="reversals" aria-label="采购付款冲正申请" class="section">
      <el-table-column prop="paymentId" label="付款流水" /><el-table-column prop="amount" label="冲正金额（元）" />
      <el-table-column prop="returnReference" label="供应商退回凭证" /><el-table-column prop="status" label="状态" />
      <el-table-column label="操作"><template #default="{ row }">
        <el-button v-if="row.status === 'PENDING_APPROVAL'" link type="primary" :disabled="busy" @click="decide(`payment-reversals/${row.id}`, true)">确认冲正</el-button>
        <el-button v-if="row.status === 'PENDING_APPROVAL'" link type="danger" :disabled="busy" @click="decide(`payment-reversals/${row.id}`, false)">驳回</el-button>
      </template></el-table-column>
    </el-table>
    <el-table :data="reminders" aria-label="采购逾期付款提醒" class="section">
      <el-table-column prop="purchaseId" label="采购单" /><el-table-column prop="paymentDueOn" label="应付日期" />
      <el-table-column prop="remainingAmount" label="待付余额（元）" /><el-table-column prop="reminderDate" label="提醒日期" />
      <el-table-column label="操作"><template #default="{ row }"><el-button v-if="row.status === 'OPEN'" link type="primary" @click="acknowledge(row.id)">标记已处理</el-button></template></el-table-column>
    </el-table>
  </el-card>

  <el-card header="供应商历史账期对账单" class="section">
    <el-select v-model="supplierId" placeholder="选择供应商" clearable @change="loadStatements"><el-option v-for="row in suppliers" :key="row.id" :label="row.name" :value="row.id" /></el-select>
    <el-input v-model="period" placeholder="YYYY-MM" class="period-input" />
    <el-button type="primary" :disabled="busy" @click="archive">归档已结束账期</el-button>
    <el-table :data="statements" class="section">
      <el-table-column prop="periodStart" label="账期起始" /><el-table-column prop="periodEnd" label="账期结束" />
      <el-table-column prop="purchaseAmount" label="采购金额（元）" /><el-table-column prop="paymentAmount" label="已付款（元）" />
      <el-table-column prop="reversalAmount" label="已冲正（元）" /><el-table-column prop="remainingAmount" label="期末余额（元）" />
      <el-table-column label="操作"><template #default="{ row }"><el-button link type="primary" @click="openStatement(row.id)">查看快照</el-button></template></el-table-column>
    </el-table>
  </el-card>
  <el-dialog :model-value="details !== null" title="历史账期快照" width="900px" @close="details = null">
    <p>{{ details.statement.supplierName }} · {{ details.statement.periodStart }} 至 {{ details.statement.periodEnd }} · 已归档快照</p>
    <el-table :data="details.lines"><el-table-column prop="purchaseNo" label="采购单"/><el-table-column prop="purchaseAmount" label="采购金额"/><el-table-column prop="paidAmount" label="已付"/><el-table-column prop="reversedAmount" label="冲正"/><el-table-column prop="remainingAmount" label="余额"/></el-table>
  </el-dialog>
</template>

<style scoped>
.section { margin-top: 16px; }
.period-input { width: 120px; margin: 0 10px; }
</style>
