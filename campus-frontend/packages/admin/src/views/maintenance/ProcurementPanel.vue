<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '@shared/utils/request'
import SupplierReconciliationPanel from './SupplierReconciliationPanel.vue'
import SupplierPerformancePanel from './SupplierPerformancePanel.vue'
import ProcurementQuotePanel from './ProcurementQuotePanel.vue'
import PurchaseReceiptPanel from './PurchaseReceiptPanel.vue'
import PaymentControlsPanel from './PaymentControlsPanel.vue'

interface PurchaseLine {
  materialId: string
  quantity: number
  unitPrice: string
  quoteId?: string
  quoteNo?: string
}

defineProps<{ materials: any[] }>()
const emit = defineEmits<{ stockChanged: [] }>()
const suppliers = ref<any[]>([])
const contracts = ref<any[]>([])
const purchases = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const status = ref('')
const busy = ref(false)
const detail = ref<any>(null)
const supplierId = ref<string>()
const reconciliationSupplierId = ref<string>()
const performanceSupplierId = ref<string>()
const contractId = ref<string>()
const supplierForm = ref({ supplierCode: '', name: '', contactName: '', contactPhone: '', serviceScope: '', status: 'ACTIVE' })
const purchaseForm = ref<{ supplierId: string; contractId: string; note: string; expectedDeliveryOn: string; lines: PurchaseLine[] }>({
  supplierId: '', contractId: '', note: '', expectedDeliveryOn: '', lines: [{ materialId: '', quantity: 1, unitPrice: '0.00' }],
})
const contractForm = ref({ supplierId: '', contractNo: '', title: '', startsOn: '', endsOn: '', paymentDays: 0, terms: '', status: 'ACTIVE' })
const pendingPurchases = new Map<string, string>()
const paymentForm = ref({ amount: '', note: '' })
const pendingPayments = new Map<string, string>()
const reversalPaymentId = ref<string>()
const reversalForm = ref({ amount: '', returnReference: '', reason: '' })
const purchaseStatuses: Record<string, string> = { OPEN: '待入库', PARTIAL: '分批验收中', RECEIVED: '已入库', CANCELLED: '已取消' }
const paymentStatuses: Record<string, string> = { UNPAID: '待付款', PARTIAL: '部分付款', PAID: '已付清' }

async function load() {
  const [supplierRows, purchaseRows] = await Promise.all([
    http.get('/api/v1/order/maintenance/admin/suppliers'),
    http.get('/api/v1/order/maintenance/admin/purchases', { params: { status: status.value, page: page.value } }),
  ])
  const contractRows = await http.get('/api/v1/order/maintenance/admin/contracts', { params: { page: 1 } })
  suppliers.value = supplierRows.data.data || []
  contracts.value = contractRows.data.data.records || []
  purchases.value = purchaseRows.data.data.records || []
  total.value = Number(purchaseRows.data.data.total || 0)
}

async function saveContract() {
  busy.value = true
  try {
    const url = '/api/v1/order/maintenance/admin/contracts'
    if (contractId.value) await http.put(`${url}/${contractId.value}`, contractForm.value)
    else await http.post(url, contractForm.value)
    contractId.value = undefined
    contractForm.value = { supplierId: '', contractNo: '', title: '', startsOn: '', endsOn: '', paymentDays: 0, terms: '', status: 'ACTIVE' }
    ElMessage.success('采购合同已保存')
    await load()
  } catch (error: any) { ElMessage.error(error.message || '采购合同保存失败') }
  finally { busy.value = false }
}

function editContract(row: any) {
  contractId.value = row.id
  contractForm.value = {
    supplierId: row.supplierId, contractNo: row.contractNo, title: row.title,
    startsOn: row.startsOn, endsOn: row.endsOn, paymentDays: row.paymentDays,
    terms: row.terms, status: row.status,
  }
}

async function refresh() {
  try { await load() }
  catch (error: any) { ElMessage.error(error.message || '采购数据加载失败') }
}

function resetSupplier() {
  supplierId.value = undefined
  supplierForm.value = { supplierCode: '', name: '', contactName: '', contactPhone: '', serviceScope: '', status: 'ACTIVE' }
}

function editSupplier(row: any) {
  supplierId.value = row.id
  supplierForm.value = {
    supplierCode: row.supplierCode, name: row.name, contactName: row.contactName,
    contactPhone: row.contactPhone, serviceScope: row.serviceScope || '', status: row.status,
  }
}

async function saveSupplier() {
  busy.value = true
  try {
    const url = '/api/v1/order/maintenance/admin/suppliers'
    if (supplierId.value) await http.put(`${url}/${supplierId.value}`, supplierForm.value)
    else await http.post(url, supplierForm.value)
    resetSupplier()
    ElMessage.success('供应商已保存')
    await load()
  } catch (error: any) { ElMessage.error(error.message || '供应商保存失败') }
  finally { busy.value = false }
}

async function createPurchase() {
  if (!purchaseForm.value.supplierId || purchaseForm.value.lines.some(line => !line.materialId
      || !Number.isInteger(line.quantity) || line.quantity < 1 || line.quantity > 10000
      || !/^\d{1,6}(\.\d{1,2})?$/.test(line.unitPrice))) return ElMessage.error('请填写供应商、材料、数量及最多两位小数的单价')
  busy.value = true
  try {
    const retryKey = JSON.stringify(purchaseForm.value)
    const requestId = pendingPurchases.get(retryKey) || crypto.randomUUID()
    pendingPurchases.set(retryKey, requestId)
    await http.post('/api/v1/order/maintenance/admin/purchases', {
      ...purchaseForm.value, contractId: purchaseForm.value.contractId || null,
      expectedDeliveryOn: purchaseForm.value.expectedDeliveryOn || null,
      lines: purchaseForm.value.lines.map(({ materialId, quantity, unitPrice, quoteId }) => ({ materialId, quantity, unitPrice, quoteId })), requestId,
    })
    pendingPurchases.delete(retryKey)
    purchaseForm.value = { supplierId: '', contractId: '', note: '', expectedDeliveryOn: '', lines: [{ materialId: '', quantity: 1, unitPrice: '0.00' }] }
    page.value = 1
    status.value = ''
    ElMessage.success('采购单已创建')
    await load()
  } catch (error: any) { ElMessage.error(error.message || '采购单创建失败') }
  finally { busy.value = false }
}

async function showDetail(id: string) {
  try { detail.value = (await http.get(`/api/v1/order/maintenance/admin/purchases/${id}`)).data.data }
  catch (error: any) { ElMessage.error(error.message || '采购详情加载失败') }
}

async function selectQuote(quote: any, quantity: number) {
  const form = purchaseForm.value
  if (form.supplierId && form.supplierId !== quote.supplierId && form.lines.some(line => line.materialId)) {
    try { await ElMessageBox.confirm('切换供应商会重建当前采购明细，是否继续？', '采用报价') }
    catch { return }
    form.lines = []
  }
  if (form.supplierId !== quote.supplierId) form.contractId = ''
  form.supplierId = quote.supplierId
  const selected = { materialId: quote.materialId, quantity, unitPrice: String(quote.unitPrice), quoteId: quote.id, quoteNo: quote.quoteNo }
  const existing = form.lines.find(line => line.materialId === quote.materialId || !line.materialId)
  if (existing) Object.assign(existing, selected)
  else {
    if (form.lines.length >= 100) return ElMessage.error('采购明细最多 100 项')
    form.lines.push(selected)
  }
  ElMessage.success('报价已带入采购表单')
}

async function receiptSaved() {
  if (detail.value) await showDetail(detail.value.purchase.id)
  await refresh()
  emit('stockChanged')
}

async function receive(row: any) {
  busy.value = true
  try {
    await ElMessageBox.confirm(`确认 ${row.purchaseNo} 全部剩余材料已验收并入库？`, '验收入库')
    await http.put(`/api/v1/order/maintenance/admin/purchases/${row.id}/receive`)
    ElMessage.success('采购材料已入库')
    await load()
    emit('stockChanged')
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
  finally { busy.value = false }
}

async function recordPayment() {
  if (busy.value || !detail.value) return
  const { amount, note } = paymentForm.value
  if (!/^\d{1,12}(\.\d{1,2})?$/.test(amount) || Number(amount) <= 0) return ElMessage.error('请填写正数付款金额，金额最多两位小数')
  busy.value = true
  const purchaseId = detail.value.purchase.id
  const payload = { amount, note }
  const retryKey = JSON.stringify({ purchaseId, ...payload })
  const requestId = pendingPayments.get(retryKey) || crypto.randomUUID()
  pendingPayments.set(retryKey, requestId)
  try {
    await http.post(`/api/v1/order/maintenance/admin/purchases/${purchaseId}/payment-applications`, { ...payload, requestId })
    pendingPayments.delete(retryKey)
    paymentForm.value = { amount: '', note: '' }
    ElMessage.success('付款申请已提交，等待其他管理员审批')
    window.dispatchEvent(new Event('procurement-payment-updated'))
    await showDetail(purchaseId)
    await load()
  } catch (error: any) { ElMessage.error(error.message || '付款登记失败') }
  finally { busy.value = false }
}

async function requestReversal() {
  if (!reversalPaymentId.value || busy.value) return
  const { amount, returnReference, reason } = reversalForm.value
  if (!/^\d{1,12}(\.\d{1,2})?$/.test(amount) || Number(amount) <= 0 || !returnReference.trim() || !reason.trim())
    return ElMessage.error('请填写冲正金额、供应商退回凭证和原因')
  busy.value = true
  try {
    const requestId = crypto.randomUUID()
    await http.post(`/api/v1/order/maintenance/admin/payments/${reversalPaymentId.value}/reversals`, {
      requestId, amount, returnReference: returnReference.trim(), reason: reason.trim(),
    })
    reversalPaymentId.value = undefined
    reversalForm.value = { amount: '', returnReference: '', reason: '' }
    ElMessage.success('冲正申请已提交，等待其他管理员审批')
    window.dispatchEvent(new Event('procurement-payment-updated'))
    await showDetail(detail.value.purchase.id)
  } catch (error: any) { ElMessage.error(error.message || '冲正申请失败') }
  finally { busy.value = false }
}

async function cancel(row: any) {
  busy.value = true
  try {
    const answer = await ElMessageBox.prompt('填写取消原因', '取消采购', { inputPattern: /\S/, inputErrorMessage: '请填写取消原因' })
    await http.put(`/api/v1/order/maintenance/admin/purchases/${row.id}/cancel`, { reason: answer.value })
    ElMessage.success('采购单已取消')
    await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
  finally { busy.value = false }
}

onMounted(refresh)
</script>

<template>
  <PaymentControlsPanel @updated="detail && showDetail(detail.purchase.id)" />
  <el-card header="材料供应商" class="section">
    <el-form :model="supplierForm" label-width="90px" class="supplier-form">
      <el-form-item label="供应商编号"><el-input v-model="supplierForm.supplierCode" maxlength="64" /></el-form-item>
      <el-form-item label="供应商名称"><el-input v-model="supplierForm.name" maxlength="120" /></el-form-item>
      <el-form-item label="联系人"><el-input v-model="supplierForm.contactName" maxlength="64" /></el-form-item>
      <el-form-item label="联系电话"><el-input v-model="supplierForm.contactPhone" maxlength="32" /></el-form-item>
      <el-form-item label="供应范围"><el-input v-model="supplierForm.serviceScope" maxlength="500" /></el-form-item>
      <el-form-item label="供应商状态"><el-select v-model="supplierForm.status"><el-option label="启用" value="ACTIVE" /><el-option label="停用" value="DISABLED" /></el-select></el-form-item>
      <el-form-item><el-button type="primary" :disabled="busy" @click="saveSupplier">{{ supplierId ? '保存供应商' : '新增供应商' }}</el-button><el-button v-if="supplierId" @click="resetSupplier">结束编辑</el-button></el-form-item>
    </el-form>
    <el-table :data="suppliers">
      <el-table-column prop="supplierCode" label="供应商编号" />
      <el-table-column prop="name" label="供应商名称" />
      <el-table-column prop="contactName" label="联系人" />
      <el-table-column prop="contactPhone" label="联系电话" />
      <el-table-column prop="serviceScope" label="供应范围" />
      <el-table-column label="状态"><template #default="{row}">{{ row.status === 'ACTIVE' ? '启用' : '停用' }}</template></el-table-column>
      <el-table-column label="操作">
        <template #default="{row}">
          <el-button link type="primary" :disabled="busy" @click="editSupplier(row)">编辑供应商</el-button>
          <el-button link type="primary" :disabled="busy" @click="reconciliationSupplierId = row.id">供应商对账</el-button>
          <el-button link type="primary" :disabled="busy" @click="performanceSupplierId = row.id">供应商绩效</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>
  <ProcurementQuotePanel :suppliers="suppliers" :materials="materials" @select="selectQuote" />
  <el-card header="材料采购" class="section">
    <el-form :model="purchaseForm" label-width="90px">
      <el-form-item label="采购供应商">
        <el-select v-model="purchaseForm.supplierId" @change="purchaseForm.contractId = ''; purchaseForm.lines.forEach(line => { line.quoteId = undefined; line.quoteNo = undefined })">
          <el-option v-for="supplier in suppliers.filter(row => row.status === 'ACTIVE')"
            :key="supplier.id" :value="supplier.id" :label="supplier.name" />
        </el-select>
      </el-form-item>
      <el-form-item label="采购说明"><el-input v-model="purchaseForm.note" maxlength="500" /></el-form-item>
      <el-form-item label="承诺到货日期"><el-date-picker v-model="purchaseForm.expectedDeliveryOn" type="date" value-format="YYYY-MM-DD" placeholder="可留空，采用报价时按最长交期生成" /></el-form-item>
      <el-form-item label="采购合同"><el-select v-model="purchaseForm.contractId" clearable>
        <el-option v-for="contract in contracts.filter(row => row.status === 'ACTIVE' && row.supplierId === purchaseForm.supplierId)"
          :key="contract.id" :value="contract.id" :label="`${contract.contractNo} · ${contract.title}`" />
      </el-select></el-form-item>
      <div v-for="(line, index) in purchaseForm.lines" :key="index" class="purchase-line">
        <el-form-item :label="`采购材料 ${index + 1}`">
          <el-select v-model="line.materialId" @change="line.quoteId = undefined; line.quoteNo = undefined">
            <el-option v-for="material in materials" :key="material.id" :value="material.id" :label="`${material.name}（${material.unit}）`" />
          </el-select>
        </el-form-item>
        <el-form-item :label="`采购数量 ${index + 1}`"><el-input-number v-model="line.quantity" :min="1" :max="10000" :precision="0" /></el-form-item>
        <el-form-item :label="`采购单价 ${index + 1}`"><el-input v-model="line.unitPrice" inputmode="decimal" :disabled="!!line.quoteId" /></el-form-item>
        <span v-if="line.quoteId">报价 {{ line.quoteNo }} <el-button link @click="line.quoteId = undefined; line.quoteNo = undefined">清除报价</el-button></span>
        <el-button v-if="purchaseForm.lines.length > 1" :disabled="busy" @click="purchaseForm.lines.splice(index, 1)">移除材料</el-button>
      </div>
      <el-form-item>
        <el-button :disabled="busy || purchaseForm.lines.length >= 100"
          @click="purchaseForm.lines.push({ materialId: '', quantity: 1, unitPrice: '0.00' })">添加采购材料</el-button>
        <el-button type="primary" :disabled="busy" @click="createPurchase">创建采购单</el-button>
      </el-form-item>
    </el-form>
    <div class="purchase-filter">
      <el-select v-model="status" aria-label="采购状态筛选" @change="page = 1; refresh()">
        <el-option label="全部采购状态" value="" />
        <el-option v-for="(label, value) in purchaseStatuses" :key="value" :label="label" :value="value" />
      </el-select>
      <el-button @click="refresh">刷新采购</el-button>
    </div>
    <el-table :data="purchases">
      <el-table-column prop="purchaseNo" label="采购单号" min-width="160" />
      <el-table-column prop="supplierName" label="供应商" />
      <el-table-column prop="totalAmount" label="采购金额（元）" />
      <el-table-column prop="paidAmount" label="已付金额（元）" />
      <el-table-column label="付款状态"><template #default="{row}">{{ paymentStatuses[row.paymentStatus] || '—' }}</template></el-table-column>
      <el-table-column prop="paymentDueOn" label="应付到期日" />
      <el-table-column prop="expectedDeliveryOn" label="承诺到货日期" />
      <el-table-column label="状态"><template #default="{row}">{{ purchaseStatuses[row.status] || row.status }}</template></el-table-column>
      <el-table-column prop="receivedAt" label="入库时间" />
      <el-table-column label="操作" width="220">
        <template #default="{row}">
          <el-button link type="primary" @click="showDetail(row.id)">采购详情</el-button>
          <template v-if="['OPEN', 'PARTIAL'].includes(row.status)">
            <el-button link type="success" :disabled="busy" @click="receive(row)">{{ row.status === 'PARTIAL' ? '剩余材料入库' : '验收入库' }}</el-button>
            <el-button v-if="row.status === 'OPEN'" link type="danger" :disabled="busy" @click="cancel(row)">取消采购</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next, total" @current-change="refresh" />
  </el-card>
  <el-card header="采购合同" class="section">
    <el-form :model="contractForm" label-width="90px" class="supplier-form">
      <el-form-item label="供应商"><el-select v-model="contractForm.supplierId"><el-option v-for="supplier in suppliers" :key="supplier.id" :value="supplier.id" :label="supplier.name" /></el-select></el-form-item>
      <el-form-item label="合同编号"><el-input v-model="contractForm.contractNo" maxlength="64" /></el-form-item>
      <el-form-item label="合同名称"><el-input v-model="contractForm.title" maxlength="120" /></el-form-item>
      <el-form-item label="开始日期"><el-date-picker v-model="contractForm.startsOn" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      <el-form-item label="结束日期"><el-date-picker v-model="contractForm.endsOn" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      <el-form-item label="账期天数"><el-input-number v-model="contractForm.paymentDays" :min="0" :max="3650" /></el-form-item>
      <el-form-item label="合同条款"><el-input v-model="contractForm.terms" type="textarea" maxlength="2000" /></el-form-item>
      <el-form-item><el-button type="primary" :disabled="busy" @click="saveContract">{{ contractId ? '保存合同' : '新增合同' }}</el-button><el-button v-if="contractId" @click="contractId = undefined; contractForm = { supplierId: '', contractNo: '', title: '', startsOn: '', endsOn: '', paymentDays: 0, terms: '', status: 'ACTIVE' }">结束编辑</el-button></el-form-item>
    </el-form>
    <el-table :data="contracts"><el-table-column prop="contractNo" label="合同编号"/><el-table-column prop="title" label="合同名称"/><el-table-column prop="startsOn" label="开始"/><el-table-column prop="endsOn" label="结束"/><el-table-column prop="paymentDays" label="账期天数"/><el-table-column label="状态"><template #default="{row}">{{ row.status === 'ACTIVE' ? '启用' : '停用' }}</template></el-table-column><el-table-column label="操作"><template #default="{row}"><el-button link type="primary" :disabled="busy" @click="editContract(row)">编辑合同</el-button></template></el-table-column></el-table>
  </el-card>
  <SupplierReconciliationPanel v-if="reconciliationSupplierId" :key="reconciliationSupplierId"
    :supplier-id="reconciliationSupplierId" @close="reconciliationSupplierId = undefined" @open-purchase="showDetail" />
  <SupplierPerformancePanel v-if="performanceSupplierId" :key="performanceSupplierId"
    :supplier-id="performanceSupplierId" @close="performanceSupplierId = undefined" />
  <el-dialog :model-value="detail !== null" title="采购详情" :close-on-click-modal="!busy" :close-on-press-escape="!busy" :show-close="!busy" @close="detail = null; paymentForm = { amount: '', note: '' }">
    <template v-if="detail">
      <p>{{ detail.purchase.purchaseNo }} · {{ detail.purchase.supplierName }} · {{ purchaseStatuses[detail.purchase.status] }} · ¥{{ detail.purchase.totalAmount }}</p>
      <p v-if="detail.purchase.note">{{ detail.purchase.note }}</p>
      <p v-if="detail.purchase.expectedDeliveryOn">承诺到货日期 {{ detail.purchase.expectedDeliveryOn }}</p>
      <p v-if="detail.purchase.contractNo">合同 {{ detail.purchase.contractNo }} · {{ detail.purchase.contractTitle }} · 账期 {{ detail.purchase.paymentDays }} 天 · 应付到期 {{ detail.purchase.paymentDueOn || '验收入库后生成' }}</p>
      <p v-if="detail.purchase.contractTerms">{{ detail.purchase.contractTerms }}</p>
      <p v-if="detail.purchase.cancelReason">取消原因 {{ detail.purchase.cancelReason }}</p>
      <el-table :data="detail.items">
        <el-table-column prop="materialCode" label="材料编号" />
        <el-table-column prop="materialName" label="材料" />
        <el-table-column prop="quantity" label="数量" />
        <el-table-column prop="receivedQuantity" label="已验收合格" />
        <el-table-column prop="rejectedQuantity" label="累计拒收" />
        <el-table-column prop="quoteNo" label="报价编号" />
        <el-table-column prop="unit" label="单位" />
        <el-table-column prop="unitPrice" label="单价" />
        <el-table-column prop="lineAmount" label="金额" />
      </el-table>
      <PurchaseReceiptPanel :purchase="detail.purchase" :items="detail.items" :receipts="detail.receipts || []"
        :receipt-lines="detail.receiptLines || []" @busy-change="busy = $event" @saved="receiptSaved" />
      <template v-if="detail.purchase.status === 'RECEIVED'">
        <p>付款状态 {{ paymentStatuses[detail.purchase.paymentStatus] }} · 已付 ¥{{ detail.purchase.paidAmount }} · 待付 ¥{{ detail.remainingAmount }}</p>
        <el-table :data="detail.payments" aria-label="采购付款流水">
          <el-table-column prop="channelTradeNo" label="渠道交易号" />
          <el-table-column prop="amount" label="付款金额（元）" />
          <el-table-column prop="recorderId" label="登记人" />
          <el-table-column prop="createTime" label="登记时间" />
          <el-table-column prop="note" label="备注" />
          <el-table-column label="冲正"><template #default="{ row }"><el-button link type="warning" @click="reversalPaymentId = row.id">申请冲正</el-button></template></el-table-column>
        </el-table>
        <el-form v-if="reversalPaymentId" :model="reversalForm" label-width="120px" class="section">
          <p>填写供应商已退回款项的凭证，批准后冲减采购单已付金额。</p>
          <el-form-item label="冲正金额"><el-input v-model="reversalForm.amount" inputmode="decimal" :disabled="busy" /></el-form-item>
          <el-form-item label="退回凭证号"><el-input v-model="reversalForm.returnReference" maxlength="100" :disabled="busy" /></el-form-item>
          <el-form-item label="冲正原因"><el-input v-model="reversalForm.reason" maxlength="500" :disabled="busy" /></el-form-item>
          <el-form-item><el-button type="warning" :disabled="busy" @click="requestReversal">提交冲正申请</el-button></el-form-item>
        </el-form>
        <el-form v-if="detail.purchase.paymentStatus !== 'PAID'" :model="paymentForm" label-width="110px" class="section">
          <p>付款申请经其他管理员审批后，由渠道打款流程执行。</p>
          <el-form-item label="本次付款金额"><el-input v-model="paymentForm.amount" inputmode="decimal" :disabled="busy" /></el-form-item>
          <el-form-item label="付款备注"><el-input v-model="paymentForm.note" maxlength="500" :disabled="busy" /></el-form-item>
          <el-form-item><el-button type="primary" :disabled="busy" @click="recordPayment">提交付款申请</el-button></el-form-item>
        </el-form>
        <el-table :data="detail.paymentApplications || []" aria-label="采购付款审批记录">
          <el-table-column prop="amount" label="申请金额（元）" /><el-table-column prop="status" label="状态" />
          <el-table-column prop="reviewerId" label="审批人" /><el-table-column prop="channelTradeNo" label="渠道交易号" />
        </el-table>
        <el-table :data="detail.paymentReversals || []" aria-label="采购付款冲正记录" class="section">
          <el-table-column prop="paymentId" label="付款流水" /><el-table-column prop="amount" label="冲正金额" />
          <el-table-column prop="returnReference" label="供应商退回凭证" /><el-table-column prop="status" label="状态" />
        </el-table>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.section { margin-top: 16px; }
.supplier-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
.purchase-line { display: flex; flex-wrap: wrap; gap: 12px; }
.purchase-filter { display: flex; gap: 12px; margin: 16px 0; }
.purchase-filter .el-select { width: 200px; }
.el-pagination { margin-top: 16px; }
@media (max-width: 900px) {
  .supplier-form { grid-template-columns: 1fr; }
}
</style>
