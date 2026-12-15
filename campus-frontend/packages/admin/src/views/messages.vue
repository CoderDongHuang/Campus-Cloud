<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'
import ConversationSettings from '@shared/components/ConversationSettings.vue'
import ConversationPanel from '@shared/components/ConversationPanel.vue'
import { formatDateTime } from '@shared/utils/date'
const sessions = ref<any[]>([])
const selected = ref('')
const settings = ref(false)
const contactPage = ref(false)
const reportsOpen = ref(false)
const reports = ref<any[]>([])
const reportPage = ref(1)
const reportMore = ref(false)
const order = ref<any>()
const orderOpen = ref(false)
const orderError = ref('')
const orderNo = ref('')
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
function openSettings() { contactPage.value = false; settings.value = true }
async function removed() { selected.value = ''; settings.value = false; await load() }
async function loadReports(page=1) {
  try {
    reports.value = (await http.get('/im/admin/reports', {params:{page}})).data.data
    reportPage.value = page
    reportMore.value = reports.value.length === 30
    reportsOpen.value = true
  } catch (error:any) { ElMessage.error(error.message || '投诉加载失败') }
}
async function resolveReport(id:string) {
  try { await http.put('/im/admin/reports/' + encodeURIComponent(id) + '/resolve'); await loadReports(reportPage.value) }
  catch (error:any) { ElMessage.error(error.message || '处理失败') }
}
async function openOrder(id:string) {
  orderOpen.value = true
  order.value = undefined
  orderNo.value = id
  orderError.value = ''
  const maintenance = id.startsWith('maintenance-')
  try {
    const data = (await http.get(maintenance ? '/order/maintenance/' + encodeURIComponent(id.slice(12)) : '/order/orders/' + encodeURIComponent(id))).data.data
    order.value = maintenance ? data.request : data.order
  } catch (error:any) { orderError.value = error.message || '订单加载失败' }
}
onMounted(async () => { await Promise.all([load(),loadStudents()]); timer = setInterval(() => { if (page.value === 2) load() },10000) })
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>
<template>
  <div>
    <h2>消息工作台</h2>
    <div class="toolbar"><el-select v-model="studentId" filterable placeholder="选择本校学生" style="width:280px"><el-option v-for="student in students" :key="student.id" :value="String(student.id)" :label="student.nickname + ' · ' + student.phone" /></el-select><el-button @click="contact">发送校方信息</el-button><el-button v-if="studentMore" @click="loadStudents">加载更多学生</el-button><el-button @click="loadReports()">会话投诉</el-button></div>
    <div class="workspace">
      <aside><button v-for="session in sessions" :key="session.sessionId" :class="{active:selected === session.sessionId}" @click="selected=session.sessionId; settings=false"><strong>{{ session.title }}</strong><small>{{ session.lastMessage || '暂无消息' }}</small><el-tag v-if="session.support?.status === 'WAITING'" size="small" type="warning">等待人工接入</el-tag><el-tag v-if="session.unread" size="small">{{ session.unread }} 条未读</el-tag></button><el-button v-if="more" @click="load(false)">更多会话</el-button><el-empty v-if="!sessions.length" description="暂无本校会话" /></aside>
      <ConversationSettings v-if="selected && settings" :key="selected" admin :session-id="selected" :contact-page="contactPage" @back="contactPage ? contactPage=false : settings=false" @contact="contactPage=true" @removed="removed" />
      <ConversationPanel v-else-if="selected" :session-id="selected" @settings="openSettings" @contact="settings=true; contactPage=true" @navigate="openOrder" />
      <el-empty v-else description="选择会话回复用户，或主动发送校方信息" />
    </div>
    <el-dialog v-model="reportsOpen" title="会话投诉" width="min(860px, 95vw)">
      <el-table :data="reports">
        <el-table-column prop="reason" label="投诉原因" min-width="230" />
        <el-table-column prop="sessionId" label="会话编号" min-width="180" />
        <el-table-column label="提交时间" min-width="160"><template #default="{row}">{{ formatDateTime(row.createdAt) }}</template></el-table-column>
        <el-table-column label="处理状态" width="106"><template #default="{row}"><el-button v-if="row.status==='PENDING'" size="small" @click="resolveReport(row._id)">标为已处理</el-button><span v-else>已处理</span></template></el-table-column>
      </el-table>
      <template #footer><el-button :disabled="reportPage === 1" @click="loadReports(reportPage-1)">上一页</el-button><el-button :disabled="!reportMore" @click="loadReports(reportPage+1)">下一页</el-button></template>
    </el-dialog>
    <el-dialog v-model="orderOpen" title="关联订单" width="min(520px, 95vw)">
      <p>订单编号 {{ orderNo }}</p>
      <el-alert v-if="orderError" :title="orderError" type="error" :closable="false" />
      <template v-if="order"><p v-if="order.title || order.serviceName">{{ order.title || order.serviceName }}</p><p v-if="order.description">{{ order.description }}</p><p v-if="order.appointmentTime">预约时间 {{ formatDateTime(order.appointmentTime) }}</p></template>
    </el-dialog>
  </div>
</template>
<style scoped>
.toolbar { display:flex; gap:12px; margin:20px 0; flex-wrap:wrap; }.workspace { display:grid; grid-template-columns:300px minmax(0,1fr); height:calc(100vh - 235px); min-height:480px; border:1px solid #e2e8ed; border-radius:12px; overflow:hidden; background:#fff; }
aside { overflow:auto; border-right:1px solid #e2e8ed; } aside>button { display:flex; flex-direction:column; gap:9px; width:100%; padding:20px; background:#fff; text-align:left; border:0; border-bottom:1px solid #eef2f5; cursor:pointer; }.active { background:#e7f3ef!important; } small { color:#7d8c94; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; max-width:250px; }

</style>
