<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
import { showConfirmDialog, showSuccessToast, showFailToast } from 'vant'

const router = useRouter()
const wallet = ref<any>({})
const incomeList = ref<any[]>([])
const withdrawals = ref<any[]>([])
const tips = ref<any[]>([])
const accounts = ref<any[]>([])
const accountId = ref('')
const amount = ref('')
const busy = ref(false)
const saving = ref(false)
const loading = ref(false)
const error = ref('')
const editing = ref(false)
const form = ref({ method:'BANK', recipientName:'', account:'', bankName:'' })
const methods:Record<string,string> = { BANK:'银行卡', ALIPAY:'支付宝', WECHAT:'微信' }
const statuses:Record<string,string> = { PENDING:'待校方审核', APPROVED:'审核通过，待出款', PAID:'已出款', REJECTED:'已驳回', FAILED:'出款失败' }
const requestKey = `campus-withdraw-${localStorage.getItem('userId')}`
const pending = ref<{ amount:string; accountId:string; requestId:string } | null>(null)
try { pending.value = JSON.parse(sessionStorage.getItem(requestKey) || 'null') } catch { sessionStorage.removeItem(requestKey) }
if (pending.value) { amount.value = pending.value.amount; accountId.value = pending.value.accountId }
const money = (value:any) => Number(value || 0).toFixed(2)
async function load() {
  loading.value = true
  error.value = ''
  try {
    const [balance, income, history, bound, received] = await Promise.all([
      http.get('/settlement/wallet'), http.get('/settlement/orders'), http.get('/settlement/withdrawals'),
      http.get('/settlement/payout-accounts'), http.get('/payment/worker/tips'),
    ])
    wallet.value = balance.data.data || {}
    incomeList.value = income.data.data || []
    withdrawals.value = history.data.data || []
    accounts.value = bound.data.data || []
    tips.value = received.data.data || []
    if (!accountId.value && accounts.value.length) accountId.value = String(accounts.value[0].id)
  } catch (failure:any) { error.value = failure.message || '收入加载失败' }
  finally { loading.value = false }
}
function editAccount(method:string) {
  const existing = accounts.value.find(item => item.method === method)
  form.value = { method, recipientName:existing?.recipientName || '', account:'', bankName:existing?.bankName || '' }
  editing.value = true
}
async function bind() {
  if (saving.value) return
  if (!form.value.recipientName.trim() || !form.value.account.trim()) return showFailToast('请填写收款人姓名和完整账号')
  if (form.value.method === 'BANK' && !form.value.bankName.trim()) return showFailToast('请填写开户银行')
  saving.value = true
  try {
    await http.put('/settlement/payout-accounts', form.value)
    editing.value = false
    showSuccessToast('收款信息已保存')
    await load()
    accountId.value = String(accounts.value.find(item => item.method === form.value.method)?.id || accountId.value)
  } catch (failure:any) { showFailToast(failure.message || '收款信息保存失败') }
  finally { saving.value = false }
}
async function withdraw() {
  if (busy.value || loading.value || error.value) return
  if (!accountId.value) return showFailToast('请先绑定并选择收款账户')
  if (!/^\d{1,8}(\.\d{1,2})?$/.test(amount.value) || Number(amount.value) <= 0) return showFailToast('请输入大于 0 且最多两位小数的提现金额')
  if (!pending.value && Number(amount.value) > Number(wallet.value.availableAmount || 0)) return showFailToast('提现金额超过可提现余额')
  busy.value = true
  try {
    await showConfirmDialog({ title:'确认申请提现', message:`申请提现 ¥${money(amount.value)}，提交后将冻结相应余额并交由本校管理员审核。`, confirmButtonText:'提交申请', cancelButtonText:'取消' })
    if (!pending.value) {
      pending.value = { amount:amount.value, accountId:accountId.value, requestId:crypto.randomUUID() }
      sessionStorage.setItem(requestKey, JSON.stringify(pending.value))
    }
    await http.post('/settlement/withdraw', pending.value)
    pending.value = null
    sessionStorage.removeItem(requestKey)
    amount.value = ''
    showSuccessToast('提现申请已提交')
    await load()
  } catch (failure:any) {
    if (failure === 'cancel' || failure === 'close') return
    if (failure.response?.data?.code) { pending.value = null; sessionStorage.removeItem(requestKey) }
    showFailToast(failure.message || '提交失败，请重试')
  } finally { busy.value = false }
}
onMounted(load)
</script>

<template>
  <div class="page">
    <van-nav-bar title="收入与提现" left-arrow @click-left="router.push('/worker/profile')" right-text="刷新" @click-right="load" />
    <div v-if="error" class="error" role="alert">{{ error }}<van-button size="small" @click="load">重新加载</van-button></div>
    <van-loading v-if="loading" class="loading" />
    <section class="wallet-card"><span>可提现余额</span><strong>¥{{ money(wallet.availableAmount) }}</strong><div class="balances"><span>待结算 ¥{{ money(wallet.pendingAmount) }}</span><span>提现冻结 ¥{{ money(wallet.frozenAmount) }}</span><span>累计收入 ¥{{ money(wallet.totalEarned) }}</span></div></section>
    <van-cell-group inset title="收款账户">
      <van-radio-group v-model="accountId" :disabled="!!pending || busy"><van-cell v-for="account in accounts" :key="account.id" :title="methods[account.method] + ' · ' + account.account" :label="[account.recipientName,account.bankName].filter(Boolean).join(' · ')" clickable @click="!pending && !busy && (accountId=String(account.id))"><template #right-icon><van-radio :name="String(account.id)" /></template></van-cell></van-radio-group>
      <van-cell v-for="(name,method) in methods" :key="method" :title="(accounts.some(item => item.method === method) ? '修改' : '绑定') + name" is-link @click="editAccount(String(method))" />
    </van-cell-group>
    <section class="apply"><h2>申请提现</h2><van-field v-model="amount" type="number" label="提现金额" placeholder="最多两位小数" :disabled="!!pending || busy" /><p>申请交由本校管理员审核。审核通过后等待出款，到账进度以提现记录为准。</p><van-button block round type="primary" :loading="busy" :disabled="loading || !!error" @click="withdraw">{{ pending ? '重试上次申请' : '提交提现申请' }}</van-button></section>
    <van-cell-group inset title="提现记录"><van-cell v-if="!withdrawals.length" title="暂无提现记录" /><van-cell v-for="item in withdrawals" :key="item.id" :title="'¥' + money(item.amount) + ' · ' + (methods[item.payoutMethod] || '收款账户')" :value="statuses[item.status] || item.status" :label="[item.recipientAccount,formatDateTime(item.applyTime),item.auditRemark].filter(Boolean).join(' · ')" /></van-cell-group>
    <van-cell-group inset title="学生打赏"><van-cell v-if="!tips.length" title="暂无打赏收入" /><van-cell v-for="tip in tips" :key="tip.payOrderNo" :title="tip.relatedOrderNo" :value="'+¥' + money(tip.amount)" :label="formatDateTime(tip.payTime)" is-link :to="'/worker/orders/' + tip.relatedOrderNo" /></van-cell-group>
    <van-cell-group inset title="服务收入"><van-cell v-if="!incomeList.length" title="暂无服务收入" /><van-cell v-for="item in incomeList" :key="item.id" :title="item.orderNo" :value="'¥' + money(item.workerAmount)" :label="(item.status === 'SETTLED' ? '已结算' : '待结算') + ' · ' + formatDateTime(item.createTime)" /></van-cell-group>
    <van-popup v-model:show="editing" round position="bottom" closeable :close-on-click-overlay="!saving"><div class="account-form"><h2>绑定{{ methods[form.method] }}</h2><van-field v-model="form.recipientName" label="收款人姓名" maxlength="50" placeholder="本人真实姓名" /><van-field v-if="form.method === 'BANK'" v-model="form.bankName" label="开户银行" maxlength="100" placeholder="银行名称及支行" /><van-field v-model="form.account" :label="form.method === 'BANK' ? '银行卡号' : form.method === 'WECHAT' ? '微信号' : '支付宝账号'" maxlength="100" :placeholder="form.method === 'ALIPAY' ? '手机号或邮箱' : '填写完整账号'" /><p>{{ form.method === 'WECHAT' ? '请填写本人微信号，供校方核对收款身份。' : '请核对本人收款信息，提现申请会保存提交时的账户信息。' }}</p><van-button block type="primary" :loading="saving" @click="bind">保存收款信息</van-button></div></van-popup>
  </div>
</template>

<style scoped>
.page{max-width:760px;margin:auto;padding-bottom:50px}.wallet-card{margin:16px;padding:24px;background:linear-gradient(125deg,#245e53,#388a71);border-radius:16px;color:#fff}.wallet-card>span{font-size:13px;opacity:.8}.wallet-card strong{display:block;font-size:36px;margin:12px 0 20px}.balances{display:flex;flex-wrap:wrap;gap:12px 20px;font-size:12px}.apply{margin:22px 16px;padding:20px;background:#fff;border-radius:16px}h2{font-size:17px;margin:0 0 16px}p{font-size:12px;color:#718189;line-height:1.8}.account-form{padding:26px 16px calc(24px + env(safe-area-inset-bottom))}.account-form .van-button{margin-top:20px}.error{margin:16px;color:#a84632;display:flex;align-items:center;justify-content:space-between}.loading{padding:16px;text-align:center}
</style>
