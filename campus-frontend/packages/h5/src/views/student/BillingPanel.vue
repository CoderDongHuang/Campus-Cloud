<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
const router = useRouter()
function dateText(date:Date) { return [date.getFullYear(),String(date.getMonth()+1).padStart(2,'0'),String(date.getDate()).padStart(2,'0')].join('-') }
const today = dateText(new Date())
const mode = ref('month')
const anchor = ref(today)
const month = ref(today.slice(0,7))
const year = ref(new Date().getFullYear())
const from = ref(today.slice(0,7)+'-01')
const to = ref(today)
const direction = ref('ALL')
const summary = ref<any>({expense:0,refund:0,netExpense:0,total:0})
const entries = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
const error = ref('')
let generation = 0
const range = computed(() => {
  let start:Date
  let end:Date
  if (mode.value === 'custom') return {from:from.value,to:to.value}
  if (mode.value === 'year') { start = new Date(Number(year.value),0,1); end = new Date(Number(year.value),11,31) }
  else if (mode.value === 'month') {
    const parts = month.value.split('-').map(Number)
    start = new Date(parts[0],parts[1]-1,1); end = new Date(parts[0],parts[1],0)
  } else {
    start = new Date(anchor.value+'T00:00:00')
    if (mode.value === 'week') start.setDate(start.getDate()-(start.getDay()+6)%7)
    end = new Date(start)
    if (mode.value === 'week') end.setDate(end.getDate()+6)
  }
  return {from:dateText(start),to:dateText(end)}
})
function money(value:any) { return Number(value || 0).toFixed(2) }
function day(value:string) { return String(value).slice(0,10) }
async function load(reset=true) {
  const period = range.value
  if (!/^\d{4}-\d{2}-\d{2}$/.test(period.from) || !/^\d{4}-\d{2}-\d{2}$/.test(period.to) || period.from > period.to) {
    error.value = '请选择有效日期，结束日期应晚于或等于开始日期'; return
  }
  const current = ++generation
  loading.value = true
  if (reset) { entries.value = []; page.value = 1 }
  try {
    const data = (await http.get('/payment/bills', {params:{...period,direction:direction.value,page:page.value,size:30}})).data.data
    if (current !== generation) return
    summary.value = data
    entries.value.push(...data.entries)
    page.value++
    error.value = ''
  } catch (failure:any) { if (current === generation) { error.value = failure.message || '账单加载失败'; showFailToast(error.value) } }
  finally { if (current === generation) loading.value = false }
}
watch([range,direction],() => load(),{immediate:true})
</script>
<template>
  <section class="billing">
    <div class="periods" aria-label="账单统计周期"><button v-for="item in [{value:'day',label:'日'},{value:'week',label:'周'},{value:'month',label:'月'},{value:'year',label:'年'},{value:'custom',label:'自选'}]" :key="item.value" :class="{active:mode === item.value}" @click="mode=item.value">{{ item.label }}</button></div>
    <div class="date-controls">
      <label v-if="mode === 'month'">选择月份<input v-model="month" type="month" aria-label="选择月份" /></label>
      <label v-else-if="mode === 'year'">选择年份<input v-model="year" type="number" min="1900" max="9998" aria-label="选择年份" /></label>
      <label v-else-if="mode !== 'custom'">{{ mode === 'week' ? '选择所在周的日期' : '选择日期' }}<input v-model="anchor" type="date" aria-label="选择日期" /></label>
      <template v-else><label>开始日期<input v-model="from" type="date" aria-label="开始日期" /></label><label>结束日期<input v-model="to" type="date" aria-label="结束日期" /></label></template>
    </div>
    <div class="summary"><p>{{ range.from }} 至 {{ range.to }}</p><span>净支出（元）</span><strong>{{ money(summary.netExpense) }}</strong><div class="totals"><div><small>支付支出</small><b>¥{{ money(summary.expense) }}</b></div><div><small>退款收入</small><b>¥{{ money(summary.refund) }}</b></div></div></div>
    <p class="basis">支出按实际支付时间统计，退款按退款成功时间统计。</p>
    <van-field label="明细类型"><template #input><select v-model="direction" aria-label="明细类型"><option value="ALL">全部明细</option><option value="EXPENSE">支付支出</option><option value="REFUND">退款收入</option></select></template></van-field>
    <p v-if="error" class="error">{{ error }} <button @click="load()">重试</button></p>
    <template v-for="(entry,index) in entries" :key="entry.id">
      <h3 v-if="index === 0 || day(entries[index-1].occurredAt) !== day(entry.occurredAt)">{{ day(entry.occurredAt) }}</h3>
      <button class="entry" @click="router.push('/student/orders/' + entry.orderNo)">
        <span class="entry-icon"><van-icon :name="entry.direction === 'REFUND' ? 'replay' : 'balance-pay'" size="22" /></span>
        <span class="entry-info"><strong>{{ entry.title }}</strong><small>{{ entry.orderNo }}</small><time>{{ formatDateTime(entry.occurredAt) }}</time></span><b :class="{refund:entry.direction === 'REFUND'}">{{ entry.direction === 'REFUND' ? '+' : '−' }}{{ money(entry.amount) }}</b>
      </button>
    </template>
    <van-empty v-if="!loading && !entries.length && !error" description="所选期间暂无账单" />
    <van-loading v-if="loading" class="loading" />
    <van-button v-if="entries.length < summary.total && !error" block :loading="loading" @click="load(false)">加载更多明细</van-button>
  </section>
</template>
<style scoped>
.billing { padding:16px; }.periods { display:flex; background:#e7eeed; border-radius:10px; padding:4px; gap:3px; }.periods button { flex:1; border:0; background:none; padding:9px 0; color:#708780; border-radius:8px; }.periods button.active { background:#fff; color:#117e78; font-weight:600; }
.date-controls { display:flex; gap:12px; flex-wrap:wrap; padding:18px 0; }.date-controls label { display:flex; flex-direction:column; gap:7px; font-size:12px; color:#6b8084; flex:1; }.date-controls input { width:100%; padding:10px; border:1px solid #dde6e3; border-radius:8px; background:#fff; min-width:0; color:#213b37; }
.summary { background:#1d5c53; border-radius:18px; padding:23px; color:#fff; }.summary p { margin:0 0 22px; font-size:12px; color:#b9d5cd; }.summary>span { font-size:13px; color:#c6ded8; }.summary>strong { display:block; font-size:36px; font-weight:600; margin:8px 0 22px; letter-spacing:1px; }.totals { display:flex; gap:42px; }.totals div { display:flex; flex-direction:column; gap:7px; }.totals small { color:#b9d5cd; }.totals b { font-size:17px; font-weight:500; }
.basis { font-size:11px; color:#7d8f94; line-height:1.6; margin:14px 0 20px; } h3 { font-size:13px; color:#7a8c92; font-weight:500; margin:20px 0 10px; }.entry { width:100%; border:0; display:flex; align-items:center; padding:17px 12px; gap:12px; background:#fff; border-bottom:1px solid #edf2f1; color:inherit; text-align:left; }.entry-icon { background:#eff4f3; border-radius:10px; padding:12px; color:#5b7a73; }.entry-info { flex:1; min-width:0; display:flex; flex-direction:column; gap:5px; }.entry-info strong { font-size:14px; }.entry-info small,.entry-info time { color:#8b989b; font-size:10px; overflow-wrap:anywhere; }.entry>b { font-size:18px; font-weight:500; }.refund { color:#117e78; }.error{color:#a14f24;font-size:13px}.loading{padding:20px;text-align:center}
</style>
