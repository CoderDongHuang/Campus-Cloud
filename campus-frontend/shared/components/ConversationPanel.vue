<script setup lang="ts">
import { ref, watch, nextTick, onUnmounted, computed } from 'vue'
import ChatComposer from './ChatComposer.vue'
import ChatImage from './ChatImage.vue'
import http from '../utils/request'
import { formatDateTime } from '../utils/date'
const props = defineProps<{ sessionId:string; mobile?:boolean }>()
const emit = defineEmits<{ navigate:[session:string], settings:[]; back:[]; contact:[id?:string] }>()
const session = ref<any>({})
const messages = ref<any[]>([])
const text = ref('')
const error = ref('')
const sending = ref(false)
const loadingOlder = ref(false)
const hasOlder = ref(false)
const list = ref<HTMLElement>()
const userId = localStorage.getItem('userId')
const role = localStorage.getItem('userType')
const isAdmin = role === 'ADMIN'
const supportBusy = ref(false)
const rating = ref(false)
const attachment = ref<{content:string;type:string}>()
const ready = computed(() => !!session.value.sessionId && !session.value.readOnly && canSend.value)
const supportScore = ref(5)
const canSend = computed(() => {
  if (session.value.type !== 'support') return true
  const support = session.value.support
  return isAdmin ? support?.status === 'ACTIVE' && String(support.adminId) === userId : true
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
    const info = await http.get('/im/sessions/' + encodeURIComponent(id))
    if (current !== generation) return
    if (info.data.data.clearedAt !== session.value.clearedAt) { messages.value = []; page = 1 }
    session.value = info.data.data
    const response = await http.get('/im/messages/' + encodeURIComponent(id), {params:{size:50}})
    if (current !== generation) return
    if (response.data.data?.some((item:any) => String(item.senderId) !== userId)) {
      await http.put('/im/messages/' + encodeURIComponent(id) + '/read')
    }
    if (current !== generation) return
    const rows = response.data.data || []
    const merged = new Map(messages.value.map(item => [item.id,item]))
    for (const item of rows) merged.set(item.id,item)
    messages.value = [...merged.values()].sort((a,b) => new Date(a.createdAt).getTime()-new Date(b.createdAt).getTime() || a.id.localeCompare(b.id))
    if (page === 1) hasOlder.value = rows.length === 50
    if (!pendingId) error.value = ''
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
function sender(message:any) {
  if (String(message.senderId) === userId) return {nickname:'我'}
  return session.value.members?.find((member:any) => String(member.id) === String(message.senderId)) || session.value.contact || {nickname:session.value.title}
}
async function deliver(content:string, msgType = 'TEXT', uploaded?:File) {
  if ((!content.trim() && !uploaded) || sending.value || !ready.value) return
  sending.value = true
  const id = props.sessionId
  const current = generation
  try {
    if (uploaded) {
      const form = new FormData()
      const extension = {'image/png':'png','image/jpeg':'jpg','image/webp':'webp'}[uploaded.type]
      form.append('file', uploaded, 'chat-image.' + extension)
      content = (await http.post('/file/upload', form)).data.data
    }
    if (current !== generation) return
    const key = msgType + ':' + content
    if (pendingText !== key || !pendingId) { pendingId = window.crypto?.randomUUID?.() || String(Date.now()) + '-' + Math.random().toString(36).slice(2); pendingText = key }
    if (msgType !== 'TEXT') attachment.value = {content, type:msgType}
    await http.post('/im/messages/' + encodeURIComponent(id), {id:pendingId,content,msgType})
    if (current !== generation) return
    if (msgType === 'TEXT' && text.value === content) text.value = ''
    attachment.value = undefined; pendingId = ''; pendingText = ''; error.value = ''
    await refresh(true)
  } catch (failure:any) { if (current === generation) error.value = failure.message || '发送失败，请重试' }
  finally { if (current === generation) sending.value = false }
}
function send() { return deliver(text.value) }
function shareImage(file:File) {
  if (!['image/png','image/jpeg','image/webp'].includes(file.type) || file.size > 10 * 1024 * 1024) {
    error.value = '请选择 10 MB 以内的 PNG、JPEG 或 WebP 图片'
    return
  }
  return deliver('', 'IMAGE', file)
}
function retry() {
  if (attachment.value) return deliver(attachment.value.content, attachment.value.type)
  if (pendingId && text.value.trim()) return send()
  return refresh()
}
watch(() => props.sessionId, async id => {
  generation++
  const current = generation
  sending.value = false
  supportBusy.value = false
  supportScore.value = 5
  rating.value = false
  attachment.value = undefined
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
    rating.value = false
    error.value = ''
  } catch (failure:any) { if (current === generation) error.value = failure.message || '操作失败，请重试' }
  finally { if (current === generation) supportBusy.value = false }
}
</script>
<template>
  <section class="conversation" :style="{background:session.background || undefined}" :aria-label="session.title || '聊天'">
    <header>
      <button v-if="mobile" class="back-button" aria-label="返回消息" @click="emit('back')">‹</button>
      <strong>{{ session.title || '加载会话…' }}</strong>
      <button v-if="session.sessionId" class="settings-button" aria-label="聊天信息" @click="emit('settings')"><i></i><i></i><i></i></button>
    </header>
    <div v-if="session.type === 'support'" class="support-bar">
      <span>{{ session.support?.status === 'WAITING' ? '等待人工客服接入' : session.support?.status === 'ACTIVE' ? '人工客服服务中' : session.support?.status === 'ENDED' ? '人工服务已结束' : isAdmin ? '暂无人工请求' : '可发送留言或转人工客服' }}</span>
      <button v-if="isAdmin && session.support?.status === 'WAITING'" :disabled="supportBusy" @click="supportAction('claim')">接入会话</button>
      <button v-if="isAdmin && canSend" :disabled="supportBusy" @click="supportAction('end')">结束服务</button>
      <span v-if="session.support?.score">评价 {{ session.support.score }} 分</span>
    </div>
    <div v-if="session.relatedSession" class="order-context">关联{{ session.type === 'maintenance' ? '报修' : '订单' }} {{ session.relatedSession }}</div>
    <button v-if="error" class="error" @click="retry">{{ error }}{{ attachment ? ' · 点击重试' : '' }}</button>
    <div ref="list" class="message-list">
      <button v-if="hasOlder" class="older" :disabled="loadingOlder" @click="older">{{ loadingOlder ? '加载中…' : '查看更早消息' }}</button>
      <p v-if="!messages.length && !error" class="empty">{{ session.readOnly ? '暂无通知' : '发送消息，开始沟通' }}</p>
      <article v-for="message in messages" :key="message.id" class="message" :class="{mine:String(message.senderId) === userId,system:message.senderType === 'SYSTEM'}">
        <time>{{ timestamp(message.createdAt) }}</time>
        <div class="message-row">
          <button v-if="String(message.senderId) !== userId && message.senderType !== 'SYSTEM'" class="sender-avatar" :aria-label="sender(message).nickname + '的资料'" @click="emit('contact', sender(message).id && String(sender(message).id))"><ChatImage :src="sender(message).avatar" :alt="sender(message).nickname" /></button>
          <div class="bubble">
            <small v-if="session.type === 'group' && String(message.senderId) !== userId">{{ sender(message).nickname }}</small>
            <ChatImage v-if="message.msgType === 'IMAGE'" :src="message.content" alt="聊天图片" class="chat-photo" />
            <button v-else-if="message.msgType === 'ORDER_CARD'" @click="emit('navigate', message.content)">查看订单 · {{ message.content }} ›</button>
            <span v-else>{{ displayContent(message) }}</span>
            <button v-if="message.senderType === 'SYSTEM'" @click="related(message)">查看{{ message.systemChannel === 'coupons' ? '优惠券' : message.relatedSession?.startsWith('maintenance-') ? '报修' : '订单' }} ›</button>
          </div>
        </div>
      </article>
    </div>
    <div v-if="rating" class="support-bar">
      <label>客服评分 <select v-model.number="supportScore"><option v-for="score in 5" :key="score" :value="score">{{ score }} 分</option></select></label>
      <button :disabled="supportBusy" @click="supportAction('rate')">提交评价</button>
      <button @click="rating=false">取消</button>
    </div>
    <ChatComposer v-if="session.sessionId && !session.readOnly" :key="sessionId" v-model="text" :busy="sending || supportBusy" :disabled="!ready" :support="session.type === 'support' || session.type === 'school'" :friend="session.type === 'friend'" :admin="isAdmin" :worker="role === 'WORKER'" :status="session.support?.status" :rated="!!session.support?.score" :related="session.relatedSession" :actions="session.type === 'support'" @send="send" @image="shareImage" @order="id => deliver(id, 'ORDER_CARD')" @support="supportAction('request')" @rate="rating=true" />
    <p v-else-if="session.readOnly" class="read-only">系统通知</p>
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
.empty,.read-only { color:#85949a; font-size:13px; text-align:center; padding:16px; }
.error { background:#fff0e6; color:#a34d1c; padding:12px; border:0; text-align:left; cursor:pointer; }
.older { display:block; margin:auto; background:none; border:0; color:#117e78; padding:8px; }
header { min-height:53px; padding:4px 10px; justify-content:initial; box-sizing:border-box; }
header strong { flex:1; text-overflow:ellipsis; overflow:hidden; white-space:nowrap; }
.back-button,.settings-button { flex-shrink:0; width:44px;height:44px; border:0;background:transparent;cursor:pointer;color:inherit; }
.back-button { font-size:28px; }
.settings-button { display:flex;gap:3px;align-items:center;justify-content:center; }
.settings-button i { width:3px;height:3px;border-radius:50%;background:currentColor; }
.message-row { display:flex;gap:8px;align-items:flex-start;max-width:85%; }
.message-row .bubble { min-width:0;max-width:100%; }
.sender-avatar { width:36px;height:36px;border:0;padding:0;background:none;cursor:pointer;flex-shrink:0; }
.sender-avatar :deep(img) { width:100%;height:100%;object-fit:cover;border-radius:8px; }
.bubble small { display:block;color:#526a67;font-size:11px; }
.bubble > button:first-child { margin:0;padding:0;border:0; }
.chat-photo { display:block;max-width:min(220px,52vw);max-height:260px;object-fit:contain; }
.system .message-row,.system .bubble { width:100%;max-width:100%; }
</style>
