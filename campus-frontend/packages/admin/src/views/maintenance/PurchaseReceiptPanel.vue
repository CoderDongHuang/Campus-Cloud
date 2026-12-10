<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'

const props = defineProps<{ purchase: any; items: any[]; receipts: any[]; receiptLines: any[] }>()
const emit = defineEmits<{ saved: []; busyChange: [value: boolean] }>()
const quantities = ref<{ itemId: string; acceptedQuantity: number; rejectedQuantity: number }[]>([])
const note = ref('')
const loading = ref(false)
const pending = new Map<string, string>()

watch(() => props.items, items => {
  quantities.value = items.map(item => ({ itemId: item.id, acceptedQuantity: 0, rejectedQuantity: 0 }))
}, { immediate: true })

function receipt(id: string) { return props.receipts.find(row => row.id === id) }
function material(itemId: string) { return props.items.find(item => item.id === itemId)?.materialName || itemId }

async function save() {
  if (loading.value) return
  const lines = quantities.value.filter(line => line.acceptedQuantity > 0 || line.rejectedQuantity > 0)
  if (!lines.length) return ElMessage.error('请填写本次合格或拒收数量')
  for (const line of lines) {
    const item = props.items.find(row => row.id === line.itemId)
    if (!Number.isInteger(line.acceptedQuantity) || !Number.isInteger(line.rejectedQuantity)
        || line.acceptedQuantity < 0 || line.rejectedQuantity < 0
        || line.acceptedQuantity + line.rejectedQuantity > item.quantity - item.receivedQuantity)
      return ElMessage.error('本次送验数量应在尚未验收合格数量范围内')
  }
  if (lines.some(line => line.rejectedQuantity > 0) && !note.value.trim()) return ElMessage.error('请填写拒收原因')
  const payload = { note: note.value, lines }
  const retryKey = JSON.stringify({ purchaseId: props.purchase.id, ...payload })
  const requestId = pending.get(retryKey) || crypto.randomUUID()
  pending.set(retryKey, requestId)
  loading.value = true
  emit('busyChange', true)
  try {
    await http.post(`/api/v1/order/maintenance/admin/purchases/${props.purchase.id}/receipts`, { ...payload, requestId })
    pending.delete(retryKey)
    quantities.value = props.items.map(item => ({ itemId: item.id, acceptedQuantity: 0, rejectedQuantity: 0 }))
    note.value = ''
    ElMessage.success('本批次验收已登记')
    emit('saved')
  } catch (error: any) { ElMessage.error(error.message || '本批次验收失败') }
  finally { loading.value = false; emit('busyChange', false) }
}
</script>

<template>
  <section class="receipt-section">
    <el-form v-if="['OPEN', 'PARTIAL'].includes(purchase.status)" label-width="100px">
      <p>合格材料按采购单价入库，拒收材料补送后可再次验收。全部采购数量验收合格后生成整单付款账期。</p>
      <el-table :data="items" aria-label="本批次验收明细">
        <el-table-column prop="materialName" label="材料" />
        <el-table-column prop="quantity" label="采购数量" />
        <el-table-column prop="receivedQuantity" label="累计合格" />
        <el-table-column prop="rejectedQuantity" label="累计拒收" />
        <el-table-column label="本次合格" min-width="160"><template #default="{ row, $index }">
          <el-input-number v-model="quantities[$index].acceptedQuantity" :aria-label="`${row.materialName}本次合格`"
            :min="0" :max="row.quantity - row.receivedQuantity" :precision="0" :disabled="loading" />
        </template></el-table-column>
        <el-table-column label="本次拒收" min-width="160"><template #default="{ row, $index }">
          <el-input-number v-model="quantities[$index].rejectedQuantity" :aria-label="`${row.materialName}本次拒收`"
            :min="0" :max="row.quantity - row.receivedQuantity" :precision="0" :disabled="loading" />
        </template></el-table-column>
      </el-table>
      <el-form-item label="验收说明"><el-input v-model="note" type="textarea" maxlength="500" :disabled="loading" /></el-form-item>
      <el-form-item><el-button type="primary" :disabled="loading" @click="save">提交本批次验收</el-button></el-form-item>
    </el-form>
    <template v-if="receiptLines.length">
      <h3>到货验收记录</h3>
      <el-table :data="receiptLines" aria-label="到货验收记录">
        <el-table-column prop="receiptId" label="批次编号" />
        <el-table-column label="材料"><template #default="{ row }">{{ material(row.itemId) }}</template></el-table-column>
        <el-table-column prop="acceptedQuantity" label="合格数量" />
        <el-table-column prop="rejectedQuantity" label="拒收数量" />
        <el-table-column label="验收人"><template #default="{ row }">{{ receipt(row.receiptId)?.receiverId }}</template></el-table-column>
        <el-table-column label="验收时间"><template #default="{ row }">{{ receipt(row.receiptId)?.createTime }}</template></el-table-column>
        <el-table-column label="验收说明"><template #default="{ row }">{{ receipt(row.receiptId)?.note }}</template></el-table-column>
      </el-table>
    </template>
  </section>
</template>

<style scoped>
.receipt-section { margin-top: 16px; }
.el-form-item { margin-top: 16px; }
</style>
