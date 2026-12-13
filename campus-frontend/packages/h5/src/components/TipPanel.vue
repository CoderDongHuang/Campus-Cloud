<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'

const props = defineProps<{ orderId:string|number; workerName?:string }>()
const amount = ref('5')
const tips = ref<any[]>([])
const busy = ref(false)
const error = ref('')
const storageKey = `campus-tip-${localStorage.getItem('userId')}-${props.orderId}`
const pending = ref<{ amount:string; requestId:string } | null>(null)
try { pending.value = JSON.parse(sessionStorage.getItem(storageKey) || 'null') } catch { sessionStorage.removeItem(storageKey) }
if (pending.value) amount.value = pending.value.amount
const statuses:Record<string,string> = { PAYING:'待支付', PAY_SUCCESS:'已支付', CLOSED:'已关闭', PAY_FAILED:'支付失败' }
async function load() {
  try { tips.value = (await http.get('/payment/tips', { params:{ orderId:props.orderId } })).data.data || []; error.value = '' }
  catch (failure:any) { error.value = failure.message || '打赏记录加载失败' }
}
async function checkout(payment:any) {
  if (payment.status === 'PAY_SUCCESS') { showSuccessToast('打赏成功，感谢你的认可'); return }
  const launch = (await http.get(`/payment/orders/${payment.orderNo}/launch`)).data.data
  if (launch.checkoutUrl) {
    if (new URL(launch.checkoutUrl).protocol !== 'https:') throw new Error('支付地址无效')
    window.location.assign(launch.checkoutUrl)
  } else showSuccessToast('支付已发起，请刷新查看支付结果')
}
async function send() {
  if (busy.value) return
  const value = pending.value?.amount || amount.value
  if (!/^\d{1,8}(\.\d{1,2})?$/.test(value) || Number(value) <= 0) return showFailToast('请输入大于 0 且最多两位小数的金额')
  busy.value = true
  try {
    await showConfirmDialog({ title:'感谢师傅', message:`自愿打赏 ¥${Number(value).toFixed(2)}，金额将全额计入师傅收入。`, confirmButtonText:'确认打赏', cancelButtonText:'取消' })
    if (!pending.value) {
      pending.value = { amount:value, requestId:crypto.randomUUID() }
      sessionStorage.setItem(storageKey, JSON.stringify(pending.value))
    }
    const payment = (await http.post('/payment/tips', { orderId:props.orderId, ...pending.value })).data.data
    pending.value = null
    sessionStorage.removeItem(storageKey)
    await load()
    await checkout(payment)
  } catch (failure:any) {
    if (failure === 'cancel' || failure === 'close') return
    if (failure.response?.data?.code) { pending.value = null; sessionStorage.removeItem(storageKey) }
    showFailToast(failure.message || '打赏未完成，请重试')
  }
  finally { busy.value = false }
}
async function continuePayment(payment:any) {
  if (busy.value) return
  busy.value = true
  try { await checkout((await http.get('/payment/orders/' + payment.orderNo)).data.data); await load() }
  catch (failure:any) { showFailToast(failure.message || '支付结果查询失败') }
  finally { busy.value = false }
}
onMounted(load)
</script>

<template>
  <section class="tip-panel" aria-label="感谢师傅">
    <h2>感谢{{ workerName || '师傅' }}</h2><p>服务满意可以自愿打赏，支持多次赠送。</p>
    <div class="amounts"><button v-for="value in [2,5,10,20]" :key="value" :class="{selected:amount === String(value)}" :disabled="busy || !!pending" @click="amount=String(value)">¥{{ value }}</button></div>
    <van-field v-model="amount" label="打赏金额" type="number" placeholder="自定义金额" :disabled="busy || !!pending"><template #right-icon>元</template></van-field>
    <van-button block type="primary" :loading="busy" @click="send">{{ pending ? '继续上次打赏' : '确认打赏' }}</van-button>
    <p v-if="error" role="alert">{{ error }}</p>
    <header><h3>打赏记录</h3><van-button size="small" :disabled="busy" @click="load">刷新</van-button></header>
    <p v-if="!tips.length && !error">暂无打赏记录</p>
    <van-cell v-for="tip in tips" :key="tip.payOrderNo" :title="'¥' + Number(tip.amount).toFixed(2)" :label="formatDateTime(tip.payTime || tip.createTime)" :value="statuses[tip.status] || tip.status" :is-link="tip.status === 'PAYING'" @click="tip.status === 'PAYING' && continuePayment(tip)" />
  </section>
</template>

<style scoped>
.tip-panel{margin:20px 16px;padding:20px;background:#fff;border-radius:16px}h2{font-size:17px;margin:0}p{font-size:13px;color:#718189;line-height:1.6}.amounts{display:flex;gap:10px;margin:18px 0}.amounts button{flex:1;border:1px solid #dce6e2;background:#fff;border-radius:10px;padding:14px 0;color:#316d59;font-size:18px}.amounts button.selected{background:#e6f3ee;border-color:#308867}.van-button--block{margin-top:16px}header{display:flex;align-items:center;justify-content:space-between;margin-top:20px}h3{font-size:14px}
</style>
