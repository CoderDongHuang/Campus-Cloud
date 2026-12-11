<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
import { showSuccessToast, showFailToast } from 'vant'
const wallet = ref<any>({})
const incomeList = ref<any[]>([])
const withdrawals = ref<any[]>([])
const amount = ref('')
const busy = ref(false)
async function load() {
  const [balance, income, history] = await Promise.all([http.get('/settlement/wallet'), http.get('/settlement/orders'), http.get('/settlement/withdrawals')])
  wallet.value = balance.data.data || {}; incomeList.value = income.data.data || []; withdrawals.value = history.data.data || []
}
async function withdraw() {
  if (busy.value) return
  if (!/^\d+(\.\d{1,2})?$/.test(amount.value) || Number(amount.value) <= 0) { showFailToast('请输入有效提现金额'); return }
  busy.value = true
  try { await http.post('/settlement/withdraw', { amount: amount.value }); showSuccessToast('模拟提现申请已提交'); amount.value = ''; await load() }
  catch (error: any) { showFailToast(error.message || '提现失败') }
  finally { busy.value = false }
}
onMounted(() => load().catch((error) => showFailToast(error.message || '收入加载失败')))
</script>
<template>
  <div class="page"><van-nav-bar title="我的收入"/>
    <div class="wallet-card"><div class="w-label">可提现余额</div><div class="w-amount">¥{{wallet.availableAmount || 0}}</div><div class="w-row"><span>待结算 ¥{{wallet.pendingAmount || 0}}</span><span>累计 ¥{{wallet.totalEarned || 0}}</span></div>
      <van-field v-model="amount" type="number" label="提现金额" placeholder="最多两位小数" /><van-button round block type="primary" :loading="busy" style="margin-top:12px" @click="withdraw">申请提现</van-button>
    </div>
    <van-cell-group inset title="提现记录"><van-cell v-for="item in withdrawals" :key="item.id" :title="item.withdrawNo" :value="item.status" :label="`模拟渠道 · ¥${item.amount}`" /></van-cell-group>
    <van-cell-group inset title="收入明细"><van-cell v-for="item in incomeList" :key="item.id" :title="item.orderNo" :value="'¥'+item.workerAmount" :label="formatDateTime(item.createTime)"/></van-cell-group>
  </div>
</template>
<style scoped>.page{padding-bottom:50px}.wallet-card{margin:16px;padding:24px;background:linear-gradient(135deg,#2E7D32,#43A047);border-radius:16px;color:#fff}.w-label{font-size:13px;opacity:0.8}.w-amount{font-size:36px;font-weight:700;margin:4px 0}.w-row{display:flex;gap:24px;font-size:12px;opacity:0.7}</style>
