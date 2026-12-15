<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '../utils/request'
import { formatDateTime } from '../utils/date'
import { formatBusinessText } from '../utils/businessText'

const props = defineProps<{ orderNo?: string; completed?: boolean }>()
const role = localStorage.getItem('userType') || 'STUDENT'
const cases = ref<any[]>([])
const selected = ref<any>(null)
const type = ref('REWORK')
const reason = ref('')
const remark = ref('')
const workerId = ref('')
const error = ref('')
const busy = ref(false)
const page = ref(1)
let requestId = crypto.randomUUID()
const names: Record<string, string> = { OPEN: '待受理', IN_PROGRESS: '处理中', WAIT_CONFIRM: '待确认', RESOLVED: '已解决', REJECTED: '已驳回', APPEALED: '申诉中' }

async function load() {
  try {
    const response = await http.get('/order/aftercare', { params: { orderNo: props.orderNo, page: page.value } })
    cases.value = response.data.data || []
  } catch (failure: any) { error.value = failure.message || '售后加载失败' }
}
async function detail(id: string) {
  try { selected.value = (await http.get(`/order/aftercare/${id}`)).data.data; remark.value = ''; workerId.value = selected.value.case.workerId || '' }
  catch (failure: any) { error.value = failure.message || '详情加载失败' }
}
async function create() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await http.post('/order/aftercare', { orderNo: props.orderNo, type: type.value, reason: reason.value, requestId })
    reason.value = ''
    requestId = crypto.randomUUID()
    await load()
  } catch (failure: any) { error.value = failure.message || '申请失败' }
  finally { busy.value = false }
}
async function act(action: string) {
  if (busy.value || !selected.value) return
  busy.value = true
  error.value = ''
  try {
    await http.put(`/order/aftercare/${selected.value.case.id}`, { action, remark: remark.value, workerId: action === 'ACCEPT' ? workerId.value : undefined })
    await detail(selected.value.case.id)
    await load()
  } catch (failure: any) { error.value = failure.message || '处理失败' }
  finally { busy.value = false }
}
onMounted(load)
</script>

<template>
  <section class="aftercare">
    <h3>投诉与返修</h3>
    <form v-if="role === 'STUDENT' && completed" @submit.prevent="create">
      <label>申请类型<select v-model="type"><option value="REWORK">返修</option><option value="COMPLAINT">投诉</option></select></label>
      <label>问题说明<textarea v-model="reason" maxlength="500" required /></label>
      <button :disabled="busy" type="submit">提交售后申请</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="!cases.length">暂无售后记录</p>
    <ul><li v-for="item in cases" :key="item.id"><button @click="detail(item.id)">{{ item.orderNo }} · {{ item.type === 'REWORK' ? '返修' : '投诉' }} · {{ names[item.status] }}</button></li></ul>
    <div class="buttons"><button :disabled="page === 1" @click="page--; load()">上一页</button><span>第 {{ page }} 页</span><button :disabled="cases.length < 20" @click="page++; load()">下一页</button></div>
    <article v-if="selected">
      <h4>{{ selected.case.orderNo }} · {{ names[selected.case.status] }}</h4>
      <p>{{ selected.case.reason }}</p>
      <ol><li v-for="entry in selected.logs" :key="entry.id">{{ formatDateTime(entry.createTime) }} · {{ names[entry.status] }} · {{ formatBusinessText(entry.remark) }}</li></ol>
      <label>处理说明<textarea v-model="remark" maxlength="500" /></label>
      <template v-if="role === 'ADMIN' && ['OPEN', 'APPEALED'].includes(selected.case.status)">
        <label>处理师傅编号<input v-model="workerId" inputmode="numeric" /></label>
        <div class="buttons"><button :disabled="busy" @click="act('ACCEPT')">受理并派单</button><button :disabled="busy" @click="act('REJECT')">驳回并记录原因</button></div>
      </template>
      <button v-if="role === 'WORKER' && selected.case.status === 'IN_PROGRESS'" :disabled="busy" @click="act('SUBMIT')">提交售后处理结果</button>
      <div v-if="role === 'STUDENT'" class="buttons">
        <button v-if="selected.case.status === 'WAIT_CONFIRM'" :disabled="busy" @click="act('CONFIRM')">确认售后解决</button>
        <button v-if="['WAIT_CONFIRM','REJECTED','RESOLVED'].includes(selected.case.status)" :disabled="busy" @click="act('APPEAL')">提交申诉</button>
      </div>
    </article>
  </section>
</template>

<style scoped>
.aftercare { padding: 16px; background: var(--el-bg-color, white); border-radius: 8px; margin: 16px 0; }
h3, h4 { margin: 0 0 12px; } label { display: grid; gap: 6px; margin: 12px 0; } textarea, input, select { padding: 8px; border: 1px solid #b7bdc7; border-radius: 4px; font: inherit; box-sizing: border-box; width: 100%; }
textarea { min-height: 68px; } button { padding: 8px 12px; border: 1px solid #b7bdc7; border-radius: 4px; background: transparent; color: inherit; cursor: pointer; font: inherit; } button:disabled { opacity: .5; cursor: default; }
ul, ol { padding-left: 20px; } li { margin: 8px 0; } .buttons { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; } [role=alert] { color: #b42318; }
</style>
