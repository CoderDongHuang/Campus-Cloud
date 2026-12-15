<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'

const router = useRouter()
const wallet = ref<any>({})
const withdrawals = ref<any[]>([])
const accounts = ref<any[]>([])
const accountId = ref('')
const amount = ref('')
const remark = ref('')
const busy = ref(false)
const loading = ref(false)
const error = ref('')
let generation = 0
const methods: Record<string, string> = { BANK: '银行卡', ALIPAY: '支付宝', WECHAT: '微信' }
const statuses: Record<string, string> = {
  PENDING: '待校方审核', APPROVED: '审核通过，待出款', PAID: '已出款', REJECTED: '已驳回', FAILED: '出款失败',
}
const requestKey = 'campus-withdraw-' + localStorage.getItem('userId')
const pending = ref<{ amount: string; accountId: string; requestId: string; remark?: string } | null>(null)
try {
  pending.value = JSON.parse(sessionStorage.getItem(requestKey) || 'null')
} catch {
  sessionStorage.removeItem(requestKey)
}
if (pending.value) {
  amount.value = pending.value.amount
  accountId.value = pending.value.accountId
  remark.value = pending.value.remark || ''
}
const money = (value: any) => Number(value || 0).toFixed(2)
function withdrawAll() {
  if (pending.value || busy.value || loading.value || error.value) return
  amount.value = money(wallet.value.availableAmount)
}
async function load() {
  const current = ++generation
  loading.value = true
  error.value = ''
  try {
    const [balance, history, bound] = await Promise.all([
      http.get('/settlement/wallet'),
      http.get('/settlement/withdrawals'),
      http.get('/settlement/payout-accounts'),
    ])
    if (current !== generation) return
    wallet.value = balance.data.data || {}
    withdrawals.value = history.data.data || []
    accounts.value = bound.data.data || []
    if (!accountId.value && accounts.value.length) accountId.value = String(accounts.value[0].id)
  } catch (failure: any) {
    if (current === generation) error.value = failure.message || '收入加载失败'
  } finally {
    if (current === generation) loading.value = false
  }
}
async function withdraw() {
  if (busy.value || loading.value || error.value) return
  if (!accountId.value) return showFailToast('请先到我的界面绑定收款账户')
  if (!/^\d{1,8}(\.\d{1,2})?$/.test(amount.value) || Number(amount.value) <= 0) {
    return showFailToast('请输入大于 0 且最多两位小数的提现金额')
  }
  if (!pending.value && Number(amount.value) > Number(wallet.value.availableAmount || 0)) {
    return showFailToast('提现金额超过可提现余额')
  }
  busy.value = true
  try {
    await showConfirmDialog({
      title: '确认申请提现', message: '申请提现 ¥' + money(amount.value) + '，提交后冻结相应余额并交由本校管理员审核。',
      confirmButtonText: '提交申请', cancelButtonText: '取消',
    })
    if (!pending.value) {
      pending.value = { amount: amount.value, accountId: accountId.value, remark: remark.value.trim(), requestId: crypto.randomUUID() }
      sessionStorage.setItem(requestKey, JSON.stringify(pending.value))
    }
    await http.post('/settlement/withdraw', pending.value)
    pending.value = null
    sessionStorage.removeItem(requestKey)
    amount.value = ''
    remark.value = ''
    showSuccessToast('提现申请已提交')
    await load()
  } catch (failure: any) {
    if (failure === 'cancel' || failure === 'close') return
    if (failure.response?.data?.code) {
      pending.value = null
      sessionStorage.removeItem(requestKey)
    }
    showFailToast(failure.message || '提交失败，请重试')
  } finally {
    busy.value = false
  }
}
onMounted(load)
</script>

<template>
  <div class="page">
    <van-nav-bar title="收入与提现" left-arrow @click-left="router.push('/worker')" right-text="刷新" @click-right="load" />
    <div v-if="error" class="error" role="alert">{{ error }}<van-button size="small" @click="load">重新加载</van-button></div>
    <van-loading v-if="loading" class="loading" />
    <section class="wallet-card">
      <span>可提现余额</span><strong>¥{{ money(wallet.availableAmount) }}</strong>
      <div class="balances"><span>待结算 ¥{{ money(wallet.pendingAmount) }}</span><span>提现冻结 ¥{{ money(wallet.frozenAmount) }}</span></div>
    </section>
    <van-cell-group inset>
      <van-cell title="历史收入流水" label="按日、周、月、年查看到账收入" is-link to="/worker/income/bills" />
    </van-cell-group>
    <van-cell-group inset title="提现账户">
      <van-radio-group v-model="accountId" :disabled="!!pending || busy">
        <van-cell v-for="account in accounts" :key="account.id" :title="methods[account.method] + ' · ' + account.account"
          :label="[account.recipientName, account.bankName].filter(Boolean).join(' · ')" clickable
          @click="!pending && !busy && (accountId = String(account.id))">
          <template #right-icon><van-radio :name="String(account.id)" /></template>
        </van-cell>
      </van-radio-group>
      <van-cell v-if="!accounts.length" title="暂无收款账户" label="前往我的界面绑定收款信息" is-link to="/worker/profile" />
    </van-cell-group>
    <section class="apply">
      <h2>申请提现</h2>
      <van-field v-model="amount" type="number" label="提现金额" placeholder="最多两位小数" :disabled="!!pending || busy">
        <template #button><van-button size="small" type="primary" plain :disabled="!!pending || busy || loading || !!error || Number(wallet.availableAmount || 0) <= 0" @click="withdrawAll">全部提现</van-button></template>
      </van-field>
      <van-field v-model="remark" label="提现备注" type="textarea" rows="2" maxlength="200" show-word-limit placeholder="选填，可填写本次提现说明" :disabled="!!pending || busy" />
      <p>申请交由本校管理员审核，审核通过后等待出款。</p>
      <van-button block round type="primary" :loading="busy" :disabled="loading || !!error" @click="withdraw">{{ pending ? '重试上次申请' : '提交提现申请' }}</van-button>
    </section>
    <van-cell-group inset title="提现记录">
      <van-cell v-if="!withdrawals.length" title="暂无提现记录" />
      <van-cell v-for="item in withdrawals" :key="item.id" :title="'¥' + money(item.amount) + ' · ' + (methods[item.payoutMethod] || '收款账户')"
        :value="statuses[item.status] || item.status" :label="[item.recipientAccount, formatDateTime(item.applyTime), item.applyRemark ? '提现备注 ' + item.applyRemark : '', item.auditRemark ? '审核说明 ' + item.auditRemark : ''].filter(Boolean).join(' · ')" />
    </van-cell-group>
  </div>
</template>

<style scoped>
.page { max-width:760px; margin:auto; padding-bottom:40px; }
.wallet-card { margin:16px; padding:24px; background:linear-gradient(125deg,#245e53,#388a71); border-radius:16px; color:#fff; }
.wallet-card>span { font-size:13px; opacity:.8; }.wallet-card strong { display:block; font-size:36px; margin:12px 0 20px; }
.balances { display:flex; flex-wrap:wrap; gap:12px 20px; font-size:12px; }
.apply { margin:22px 16px; padding:20px; background:#fff; border-radius:16px; }
h2 { font-size:17px; margin:0 0 12px; }p { font-size:12px; color:#718189; line-height:1.8; }
.error { margin:16px; color:#a84632; }.loading { padding:16px; text-align:center; }
</style>
