<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '@shared/utils/request'
import ConversationPanel from '@shared/components/ConversationPanel.vue'
import { formatDateTime } from '@shared/utils/date'
const sessions = ref<any[]>([])
const selected = ref('')
const settings = ref(false)
const contactPage = ref(false)
const sessionInfo = ref<any>({})
const avatar = ref('')
let avatarObjectUrl = ''
const students = ref<any[]>([])
const studentId = ref('')
const page = ref(1)
const more = ref(false)
let timer:ReturnType<typeof setInterval> | undefined
async function load(reset=true) {
  try {
    const rows = (await http.get('/im/sessions', {params:{page:reset ? 1 : page.value,size:30}})).data.data || []
    sessions.value = reset ? rows : [...sessions.value,...rows]
    page.value = reset ? 2 : page.value+1
    more.value = rows.length === 30
  } catch (error:any) { ElMessage.error(error.message || '会话加载失败') }
}
async function loadStudents() {
  try {
    const rows = (await http.get('/im/admin/students', {params:{afterId:students.value.at(-1)?.id || '0'}})).data.data || []
    students.value.push(...rows)
    studentMore.value = rows.length === 100
  } catch (error:any) { ElMessage.error(error.message || '学生加载失败') }
}
const studentMore = ref(true)
async function contact() {
  if (!studentId.value) return ElMessage.warning('请选择本校学生')
  try {
    const response = await http.post('/im/admin/students/' + studentId.value + '/contact')
    await load()
    selected.value = response.data.data.sessionId
  } catch (error:any) { ElMessage.error(error.message || '建立会话失败') }
}
async function openSettings() {
  try {
    sessionInfo.value = (await http.get('/im/sessions/' + encodeURIComponent(selected.value))).data.data
    settings.value = true; contactPage.value = false
    if (avatarObjectUrl) URL.revokeObjectURL(avatarObjectUrl)
    avatarObjectUrl = ''; avatar.value = ''
    const url = sessionInfo.value.contact?.avatar || ''
    if (url.startsWith('https://') || url.startsWith('http://')) avatar.value = url
    else if (url.startsWith('/api/v1/file/')) {
      try { avatarObjectUrl = URL.createObjectURL((await http.get(url, { responseType:'blob' })).data); avatar.value = avatarObjectUrl } catch { avatar.value = '' }
    }
  }
  catch (error:any) { ElMessage.error(error.message || '聊天信息加载失败') }
}
async function pin(value:boolean) {
  try { await http.put('/im/sessions/' + encodeURIComponent(selected.value) + '/pin', null, {params:{pinned:value}}); sessionInfo.value.pinned = value; await load() }
  catch (error:any) { ElMessage.error(error.message || '设置失败') }
}
async function remove() {
  try { await ElMessageBox.confirm('从你的消息列表删除此会话，对方的会话和消息不会受影响。', '删除会话'); await http.delete('/im/sessions/' + encodeURIComponent(selected.value)); selected.value = ''; settings.value = false; await load() }
  catch (error:any) { if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '删除失败') }
}
onMounted(async () => { await Promise.all([load(),loadStudents()]); timer = setInterval(() => { if (page.value === 2) load() },10000) })
onUnmounted(() => { if (timer) clearInterval(timer); if (avatarObjectUrl) URL.revokeObjectURL(avatarObjectUrl) })
</script>
<template>
  <div>
    <h2>消息工作台</h2>
    <div class="toolbar"><el-select v-model="studentId" filterable placeholder="选择本校学生" style="width:280px"><el-option v-for="student in students" :key="student.id" :value="String(student.id)" :label="student.nickname + ' · ' + student.phone" /></el-select><el-button @click="contact">发送校方信息</el-button><el-button v-if="studentMore" @click="loadStudents">加载更多学生</el-button><el-button @click="load()">刷新会话</el-button></div>
    <div class="workspace">
      <aside><button v-for="session in sessions" :key="session.sessionId" :class="{active:selected === session.sessionId}" @click="selected=session.sessionId; settings=false"><strong>{{ session.title }}</strong><small>{{ session.lastMessage || '暂无消息' }}</small><el-tag v-if="session.support?.status === 'WAITING'" size="small" type="warning">等待人工接入</el-tag><el-tag v-if="session.unread" size="small">{{ session.unread }} 条未读</el-tag></button><el-button v-if="more" @click="load(false)">更多会话</el-button><el-empty v-if="!sessions.length" description="暂无本校会话" /></aside>
      <div v-if="selected && settings" class="settings-page"><el-button @click="contactPage ? contactPage=false : settings=false">返回</el-button><h3>{{ contactPage ? '联系人资料' : '聊天信息' }}</h3><template v-if="contactPage"><el-avatar :size="72" :src="avatar">{{ (sessionInfo.contact?.nickname || sessionInfo.title || '用').slice(0,1) }}</el-avatar><h3>{{ sessionInfo.contact?.nickname || sessionInfo.title }}</h3><p>{{ sessionInfo.contact?.userType === 'WORKER' ? '师傅' : '学生' }}</p><p v-if="sessionInfo.contact?.phone">{{ sessionInfo.contact.phone }}</p></template><template v-else><button v-if="sessionInfo.contact" class="contact-avatar" @click="contactPage=true"><el-avatar :size="64" :src="avatar">{{ (sessionInfo.contact.nickname || '用').slice(0,1) }}</el-avatar><span>{{ sessionInfo.contact.nickname }}</span></button><p><span>置顶聊天 </span><el-switch :model-value="!!sessionInfo.pinned" @update:model-value="pin" /></p><el-button type="danger" plain @click="remove">删除会话</el-button><section v-if="sessionInfo.supportHistory?.length" class="support-history"><h4>历史人工服务</h4><p v-for="item in sessionInfo.supportHistory" :key="item.id">{{ formatDateTime(item.endedAt) }} · {{ item.score ? item.score + '分' : '未评价' }}</p></section></template></div>
      <ConversationPanel v-else-if="selected" :session-id="selected" @settings="openSettings" /><el-empty v-else description="选择会话回复学生，或主动发送校方信息" />
    </div>
  </div>
</template>
<style scoped>
.toolbar { display:flex; gap:12px; margin:20px 0; flex-wrap:wrap; }.workspace { display:grid; grid-template-columns:300px 1fr; height:calc(100vh - 235px); min-height:480px; border:1px solid #e2e8ed; border-radius:12px; overflow:hidden; background:#fff; }
aside { overflow:auto; border-right:1px solid #e2e8ed; } aside>button { display:flex; flex-direction:column; gap:9px; width:100%; padding:20px; background:#fff; text-align:left; border:0; border-bottom:1px solid #eef2f5; cursor:pointer; }.active { background:#e7f3ef!important; } small { color:#7d8c94; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; max-width:250px; }
.settings-page { padding:24px; overflow:auto; } .contact-avatar { display:flex; flex-direction:column; align-items:center; gap:8px; border:0; background:transparent; cursor:pointer; } .support-history { margin-top:24px; color:#526a67; }
</style>
