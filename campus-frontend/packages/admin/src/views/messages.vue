<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'
import ConversationPanel from '@shared/components/ConversationPanel.vue'
const sessions = ref<any[]>([])
const selected = ref('')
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
onMounted(async () => { await Promise.all([load(),loadStudents()]); timer = setInterval(() => { if (page.value === 2) load() },10000) })
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>
<template>
  <div>
    <h2>消息工作台</h2>
    <div class="toolbar"><el-select v-model="studentId" filterable placeholder="选择本校学生" style="width:280px"><el-option v-for="student in students" :key="student.id" :value="String(student.id)" :label="student.nickname + ' · ' + student.phone" /></el-select><el-button @click="contact">发送校方信息</el-button><el-button v-if="studentMore" @click="loadStudents">加载更多学生</el-button><el-button @click="load()">刷新会话</el-button></div>
    <div class="workspace">
      <aside><button v-for="session in sessions" :key="session.sessionId" :class="{active:selected === session.sessionId}" @click="selected=session.sessionId"><strong>{{ session.title }}</strong><small>{{ session.lastMessage || '暂无消息' }}</small><el-tag v-if="session.unread" size="small">{{ session.unread }} 条未读</el-tag></button><el-button v-if="more" @click="load(false)">更多会话</el-button><el-empty v-if="!sessions.length" description="暂无本校会话" /></aside>
      <ConversationPanel v-if="selected" :session-id="selected" /><el-empty v-else description="选择会话回复学生，或主动发送校方信息" />
    </div>
  </div>
</template>
<style scoped>
.toolbar { display:flex; gap:12px; margin:20px 0; flex-wrap:wrap; }.workspace { display:grid; grid-template-columns:300px 1fr; height:calc(100vh - 235px); min-height:480px; border:1px solid #e2e8ed; border-radius:12px; overflow:hidden; background:#fff; }
aside { overflow:auto; border-right:1px solid #e2e8ed; } aside>button { display:flex; flex-direction:column; gap:9px; width:100%; padding:20px; background:#fff; text-align:left; border:0; border-bottom:1px solid #eef2f5; cursor:pointer; }.active { background:#e7f3ef!important; } small { color:#7d8c94; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; max-width:250px; }
</style>
