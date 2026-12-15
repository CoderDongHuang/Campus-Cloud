<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatDateTime } from '@shared/utils/date'

const withdraws = ref<any[]>([])
const issues = ref<any[]>([])
const tips = ref<any[]>([])
const busy = ref('')
const methods:Record<string,string> = { BANK:'银行卡', ALIPAY:'支付宝', WECHAT:'微信' }
const statuses:Record<string,string> = { PENDING:'待审核', APPROVED:'审核通过，待出款', PAID:'已出款', REJECTED:'已驳回', FAILED:'出款失败' }
async function reconcile() {
  try {
    await http.post('/settlement/admin/reconciliation')
    const response = await http.get('/settlement/admin/reconciliation')
    issues.value = response.data.data || []
    ElMessage.success('对账结果已更新')
  } catch (error: any) { ElMessage.error(error.message || '对账失败') }
}
async function fetch() {
  try { const res = await http.get('/api/v1/settlement/admin/withdraws'); withdraws.value = res.data.data || [] }
  catch (error:any) { ElMessage.error(error.message || '提现申请加载失败') }
}
async function loadTips() {
  try { tips.value = (await http.get('/payment/admin/tips')).data.data || [] }
  catch (error:any) { ElMessage.error(error.message || '打赏明细加载失败') }
}
async function approve(id: string) {
  if (busy.value) return
  busy.value = id
  try {
    await ElMessageBox.confirm('确认通过此笔提现申请？审核通过后等待出款。', '提现审核', { confirmButtonText:'审核通过', cancelButtonText:'取消' })
    await http.put(`/api/v1/settlement/admin/withdraws/${id}/approve`)
    ElMessage.success('提现审核已处理，请查看最新状态')
    await fetch()
  } catch (error:any) { if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '审核失败') }
  finally { busy.value = '' }
}
async function reject(id: string) {
  if (busy.value) return
  busy.value = id
  try {
    const { value } = await ElMessageBox.prompt('请填写驳回原因，师傅可查看处理说明。', '驳回提现', { inputValidator:(value:string) => !!value?.trim() && value.length <= 500 || '请填写 1～500 字的原因', confirmButtonText:'确认驳回', cancelButtonText:'取消' })
    await http.put(`/settlement/admin/withdraws/${id}/reject`, { reason:value.trim() })
    ElMessage.success('已驳回并解冻')
    await fetch()
  } catch (error:any) { if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '驳回失败') }
  finally { busy.value = '' }
}
onMounted(() => { fetch(); loadTips() })
</script>
<template>
  <div><div class="ph"><h2>结算管理</h2></div>
    <el-card header="提现审核">
      <el-table :data="withdraws">
        <el-table-column prop="withdrawNo" label="提现单号" width="200"/>
        <el-table-column prop="userId" label="师傅编号" min-width="180"/>
        <el-table-column prop="amount" label="金额(¥)"/>
        <el-table-column label="收款方式" width="100"><template #default="{row}">{{ methods[row.payoutMethod] || row.channel }}</template></el-table-column>
        <el-table-column prop="recipientName" label="收款人" width="100" />
        <el-table-column prop="recipientAccount" label="收款账号" width="140" />
        <el-table-column prop="bankName" label="开户银行" width="160" />
        <el-table-column prop="applyRemark" label="提现备注" min-width="180" show-overflow-tooltip />
        <el-table-column prop="auditRemark" label="审核说明" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="180">
          <template #default="{row}"><el-tag :type="row.status==='APPROVED'?'success':'warning'" size="small">{{ statuses[row.status] || row.status }}</el-tag></template>
        </el-table-column>
        <el-table-column label="申请时间" width="180"><template #default="{row}">{{ formatDateTime(row.applyTime) }}</template></el-table-column>
        <el-table-column label="操作" width="180">
          <template #default="{row}">
            <el-button v-if="['PENDING','FAILED'].includes(row.status)" size="small" type="success" :disabled="!!busy" @click="approve(row.id)">审核通过</el-button><el-button v-if="['PENDING','APPROVED','FAILED'].includes(row.status)" size="small" :disabled="!!busy" @click="reject(row.id)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <el-card header="支付与分账对账" style="margin-top:16px">
      <el-button @click="reconcile">执行对账</el-button>
      <el-table :data="issues"><el-table-column prop="order_no" label="订单号" /><el-table-column prop="status" label="处理状态" /><el-table-column prop="detail" label="差异说明" /><el-table-column label="检查时间"><template #default="{row}">{{ formatDateTime(row.checked_at) }}</template></el-table-column></el-table>
    </el-card>
    <el-card header="学生打赏明细" style="margin-top:16px">
      <el-button @click="loadTips">刷新打赏明细</el-button>
      <el-table :data="tips">
        <el-table-column prop="relatedOrderNo" label="服务订单号" min-width="210" />
        <el-table-column prop="payOrderNo" label="支付单号" min-width="210" />
        <el-table-column prop="userId" label="学生编号" min-width="180" />
        <el-table-column prop="workerId" label="师傅编号" min-width="180" />
        <el-table-column prop="amount" label="打赏金额（元）" width="130" />
        <el-table-column label="支付状态" width="100"><template #default="{row}">{{ ({PAY_SUCCESS:'已支付',PAYING:'待支付',PAY_FAILED:'支付失败',CLOSED:'已关闭'} as Record<string,string>)[row.status] || row.status }}</template></el-table-column>
        <el-table-column label="支付时间" width="170"><template #default="{row}">{{ formatDateTime(row.payTime) }}</template></el-table-column>
      </el-table>
    </el-card>
  </div>
</template>
<style scoped>.ph{margin-bottom:20px}.ph h2{margin:0;font-size:20px}</style>
