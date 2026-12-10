<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '@shared/utils/request'

defineProps<{ materials: any[] }>()
const emit = defineEmits<{ stockChanged: [] }>()
const suppliers = ref<any[]>([])
const purchases = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const status = ref('')
const busy = ref(false)
const detail = ref<any>(null)
const supplierId = ref<string>()
const supplierForm = ref({ supplierCode: '', name: '', contactName: '', contactPhone: '', serviceScope: '', status: 'ACTIVE' })
const purchaseForm = ref({ supplierId: '', note: '', lines: [{ materialId: '', quantity: 1, unitPrice: '0.00' }] })
const pendingPurchases = new Map<string, string>()
const purchaseStatuses: Record<string, string> = { OPEN: '待入库', RECEIVED: '已入库', CANCELLED: '已取消' }

async function load() {
  const [supplierRows, purchaseRows] = await Promise.all([
    http.get('/api/v1/order/maintenance/admin/suppliers'),
    http.get('/api/v1/order/maintenance/admin/purchases', { params: { status: status.value, page: page.value } }),
  ])
  suppliers.value = supplierRows.data.data || []
  purchases.value = purchaseRows.data.data.records || []
  total.value = Number(purchaseRows.data.data.total || 0)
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
    await http.post('/api/v1/order/maintenance/admin/purchases', { ...purchaseForm.value, requestId })
    pendingPurchases.delete(retryKey)
    purchaseForm.value = { supplierId: '', note: '', lines: [{ materialId: '', quantity: 1, unitPrice: '0.00' }] }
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

async function receive(row: any) {
  busy.value = true
  try {
    await ElMessageBox.confirm(`确认 ${row.purchaseNo} 全部材料已验收并入库？`, '验收入库')
    await http.put(`/api/v1/order/maintenance/admin/purchases/${row.id}/receive`)
    ElMessage.success('采购材料已入库')
    await load()
    emit('stockChanged')
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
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
        </template>
      </el-table-column>
    </el-table>
  </el-card>
  <el-card header="材料采购" class="section">
    <el-form :model="purchaseForm" label-width="90px">
      <el-form-item label="采购供应商">
        <el-select v-model="purchaseForm.supplierId">
          <el-option v-for="supplier in suppliers.filter(row => row.status === 'ACTIVE')"
            :key="supplier.id" :value="supplier.id" :label="supplier.name" />
        </el-select>
      </el-form-item>
      <el-form-item label="采购说明"><el-input v-model="purchaseForm.note" maxlength="500" /></el-form-item>
      <div v-for="(line, index) in purchaseForm.lines" :key="index" class="purchase-line">
        <el-form-item :label="`采购材料 ${index + 1}`">
          <el-select v-model="line.materialId">
            <el-option v-for="material in materials" :key="material.id" :value="material.id" :label="`${material.name}（${material.unit}）`" />
          </el-select>
        </el-form-item>
        <el-form-item :label="`采购数量 ${index + 1}`"><el-input-number v-model="line.quantity" :min="1" :max="10000" :precision="0" /></el-form-item>
        <el-form-item :label="`采购单价 ${index + 1}`"><el-input v-model="line.unitPrice" inputmode="decimal" /></el-form-item>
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
      <el-table-column label="状态"><template #default="{row}">{{ purchaseStatuses[row.status] || row.status }}</template></el-table-column>
      <el-table-column prop="receivedAt" label="入库时间" />
      <el-table-column label="操作" width="220">
        <template #default="{row}">
          <el-button link type="primary" @click="showDetail(row.id)">采购详情</el-button>
          <template v-if="row.status === 'OPEN'">
            <el-button link type="success" :disabled="busy" @click="receive(row)">验收入库</el-button>
            <el-button link type="danger" :disabled="busy" @click="cancel(row)">取消采购</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="20" :total="total" layout="prev, pager, next, total" @current-change="refresh" />
  </el-card>
  <el-dialog :model-value="detail !== null" title="采购详情" @close="detail = null">
    <template v-if="detail">
      <p>{{ detail.purchase.purchaseNo }} · {{ detail.purchase.supplierName }} · {{ purchaseStatuses[detail.purchase.status] }} · ¥{{ detail.purchase.totalAmount }}</p>
      <p v-if="detail.purchase.note">{{ detail.purchase.note }}</p>
      <p v-if="detail.purchase.cancelReason">取消原因 {{ detail.purchase.cancelReason }}</p>
      <el-table :data="detail.items">
        <el-table-column prop="materialCode" label="材料编号" />
        <el-table-column prop="materialName" label="材料" />
        <el-table-column prop="quantity" label="数量" />
        <el-table-column prop="unit" label="单位" />
        <el-table-column prop="unitPrice" label="单价" />
        <el-table-column prop="lineAmount" label="金额" />
      </el-table>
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
