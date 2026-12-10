<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'

const props = defineProps<{ suppliers: any[]; materials: any[] }>()
const emit = defineEmits<{ select: [quote: any, quantity: number] }>()
const form = ref({ supplierId: '', materialId: '', quoteNo: '', unitPrice: '0.00', minQuantity: 1,
  leadDays: 1, validFrom: '', validUntil: '', note: '' })
const rows = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const busy = ref(false)
const comparison = ref<any>(null)
const comparisonPage = ref(1)
const compareForm = ref({ materialId: '', quantity: 1 })

async function loadQuotes() {
  const response = await http.get('/api/v1/order/maintenance/admin/quotes', { params: { page: page.value } })
  rows.value = response.data.data.records || []
  total.value = Number(response.data.data.total || 0)
}

async function refresh() {
  busy.value = true
  try { await loadQuotes() }
  catch (error: any) { ElMessage.error(error.message || '报价加载失败') }
  finally { busy.value = false }
}

async function save() {
  busy.value = true
  try {
    await http.post('/api/v1/order/maintenance/admin/quotes', form.value)
    ElMessage.success('供应商报价已保存')
    form.value.quoteNo = ''
    comparison.value = null
    page.value = 1
    await loadQuotes()
  } catch (error: any) { ElMessage.error(error.message || '报价保存失败') }
  finally { busy.value = false }
}

async function setStatus(row: any) {
  busy.value = true
  try {
    await http.put(`/api/v1/order/maintenance/admin/quotes/${row.id}/status`, {
      status: row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE',
    })
    comparison.value = null
    await loadQuotes()
  } catch (error: any) { ElMessage.error(error.message || '报价状态更新失败') }
  finally { busy.value = false }
}

async function compare() {
  if (!compareForm.value.materialId) return ElMessage.error('请选择比价材料')
  busy.value = true
  try {
    const response = await http.get('/api/v1/order/maintenance/admin/quotes/compare', {
      params: { ...compareForm.value, page: comparisonPage.value },
    })
    comparison.value = response.data.data
  } catch (error: any) {
    comparison.value = null
    ElMessage.error(error.message || '报价比较失败')
  } finally { busy.value = false }
}

function supplierName(id: string) { return props.suppliers.find(row => row.id === id)?.name || id }
function materialName(id: string) { return props.materials.find(row => row.id === id)?.name || id }
onMounted(refresh)
</script>

<template>
  <el-card header="供应商报价与比价" class="section">
    <el-form :model="form" label-width="125px" class="quote-form">
      <el-form-item label="报价供应商"><el-select v-model="form.supplierId">
        <el-option v-for="row in suppliers.filter(item => item.status === 'ACTIVE')" :key="row.id" :value="row.id" :label="row.name" />
      </el-select></el-form-item>
      <el-form-item label="报价材料"><el-select v-model="form.materialId">
        <el-option v-for="row in materials" :key="row.id" :value="row.id" :label="`${row.name}（${row.unit}）`" />
      </el-select></el-form-item>
      <el-form-item label="报价编号"><el-input v-model="form.quoteNo" maxlength="64" /></el-form-item>
      <el-form-item label="含税到校单价"><el-input v-model="form.unitPrice" inputmode="decimal" /></el-form-item>
      <el-form-item label="起订数量"><el-input-number v-model="form.minQuantity" :min="1" :max="10000" :precision="0" /></el-form-item>
      <el-form-item label="交期天数"><el-input-number v-model="form.leadDays" :min="0" :max="365" :precision="0" /></el-form-item>
      <el-form-item label="报价生效日期"><el-date-picker v-model="form.validFrom" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      <el-form-item label="报价截止日期"><el-date-picker v-model="form.validUntil" type="date" value-format="YYYY-MM-DD" /></el-form-item>
      <el-form-item label="报价备注"><el-input v-model="form.note" maxlength="500" /></el-form-item>
      <el-form-item><el-button type="primary" :disabled="busy" @click="save">保存报价</el-button></el-form-item>
    </el-form>
    <el-table :data="rows" aria-label="供应商报价记录">
      <el-table-column prop="quoteNo" label="报价编号" />
      <el-table-column label="供应商"><template #default="{ row }">{{ supplierName(row.supplierId) }}</template></el-table-column>
      <el-table-column label="材料"><template #default="{ row }">{{ materialName(row.materialId) }}</template></el-table-column>
      <el-table-column prop="unitPrice" label="单价（元）" />
      <el-table-column prop="minQuantity" label="起订量" />
      <el-table-column prop="leadDays" label="交期天数" />
      <el-table-column prop="validFrom" label="生效日期" />
      <el-table-column prop="validUntil" label="截止日期" />
      <el-table-column label="状态"><template #default="{ row }">{{ row.status === 'ACTIVE' ? '启用' : '停用' }}</template></el-table-column>
      <el-table-column label="操作"><template #default="{ row }">
        <el-button link :disabled="busy" @click="setStatus(row)">{{ row.status === 'ACTIVE' ? '停用报价' : '启用报价' }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :disabled="busy" :page-size="20" :total="total" layout="prev, pager, next, total" @current-change="refresh" />
    <el-form :model="compareForm" inline class="section">
      <el-form-item label="比价材料"><el-select v-model="compareForm.materialId" :disabled="busy" @change="comparison = null">
        <el-option v-for="row in materials" :key="row.id" :value="row.id" :label="`${row.name}（${row.unit}）`" />
      </el-select></el-form-item>
      <el-form-item label="比价数量"><el-input-number v-model="compareForm.quantity" :min="1" :max="10000" :precision="0" :disabled="busy" @change="comparison = null" /></el-form-item>
      <el-form-item><el-button :disabled="busy" @click="comparisonPage = 1; compare()">查询有效报价</el-button></el-form-item>
    </el-form>
    <template v-if="comparison">
      <p>按含税到校单价、交期天数排序，报价需满足当前日期和起订量。</p>
      <el-table :data="comparison.records" aria-label="有效报价比较">
        <el-table-column prop="quoteNo" label="报价编号" />
        <el-table-column prop="supplierName" label="供应商" />
        <el-table-column prop="materialName" label="材料" />
        <el-table-column prop="unit" label="单位" />
        <el-table-column prop="unitPrice" label="单价（元）" />
        <el-table-column prop="totalAmount" label="本次数量总价（元）" />
        <el-table-column prop="leadDays" label="交期天数" />
        <el-table-column prop="validUntil" label="报价截止" />
        <el-table-column label="操作"><template #default="{ row }">
          <el-button link type="primary" :disabled="busy" @click="emit('select', row, compareForm.quantity)">采用报价</el-button>
        </template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="comparisonPage" :disabled="busy" :page-size="20"
        :total="Number(comparison.total)" layout="prev, pager, next, total" @current-change="compare" />
    </template>
  </el-card>
</template>

<style scoped>
.section { margin-top: 16px; }
.quote-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
.el-pagination { margin-top: 16px; }
@media (max-width: 900px) { .quote-form { grid-template-columns: 1fr; } }
</style>
