<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage } from 'element-plus'

const withdraws = ref<any[]>([])
const issues = ref<any[]>([])
async function reconcile() {
  try {
    await http.post('/settlement/admin/reconciliation')
    const response = await http.get('/settlement/admin/reconciliation')
    issues.value = response.data.data || []
    ElMessage.success('对账结果已更新')
  } catch (error: any) { ElMessage.error(error.message || '对账失败') }
}
async function fetch() {
  try { const res = await http.get('/api/v1/settlement/admin/withdraws'); withdraws.value = res.data.data || [] } catch {}
}
async function approve(id: string) {
  await http.put(`/api/v1/settlement/admin/withdraws/${id}/approve`)
  ElMessage.success('提现审核通过')
  fetch()
}
async function reject(id: string) {
  try { await http.put(`/settlement/admin/withdraws/${id}/reject`, { reason: '审核驳回' }); ElMessage.success('已驳回并解冻'); await fetch() }
  catch (error: any) { ElMessage.error(error.message || '驳回失败') }
}
onMounted(fetch)
</script>
<template>
  <div><div class="ph"><h2>结算管理</h2></div>
    <el-card header="提现审核">
      <el-table :data="withdraws">
        <el-table-column prop="withdrawNo" label="提现单号" width="200"/>
        <el-table-column prop="userId" label="师傅ID" width="100"/>
        <el-table-column prop="amount" label="金额(¥)"/>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{row}"><el-tag :type="row.status==='APPROVED'?'success':'warning'" size="small">{{row.status}}</el-tag></template>
        </el-table-column>
        <el-table-column prop="applyTime" label="申请时间" width="180"/>
        <el-table-column label="操作" width="180">
          <template #default="{row}">
            <el-button v-if="['PENDING','FAILED'].includes(row.status)" size="small" type="success" @click="approve(row.id)">模拟打款</el-button><el-button v-if="row.status === 'PENDING'" size="small" @click="reject(row.id)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <el-card header="支付与分账对账" style="margin-top:16px">
      <el-button @click="reconcile">执行对账</el-button>
      <el-table :data="issues"><el-table-column prop="order_no" label="订单号" /><el-table-column prop="status" label="处理状态" /><el-table-column prop="detail" label="差异说明" /><el-table-column prop="checked_at" label="检查时间" /></el-table>
    </el-card>
  </div>
</template>
<style scoped>.ph{margin-bottom:20px}.ph h2{margin:0;font-size:20px}</style>
