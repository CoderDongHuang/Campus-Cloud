<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'

interface ReconciliationPurchase {
  id: string
  purchaseNo: string
  contractNo?: string
  totalAmount: string
  paidAmount: string
  remainingAmount: string
  ledgerAmount: string
  differenceAmount: string
  paymentDueOn?: string
  overdue: boolean
}

interface ReconciliationReport {
  supplier: { name: string; supplierCode: string }
  asOfDate: string
  summary: {
    purchaseCount: number
    totalAmount: string
    paidAmount: string
    remainingAmount: string
    ledgerAmount: string
    overdueCount: number
    overdueAmount: string
    differenceCount: number
    differenceAmount: string
  }
  purchases: { records: ReconciliationPurchase[]; total: number }
}

const props = defineProps<{ supplierId: string }>()
const emit = defineEmits<{ close: []; openPurchase: [id: string] }>()
const report = ref<ReconciliationReport | null>(null)
const loading = ref(false)
const page = ref(1)
const view = ref('ALL')

async function load() {
  loading.value = true
  try {
    const response = await http.get(`/api/v1/order/maintenance/admin/suppliers/${props.supplierId}/reconciliation`, {
      params: { view: view.value, page: page.value },
    })
    report.value = response.data.data
  } catch (error: any) {
    report.value = null
    ElMessage.error(error.message || '供应商对账加载失败')
  } finally { loading.value = false }
}

onMounted(load)
</script>

<template>
  <el-dialog :model-value="true" title="供应商对账" width="90%" @close="emit('close')">
    <div v-loading="loading">
      <template v-if="report">
        <p>{{ report.supplier.supplierCode }} · {{ report.supplier.name }} · 当前对账日期 {{ report.asOfDate }}（上海时区）</p>
        <p>汇总覆盖该供应商全部已入库采购单。逾期按应付日期早于对账日期且仍有待付余额计算。</p>
        <el-descriptions :column="3" border>
          <el-descriptions-item label="采购单数">{{ report.summary.purchaseCount }}</el-descriptions-item>
          <el-descriptions-item label="应付金额（元）">{{ report.summary.totalAmount }}</el-descriptions-item>
          <el-descriptions-item label="累计已付（元）">{{ report.summary.paidAmount }}</el-descriptions-item>
          <el-descriptions-item label="待付金额（元）">{{ report.summary.remainingAmount }}</el-descriptions-item>
          <el-descriptions-item label="付款流水金额（元）">{{ report.summary.ledgerAmount }}</el-descriptions-item>
          <el-descriptions-item label="逾期采购单数">{{ report.summary.overdueCount }}</el-descriptions-item>
          <el-descriptions-item label="逾期待付（元）">{{ report.summary.overdueAmount }}</el-descriptions-item>
          <el-descriptions-item label="差异采购单数">{{ report.summary.differenceCount }}</el-descriptions-item>
          <el-descriptions-item label="差异金额合计（绝对值，元）">{{ report.summary.differenceAmount }}</el-descriptions-item>
        </el-descriptions>
      </template>
      <div class="filters">
        <el-select v-model="view" aria-label="对账明细筛选" :disabled="loading" @change="page = 1; load()">
          <el-option label="全部已入库采购单" value="ALL" />
          <el-option label="有待付余额" value="UNPAID" />
          <el-option label="逾期未付清" value="OVERDUE" />
          <el-option label="付款流水差异" value="DIFFERENCE" />
        </el-select>
        <el-button :disabled="loading" @click="load">刷新对账</el-button>
      </div>
      <template v-if="report">
        <p>逐单差额为累计已付减去付款流水金额，差异汇总按绝对值合计。</p>
        <el-table :data="report.purchases.records" aria-label="供应商对账采购明细">
          <el-table-column prop="purchaseNo" label="采购单号" min-width="160" />
          <el-table-column prop="contractNo" label="合同编号" />
          <el-table-column prop="totalAmount" label="应付（元）" />
          <el-table-column prop="paidAmount" label="累计已付（元）" />
          <el-table-column prop="ledgerAmount" label="流水金额（元）" />
          <el-table-column prop="differenceAmount" label="差额（元）" />
          <el-table-column prop="remainingAmount" label="待付（元）" />
          <el-table-column prop="paymentDueOn" label="应付到期日" />
          <el-table-column label="逾期"><template #default="{ row }">{{ row.overdue ? '已逾期' : '—' }}</template></el-table-column>
          <el-table-column label="操作"><template #default="{ row }">
            <el-button link type="primary" @click="emit('openPurchase', row.id)">查看采购</el-button>
          </template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="page" :disabled="loading" :page-size="20"
          :total="Number(report.purchases.total)" layout="prev, pager, next, total" @current-change="load" />
      </template>
    </div>
  </el-dialog>
</template>

<style scoped>
.filters { display: flex; flex-wrap: wrap; gap: 12px; margin: 16px 0; }
.filters .el-select { width: 240px; }
.el-pagination { margin-top: 16px; }
</style>
