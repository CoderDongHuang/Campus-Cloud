<script setup lang="ts">
import { ref, watch, nextTick, onUnmounted, computed } from 'vue'
import http from '../utils/request'
import { formatDateTime } from '../utils/date'
const props = defineProps<{ sessionId:string }>()
const emit = defineEmits<{ navigate:[session:string], settings:[] }>()
const session = ref<any>({})
const messages = ref<any[]>([])
const text = ref('')
const error = ref('')
const sending = ref(false)
const loadingOlder = ref(false)
const hasOlder = ref(false)
const list = ref<HTMLElement>()
const userId = localStorage.getItem('userId')
const isAdmin = localStorage.getItem('userType') === 'ADMIN'
const supportBusy = ref(false)
const supportScore = ref(5)
const canSend = computed(() => {
  if (session.value.type !== 'support') return true
  const support = session.value.support
  return isAdmin ? support?.status === 'ACTIVE' && String(support.adminId) === userId : ['WAITING', 'ACTIVE'].includes(support?.status)
})
let timer:ReturnType<typeof setInterval> | undefined
let page = 1
let pendingId = ''
let pendingText = ''
let loadingGeneration = -1
let generation = 0
function timestamp(value:string) { return formatDateTime(value) }
function displayContent(message:any) {
  const content = String(message.content || '')
  return message.systemChannel === 'coupons' ? content.replace(/[（(]演示[）)]/g, '') : content
}
async function refresh(scroll = false) {
  if (loadingGeneration === generation || !props.sessionId) return
  const current = generation
  loadingGeneration = current
  const id = props.sessionId
  const nearBottom = !list.value || list.value.scrollHeight-list.value.scrollTop-list.value.clientHeight < 100
  try {
    const response = await http.get('/im/messages/' + encodeURIComponent(id), {params:{size:50}})
    if (current !== generation) return
    if (id.startsWith('support-')) {
      const info = await http.get('/im/sessions/' + encodeURIComponent(id))
      if (current !== generation) return
      session.value = info.data.data
    }
    await http.put('/im/messages/' + encodeURIComponent(id) + '/read')
    if (current !== generation) return
    const rows = response.data.data || []
    const merged = new Map(messages.value.map(item => [item.id,item]))
    for (const item of rows) merged.set(item.id,item)
    messages.value = [...merged.values()].sort((a,b) => new Date(a.createdAt).getTime()-new Date(b.createdAt).getTime() || a.id.localeCompare(b.id))
    if (page === 1) hasOlder.value = rows.length === 50
    error.value = ''
    await nextTick()
    if ((scroll || nearBottom) && list.value) list.value.scrollTop = list.value.scrollHeight
  } catch (failure:any) { if (current === generation) error.value = failure.message || '消息加载失败，点击重试' }
  finally { if (loadingGeneration === current) loadingGeneration = -1 }
}
async function older() {
  if (loadingOlder.value) return
  loadingOlder.value = true
  const height = list.value?.scrollHeight || 0
  const id = props.sessionId
  const current = generation
  try {
    const response = await http.get('/im/messages/' + encodeURIComponent(id), {params:{size:50,page:page+1}})
    if (current !== generation) return
    const rows = response.data.data || []
    const merged = new Map(messages.value.map(item => [item.id,item]))
    for (const item of rows) merged.set(item.id,item)
    messages.value = [...merged.values()].sort((a,b) => new Date(a.createdAt).getTime()-new Date(b.createdAt).getTime() || a.id.localeCompare(b.id))
    page++
    hasOlder.value = rows.length === 50
    await nextTick()
    if (list.value) list.value.scrollTop += list.value.scrollHeight-height
  } catch (failure:any) { if (current === generation) error.value = failure.message || '历史消息加载失败' }
  finally { if (current === generation) loadingOlder.value = false }
}
async function send() {
  if (!text.value.trim() || sending.value || session.value.readOnly || !canSend.value) return
  sending.value = true
  if (pendingText !== text.value || !pendingId) { pendingId = crypto.randomUUID(); pendingText = text.value }
  const id = props.sessionId
  const current = generation
  try {
    await http.post('/im/messages/' + encodeURIComponent(id), {id:pendingId,content:text.value})
    if (current !== generation) return
    text.value = ''; pendingId = ''; pendingText = ''
    await refresh(true)
  } catch (failure:any) { if (current === generation) error.value = failure.message || '发送失败，请重试' }
  finally { if (current === generation) sending.value = false }
}
watch(() => props.sessionId, async id => {
  generation++
  const current = generation
  sending.value = false
  supportBusy.value = false
  supportScore.value = 5
  loadingOlder.value = false
  if (timer) clearInterval(timer)
  session.value = {}; messages.value = []; text.value = ''; error.value = ''; page = 1; hasOlder.value = false
  pendingId = ''; pendingText = ''
  if (!id) return
  try {
    const response = await http.post('/im/sessions/' + encodeURIComponent(id))
    if (current !== generation) return
    session.value = response.data.data
    await refresh(true)
    if (current !== generation) return
    timer = setInterval(() => refresh(), 4000)
  } catch (failure:any) { if (current === generation) error.value = failure.message || '会话加载失败' }
}, {immediate:true})
onUnmounted(() => { generation++; if (timer) clearInterval(timer) })
function related(message:any) {
  if (message.systemChannel === 'coupons') { emit('navigate','coupons'); return }
  emit('navigate',message.relatedSession || message.sessionId)
}
async function supportAction(action:string) {
  if (supportBusy.value) return
  const current = generation
  supportBusy.value = true
  try {
    const body = action === 'rate' ? {id:session.value.support?.id, score:supportScore.value} : {}
    const updated = (await http.post('/im/sessions/' + encodeURIComponent(props.sessionId) + '/support/' + action, body)).data.data
    if (current !== generation) return
    session.value = updated
    error.value = ''
  } catch (failure:any) { if (current === generation) error.value = failure.message || '操作失败，请重试' }
  finally { if (current === generation) supportBusy.value = false }
}
</script>
<template>
  <section class="conversation" :aria-label="session.title || '聊天'">
    <header><strong>{{ session.title || '加载会话…' }}</strong><button v-if="session.sessionId" class="settings-button" aria-label="聊天信息" @click="emit('settings')">•••</button></header>
    <div v-if="session.type === 'support'" class="support-bar">
      <template v-if="!isAdmin">
        <span v-if="!session.support || session.support.status === 'ENDED'">智能客服暂未配置，可联系人工客服</span>
        <span v-else>{{ session.support.status === 'WAITING' ? '等待人工客服接入' : '人工客服服务中' }}</span>
        <button v-if="!session.support || session.support.status === 'ENDED'" :disabled="supportBusy" @click="supportAction('request')">{{ session.support?.status === 'ENDED' && !session.support.score ? '跳过评价并联系人工客服' : '联系人工客服' }}</button>
        <template v-if="session.support?.status === 'ENDED' && !session.support.score"><label>服务评分 <select v-model.number="supportScore"><option v-for="score in 5" :key="score" :value="score">{{ score }} 分</option></select></label><button :disabled="supportBusy" @click="supportAction('rate')">提交评价</button></template>
        <span v-else-if="session.support?.score">已评价 {{ session.support.score }} 分</span>
      </template>
      <template v-else>
        <span>{{ session.support?.status === 'WAITING' ? '等待接入' : session.support?.status === 'ACTIVE' ? '人工服务中' : session.support?.status === 'ENDED' ? '服务已结束' : '暂无人工请求' }}</span>
        <button v-if="session.support?.status === 'WAITING'" :disabled="supportBusy" @click="supportAction('claim')">接入会话</button>
        <button v-if="session.support?.status === 'ACTIVE' && String(session.support.adminId) === userId" :disabled="supportBusy" @click="supportAction('end')">结束服务</button>
        <span v-if="session.support?.score">评价 {{ session.support.score }} 分</span>
      </template>
    </div>
    <div v-if="session.relatedSession" class="order-context">关联{{ session.type === 'maintenance' ? '报修' : '订单' }} {{ session.relatedSession }}</div>
    <button v-if="error" class="error" @click="refresh()">{{ error }}</button>
    <div ref="list" class="message-list" aria-live="polite">
      <button v-if="hasOlder" class="older" :disabled="loadingOlder" @click="older">{{ loadingOlder ? '加载中…' : '查看更早消息' }}</button>
      <p v-if="!messages.length && !error" class="empty">{{ session.readOnly ? '暂无通知' : '发送消息，开始沟通' }}</p>
      <article v-for="message in messages" :key="message.id" class="message" :class="{mine:String(message.senderId) === userId,system:message.senderType === 'SYSTEM'}">
        <time>{{ timestamp(message.createdAt) }}</time>
        <div class="bubble"><span>{{ displayContent(message) }}</span><button v-if="message.senderType === 'SYSTEM'" @click="related(message)">查看{{ message.systemChannel === 'coupons' ? '优惠券' : message.relatedSession?.startsWith('maintenance-') ? '报修' : '订单' }} <span aria-hidden="true">›</span></button></div>
      </article>
    </div>
    <form v-if="session.sessionId && !session.readOnly && canSend" class="composer" @submit.prevent="send">
      <textarea v-model="text" aria-label="消息内容" placeholder="输入消息" maxlength="2000" rows="2" @keydown.enter.exact.prevent="send" />
      <button type="submit" :disabled="sending || !text.trim()">{{ sending ? '发送中' : '发送' }}</button>
    </form>
    <p v-else-if="session.readOnly" class="read-only">系统通知</p><p v-else-if="session.type === 'support'" class="read-only">{{ isAdmin ? '接入人工服务后可回复' : '申请人工客服后可发送消息' }}</p>
  </section>
</template>
<style scoped>
.conversation { height:100%; min-height:0; display:flex; flex-direction:column; background:#f2f5f6; color:#26383d; }
header { display:flex; justify-content:space-between; gap:12px; padding:16px; background:#fff; align-items:center; } header a { font-size:13px; color:#117e78; text-decoration:none; }
.settings-button { border:0; background:transparent; font-size:20px; cursor:pointer; padding:0 6px; }
.support-bar { display:flex; align-items:center; flex-wrap:wrap; gap:8px; padding:10px 16px; background:#fff; font-size:13px; color:#526a67; }.support-bar button { border:1px solid #94b8af; background:#fff; color:#176c5c; border-radius:4px; padding:6px 9px; }
.order-context { font-size:11px; padding:8px 16px; color:#6a7c84; overflow-wrap:anywhere; }
.message-list { flex:1; min-height:0; overflow:auto; padding:12px 16px; }
.message { display:flex; flex-direction:column; align-items:flex-start; margin:12px 0 20px; }
.message.mine { align-items:flex-end; } .message.system { align-items:stretch; }
time { color:#8a989d; font-size:11px; padding:0 4px 6px; }
.bubble { background:#fff; border-radius:4px 15px 15px; padding:12px 15px; max-width:85%; white-space:pre-wrap; overflow-wrap:anywhere; line-height:1.7; font-size:14px; }
.mine .bubble { background:#d6eee4; border-radius:15px 4px 15px 15px; } .system .bubble { max-width:100%; border-radius:14px; }
.bubble button { display:block; margin-top:12px; padding:10px 0 0; border:0; border-top:1px solid #eaf0ef; width:100%; text-align:left; color:#117e78; background:none; }
.composer { display:flex; align-items:center; gap:10px; background:#fff; padding:12px 14px calc(12px + env(safe-area-inset-bottom)); border-top:1px solid #e6edeb; }
.composer textarea { flex:1; min-width:0; border:1px solid #dfe9e6; border-radius:10px; padding:10px; resize:none; font:inherit; }
.composer button { border:0; background:#117e78; color:#fff; padding:10px 16px; border-radius:9px; } button:disabled { opacity:.5; }
.empty,.read-only { color:#85949a; font-size:13px; text-align:center; padding:16px; }
.error { background:#fff0e6; color:#a34d1c; padding:12px; border:0; text-align:left; cursor:pointer; }
.older { display:block; margin:auto; background:none; border:0; color:#117e78; padding:8px; }
</style>
