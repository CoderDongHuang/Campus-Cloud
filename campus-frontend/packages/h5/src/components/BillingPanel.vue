<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'

const props = defineProps<{ worker?: boolean }>()
const router = useRouter()
type Period = 'day' | 'week' | 'month' | 'year' | 'custom'
interface Entry {
  id: string
  orderNo?: string
  orderId?: string
  amount: number
  direction?: string
  occurredAt: string
  title: string
}
interface Summary {
  expense?: number
  refund?: number
  netExpense?: number
  serviceAmount?: number
  tipAmount?: number
  totalAmount?: number
  total: number
}
function dateText(date: Date) {
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-')
}
const today = dateText(new Date())
const mode = ref<Period>('month')
const anchor = ref(today)
const from = ref(today.slice(0, 7) + '-01')
const to = ref(today)
const direction = ref('ALL')
const summary = ref<Summary>({ total: 0 })
const entries = ref<Entry[]>([])
const page = ref(1)
const loading = ref(false)
const error = ref('')
const showPicker = ref(false)
const pickerTarget = ref<'anchor' | 'from' | 'to'>('anchor')
const pickerValues = ref<string[]>([])
const minDate = new Date(1900, 0, 1)
const maxDate = new Date(2100, 11, 31)
let generation = 0
let touchStart: { x: number; y: number } | undefined
const periods: { value: Period; label: string }[] = [
  { value: 'day', label: '日' }, { value: 'week', label: '周' },
  { value: 'month', label: '月' }, { value: 'year', label: '年' }, { value: 'custom', label: '自选' },
]
const range = computed(() => {
  if (mode.value === 'custom') return { from: from.value, to: to.value }
  const start = new Date(anchor.value + 'T00:00:00')
  let end = new Date(start)
  if (mode.value === 'year') {
    start.setMonth(0, 1)
    end = new Date(start.getFullYear(), 11, 31)
  } else if (mode.value === 'month') {
    start.setDate(1)
    end = new Date(start.getFullYear(), start.getMonth() + 1, 0)
  } else if (mode.value === 'week') {
    start.setDate(start.getDate() - (start.getDay() + 6) % 7)
    end = new Date(start)
    end.setDate(end.getDate() + 6)
  }
  return { from: dateText(start), to: dateText(end) }
})
const periodLabel = computed(() => {
  const [year, month, day] = anchor.value.split('-')
  if (mode.value === 'year') return year + '年'
  if (mode.value === 'month') return year + '年' + Number(month) + '月'
  if (mode.value === 'day') return year + '年' + Number(month) + '月' + Number(day) + '日'
  return range.value.from + ' 至 ' + range.value.to
})
const columnsType = computed<('year' | 'month' | 'day')[]>(() => {
  if (pickerTarget.value !== 'anchor') return ['year', 'month', 'day']
  if (mode.value === 'year') return ['year']
  if (mode.value === 'month') return ['year', 'month']
  return ['year', 'month', 'day']
})
function openPicker(target: 'anchor' | 'from' | 'to' = 'anchor') {
  pickerTarget.value = target
  const value = target === 'from' ? from.value : target === 'to' ? to.value : anchor.value
  pickerValues.value = value.split('-').slice(0, columnsType.value.length)
  showPicker.value = true
}
function confirmDate({ selectedValues }: { selectedValues: string[] }) {
  const date = [selectedValues[0], selectedValues[1] || '01', selectedValues[2] || '01'].join('-')
  if (pickerTarget.value === 'from') from.value = date
  else if (pickerTarget.value === 'to') to.value = date
  else anchor.value = date
  showPicker.value = false
}
function shiftPeriod(step: number) {
  if (mode.value === 'custom') return
  const date = new Date(range.value.from + 'T00:00:00')
  if (mode.value === 'year') date.setFullYear(date.getFullYear() + step)
  else if (mode.value === 'month') date.setMonth(date.getMonth() + step)
  else date.setDate(date.getDate() + step * (mode.value === 'week' ? 7 : 1))
  if (date < minDate || date > maxDate) return
  anchor.value = dateText(date)
}
function startSwipe(event: TouchEvent) {
  const touch = event.touches[0]
  touchStart = touch ? { x: touch.clientX, y: touch.clientY } : undefined
}
function endSwipe(event: TouchEvent) {
  const touch = event.changedTouches[0]
  if (touch && touchStart && Math.abs(touch.clientX - touchStart.x) > 65 && Math.abs(touch.clientY - touchStart.y) < 50) {
    shiftPeriod(touch.clientX > touchStart.x ? -1 : 1)
  }
  touchStart = undefined
}
function money(value: unknown) { return Number(value || 0).toFixed(2) }
function day(value: string) { return formatDateTime(value).slice(0, 10) }
function openEntry(entry: Entry) {
  if (!entry.orderNo) return
  if (entry.orderNo.startsWith('MNT')) router.push((props.worker ? '/worker/maintenance' : '/student/maintenance') + '?requestId=' + entry.orderId)
  else router.push((props.worker ? '/worker/orders/' : '/student/orders/') + entry.orderNo)
}
async function load(reset = true) {
  if (!reset && loading.value) return
  const current = ++generation
  if (reset) {
    entries.value = []
    summary.value = { total: 0 }
    page.value = 1
  }
  const period = range.value
  if (period.from > period.to) {
    error.value = '结束日期应晚于或等于开始日期'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    const endpoint = props.worker ? '/settlement/income-bills' : '/payment/bills'
    const params = { ...period, direction: props.worker ? undefined : direction.value, page: page.value, size: 30 }
    const data = (await http.get(endpoint, { params })).data.data
    if (current !== generation) return
    summary.value = data
    entries.value.push(...data.entries)
    page.value++
  } catch (failure: any) {
    if (current === generation) {
      error.value = failure.message || '账单加载失败'
      showFailToast(error.value)
    }
  } finally {
    if (current === generation) loading.value = false
  }
}
watch([range, direction], () => load(), { immediate: true })
</script>

<template>
  <section class="billing">
    <div class="periods" aria-label="账单统计周期">
      <button v-for="item in periods" :key="item.value" :class="{ active: mode === item.value }" @click="mode = item.value">{{ item.label }}</button>
    </div>
    <div class="period-overview" @touchstart.passive="startSwipe" @touchend.passive="endSwipe">
      <div v-if="mode !== 'custom'" class="date-controls">
        <button aria-label="上一期" @click="shiftPeriod(-1)"><van-icon name="arrow-left" /></button>
        <button class="date-label" aria-label="选择账单时间" @click="openPicker()">{{ periodLabel }}<van-icon name="arrow-down" /></button>
        <button aria-label="下一期" @click="shiftPeriod(1)"><van-icon name="arrow" /></button>
      </div>
      <div v-else class="custom-dates">
        <button @click="openPicker('from')">{{ from }}<van-icon name="arrow-down" /></button>
        <span>至</span><button @click="openPicker('to')">{{ to }}<van-icon name="arrow-down" /></button>
      </div>
      <div class="summary" :aria-busy="loading">
        <span>{{ worker ? '到账收入（元）' : '净支出（元）' }}</span>
        <strong>{{ money(worker ? summary.totalAmount : summary.netExpense) }}</strong>
        <div class="totals">
          <div><small>{{ worker ? '服务收入' : '支付支出' }}</small><b>¥{{ money(worker ? summary.serviceAmount : summary.expense) }}</b></div>
          <div><small>{{ worker ? '学生打赏' : '退款收入' }}</small><b>¥{{ money(worker ? summary.tipAmount : summary.refund) }}</b></div>
        </div>
      </div>
    </div>
    <p class="basis">{{ worker ? '按实际到账时间统计，学生打赏按所选期间汇总。' : '支出按实际支付时间统计，退款按退款成功时间统计。' }}</p>
    <h2 v-if="worker">服务收入明细</h2>
    <van-field v-else label="明细类型">
      <template #input><select v-model="direction" aria-label="明细类型"><option value="ALL">全部明细</option><option value="EXPENSE">支付支出</option><option value="REFUND">退款收入</option></select></template>
    </van-field>
    <p v-if="error" class="error" role="alert">{{ error }} <button @click="load()">重试</button></p>
    <template v-for="(entry, index) in entries" :key="entry.id">
      <h3 v-if="index === 0 || day(entries[index - 1].occurredAt) !== day(entry.occurredAt)">{{ day(entry.occurredAt) }}</h3>
      <button class="entry" :disabled="!entry.orderNo" @click="openEntry(entry)">
        <span class="entry-icon"><van-icon :name="worker ? 'balance-o' : entry.direction === 'REFUND' ? 'replay' : 'balance-pay'" size="22" /></span>
        <span class="entry-info"><strong>{{ entry.title }}</strong><small v-if="entry.orderNo">{{ entry.orderNo }}</small><time>{{ formatDateTime(entry.occurredAt) }}</time></span>
        <b :class="{ income: worker || entry.direction === 'REFUND' }">{{ worker || entry.direction === 'REFUND' ? '+' : '−' }}{{ money(entry.amount) }}</b>
      </button>
    </template>
    <van-empty v-if="!loading && !entries.length && !error" :description="worker ? '所选期间暂无服务收入明细' : '所选期间暂无账单'" />
    <van-loading v-if="loading" class="loading" />
    <van-button v-if="error && entries.length" block @click="load(false)">重试加载更多</van-button>
    <van-button v-else-if="entries.length < summary.total" block :loading="loading" @click="load(false)">加载更多明细</van-button>
    <van-popup v-model:show="showPicker" position="bottom" round safe-area-inset-bottom teleport="body">
      <van-date-picker v-model="pickerValues" :columns-type="columnsType" :min-date="minDate" :max-date="maxDate"
        :title="pickerTarget === 'from' ? '开始日期' : pickerTarget === 'to' ? '结束日期' : '选择账单时间'"
        @confirm="confirmDate" @cancel="showPicker = false" />
    </van-popup>
  </section>
</template>

<style scoped>
.billing { padding:16px; }
.periods { display:flex; background:#e7eeed; border-radius:10px; padding:4px; gap:3px; }
.periods button { flex:1; border:0; background:none; padding:9px 0; color:#708780; border-radius:8px; }
.periods button.active { background:#fff; color:#117e78; font-weight:600; }
.date-controls,.custom-dates { display:flex; align-items:center; justify-content:space-between; gap:8px; padding:16px 0; }
.date-controls button,.custom-dates button { border:0; background:transparent; padding:10px 6px; color:#274b42; font-size:14px; }
.date-controls .date-label { display:flex; align-items:center; justify-content:center; gap:10px; font-weight:600; flex:1; }
.custom-dates { font-size:12px; color:#7d8f94; }.custom-dates button { display:flex; align-items:center; gap:7px; }
.summary { background:#1d5c53; border-radius:18px; padding:23px; color:#fff; }
.summary>span { font-size:13px; color:#c6ded8; }
.summary>strong { display:block; font-size:36px; font-weight:600; margin:8px 0 22px; letter-spacing:1px; }
.totals { display:flex; gap:42px; }.totals div { display:flex; flex-direction:column; gap:7px; }
.totals small { color:#b9d5cd; }.totals b { font-size:17px; font-weight:500; }
.basis { font-size:11px; color:#7d8f94; line-height:1.6; margin:14px 0 20px; }
h2 { font-size:15px; margin:24px 0 12px; }h3 { font-size:13px; color:#7a8c92; font-weight:500; margin:20px 0 10px; }
.entry { width:100%; border:0; display:flex; align-items:center; padding:17px 12px; gap:12px; background:#fff; border-bottom:1px solid #edf2f1; color:inherit; text-align:left; }
.entry:disabled { opacity:1; }.entry-icon { background:#eff4f3; border-radius:10px; padding:12px; color:#5b7a73; }
.entry-info { flex:1; min-width:0; display:flex; flex-direction:column; gap:5px; }.entry-info strong { font-size:14px; }
.entry-info small,.entry-info time { color:#8b989b; font-size:10px; overflow-wrap:anywhere; }
.entry>b { font-size:18px; font-weight:500; }.income { color:#117e78; }.error { color:#a14f24; font-size:13px; }
.loading { padding:20px; text-align:center; }select { width:100%; border:0; background:transparent; color:#26383d; }
</style>
