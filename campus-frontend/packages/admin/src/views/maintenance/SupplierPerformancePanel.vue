<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'

const props = defineProps<{ supplierId: string }>()
const emit = defineEmits<{ close: [] }>()
const report = ref<any>(null)
const loading = ref(false)

function percent(value: string | null) { return value == null ? '暂无统计样本' : `${(Number(value) * 100).toFixed(2)}%` }

async function load() {
  loading.value = true
  try { report.value = (await http.get(`/api/v1/order/maintenance/admin/suppliers/${props.supplierId}/performance`)).data.data }
  catch (error: any) { report.value = null; ElMessage.error(error.message || '供应商绩效加载失败') }
  finally { loading.value = false }
}
onMounted(load)
</script>

<template>
  <el-dialog :model-value="true" title="供应商绩效" width="85%" @close="emit('close')">
    <div v-loading="loading">
      <template v-if="report">
        <p>{{ report.supplier.name }} · 统计日期 {{ report.asOfDate }}（上海时区）</p>
        <el-descriptions :column="3" border>
          <el-descriptions-item label="采购单数">{{ report.summary.purchaseCount }}</el-descriptions-item>
          <el-descriptions-item label="待到货">{{ report.summary.openCount }}</el-descriptions-item>
          <el-descriptions-item label="分批验收中">{{ report.summary.partialCount }}</el-descriptions-item>
          <el-descriptions-item label="已完成验收">{{ report.summary.receivedCount }}</el-descriptions-item>
          <el-descriptions-item label="已取消">{{ report.summary.cancelledCount }}</el-descriptions-item>
          <el-descriptions-item label="有效采购金额（元）">{{ report.summary.orderedAmount }}</el-descriptions-item>
          <el-descriptions-item label="合格数量">{{ report.summary.acceptedQuantity }}</el-descriptions-item>
          <el-descriptions-item label="拒收数量">{{ report.summary.rejectedQuantity }}</el-descriptions-item>
          <el-descriptions-item label="验收合格率">{{ percent(report.summary.acceptanceRate) }}</el-descriptions-item>
          <el-descriptions-item label="有交期的已完成单">{{ report.summary.onTimeEligibleCount }}</el-descriptions-item>
          <el-descriptions-item label="按期完成单数">{{ report.summary.onTimeCount }}</el-descriptions-item>
          <el-descriptions-item label="按期完成率">{{ percent(report.summary.onTimeRate) }}</el-descriptions-item>
          <el-descriptions-item label="超期未完成单">{{ report.summary.overduePurchaseCount }}</el-descriptions-item>
        </el-descriptions>
        <p>合格率按历次送验数量计算，替换拒收材料后的再次验收计入新样本。按期完成率以有承诺交期且已整单验收的采购单为样本。</p>
      </template>
      <el-button :disabled="loading" @click="load">刷新绩效</el-button>
    </div>
  </el-dialog>
</template>
