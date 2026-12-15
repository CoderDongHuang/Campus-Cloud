<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
import { useRoute, useRouter } from 'vue-router'
import ServiceFeedback from '@/components/ServiceFeedback.vue'
const props = defineProps<{ embedded?: boolean }>()
const router = useRouter()
const route = useRoute()
const contactDetail = ref<any>(null)
const showContact = ref(false)
const submittedRequest = ref<any>(null)
const records = ref<HTMLElement>()
async function viewRecords() {
  showContact.value = false
  await nextTick()
  records.value?.scrollIntoView({behavior:'smooth',block:'start'})
}
async function contacts(id:string) {
  try { contactDetail.value = (await http.get('/order/maintenance/' + id)).data.data; showContact.value = true }
  catch (error:any) { showFailToast(error.message || '联系人加载失败') }
}
async function chat() {
  const session = 'maintenance-' + contactDetail.value.request.id
  try { await http.post('/im/sessions/' + session); await router.push((isWorker.value ? '/worker/im/' : '/student/im/') + session) }
  catch (error:any) { showFailToast(error.message || '建立会话失败') }
}

const role = localStorage.getItem('userType') || 'STUDENT'
const isWorker = computed(() => role === 'WORKER')
function localDateAfterDays(days: number) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
const spaces = ref<any[]>([])
const assets = ref<any[]>([])
const requests = ref<any[]>([])
const workerScheduling = ref<any>({ schedules: [], skills: [], areas: [], leaves: [] })
const inspectionTasks = ref<any[]>([])
const activeInspectionTask = ref<any | null>(null)
const inspectionAnswers = ref<Record<string, boolean | undefined>>({})
const inspectionNote = ref('')
const scheduleFrom = ref(localDateAfterDays(0))
const scheduleUntil = ref(localDateAfterDays(180))
const scheduleStart = ref('08:00')
const scheduleEnd = ref('18:00')
const skillCodes = ref('')
const selectedAreas = ref<number[]>([])
const leaveStart = ref('')
const leaveEnd = ref('')
const leaveReason = ref('')
const weekdays = [{ day: 1, label: '周一' }, { day: 2, label: '周二' }, { day: 3, label: '周三' }, { day: 4, label: '周四' }, { day: 5, label: '周五' }, { day: 6, label: '周六' }, { day: 7, label: '周日' }]
const selectedWeekdays = ref<number[]>([1, 2, 3, 4, 5])
const materials = ref<any[]>([])
const selectedMaterialId = ref('')
const materialQuantity = ref(1)
const materialNote = ref('')
const pendingMaterialOperations = new Map<string, string>()
const selectedSpace = ref<number>()
const selectedAsset = ref<number>()
const title = ref('')
const description = ref('')
const priority = ref('NORMAL')
const contactName = ref('')
const contactPhone = ref('')
const busy = ref(false)
const checkinNote = ref('到达报修地点')
const checkinPhoto = ref('')
const resultText = ref('维修已完成')
const beforePhotos = ref('')
const afterPhotos = ref('')
const laborMinutes = ref(30)

async function load() {
  try {
    const [rows, spaceRows, materialRows, workerRows, inspectionRows] = await Promise.all([
      http.get('/api/v1/order/maintenance', { params: { page: 1 } }),
      http.get('/api/v1/order/maintenance/spaces'),
      isWorker.value ? http.get('/api/v1/order/maintenance/materials') : Promise.resolve(null),
      isWorker.value ? http.get('/api/v1/order/maintenance/worker/scheduling') : Promise.resolve(null),
      isWorker.value ? http.get('/api/v1/order/maintenance/worker/inspection-tasks') : Promise.resolve(null),
    ])
    requests.value = rows.data.data || []
    if (spaceRows) spaces.value = spaceRows.data.data || []
    if (materialRows) materials.value = materialRows.data.data || []
    if (workerRows) {
      workerScheduling.value = workerRows.data.data
      selectedAreas.value = workerScheduling.value.areas.map((area: any) => Number(area.spaceId))
      skillCodes.value = workerScheduling.value.skills.map((skill: any) => skill.skillCode).join(', ')
      if (workerScheduling.value.schedules.length) {
        selectedWeekdays.value = Array.from(new Set<number>(workerScheduling.value.schedules.map((schedule: any) => Number(schedule.dayOfWeek))))
        scheduleStart.value = workerScheduling.value.schedules[0].startTime.slice(0, 5)
        scheduleEnd.value = workerScheduling.value.schedules[0].endTime.slice(0, 5)
        scheduleFrom.value = workerScheduling.value.schedules[0].validFrom
        scheduleUntil.value = workerScheduling.value.schedules[0].validUntil
      }
    }
    if (inspectionRows) inspectionTasks.value = inspectionRows.data.data || []
    if (!isWorker.value && !contactName.value) {
      const profile = (await http.get('/auth/profile')).data.data
      contactName.value = profile.nickname
      contactPhone.value = profile.phone
    }
  } catch (error: any) { showFailToast(error.message || '报修记录加载失败') }
}

async function loadAssets() {
  selectedAsset.value = undefined
  assets.value = []
  if (!selectedSpace.value) return
  try { assets.value = (await http.get('/api/v1/order/maintenance/assets', { params: { spaceId: selectedSpace.value } })).data.data || [] }
  catch (error: any) { showFailToast(error.message || '设备加载失败') }
}

async function uploadEvidence(target: 'checkinPhoto' | 'beforePhotos' | 'afterPhotos', item: any) {
  const file = item.file as File | undefined
  if (!file) return showFailToast('无法读取照片文件')
  const form = new FormData()
  form.append('file', file)
  try {
    const response = await http.post('/api/v1/file/upload', form)
    const url = response.data.data
    if (typeof url !== 'string' || !url) throw new Error('文件服务未返回照片地址')
    if (target === 'checkinPhoto') checkinPhoto.value = url
    if (target === 'beforePhotos') beforePhotos.value = url
    if (target === 'afterPhotos') afterPhotos.value = url
    showSuccessToast('照片已上传')
  } catch (error: any) { showFailToast(error.message || '照片上传失败') }
}

async function createRequest() {
  if (!selectedSpace.value || !title.value.trim() || !description.value.trim()) return showFailToast('请填写地点、标题和问题描述')
  if (!contactName.value.trim() || !/^1[3-9]\d{9}$/.test(contactPhone.value)) return showFailToast('请填写联系人姓名和有效手机号')
  busy.value = true
  try {
    const response = await http.post('/api/v1/order/maintenance', {
      requestId: crypto.randomUUID(), spaceId: selectedSpace.value, assetId: selectedAsset.value,
      title: title.value.trim(), description: description.value.trim(), priority: priority.value,
      contactName:contactName.value.trim(), contactPhone:contactPhone.value,
    })
    submittedRequest.value = response.data.data
    showSuccessToast('报修已提交')
    title.value = ''; description.value = ''; await load()
    await contacts(String(submittedRequest.value.id))
  } catch (error: any) { showFailToast(error.message || '提交失败') }
  finally { busy.value = false }
}

async function workerAction(id: number, operation: 'accept' | 'checkin' | 'complete') {
  busy.value = true
  try {
    const url = `/api/v1/order/maintenance/worker/${id}/${operation}`
    if (operation === 'accept') await http.put(url)
    if (operation === 'checkin') await http.put(url, { note: checkinNote.value, photo: checkinPhoto.value })
    if (operation === 'complete') await http.put(url, {
      result: resultText.value, beforePhotos: beforePhotos.value, afterPhotos: afterPhotos.value, laborMinutes: laborMinutes.value,
    })
    showSuccessToast('已更新维修进度')
  } catch (error: any) { showFailToast(error.message || '操作失败') }
  finally { busy.value = false; await load() }
}

async function recordMaterial(requestId: number, action: 'consume' | 'return') {
  if (!selectedMaterialId.value || !Number.isInteger(materialQuantity.value) || materialQuantity.value < 1 || materialQuantity.value > 10000)
    return showFailToast('请选择材料并填写 1 至 10000 的整数数量')
  const actionText = action === 'return' ? '退回' : '领用'
  busy.value = true
  try {
    const retryKey = JSON.stringify([action, requestId, selectedMaterialId.value, materialQuantity.value, materialNote.value])
    const operationId = pendingMaterialOperations.get(retryKey) || crypto.randomUUID()
    pendingMaterialOperations.set(retryKey, operationId)
    const suffix = action === 'return' ? '/return' : ''
    await http.post(`/api/v1/order/maintenance/worker/${requestId}/materials${suffix}`, {
      operationId, materialId: selectedMaterialId.value,
      quantity: materialQuantity.value, note: materialNote.value,
    })
    pendingMaterialOperations.delete(retryKey)
    showSuccessToast(`材料${actionText}已登记`)
    materialNote.value = ''
  } catch (error: any) { showFailToast(error.message || `材料${actionText}失败`) }
  finally { busy.value = false; await load() }
}

async function simulatePayment(id: number) {
  busy.value = true
  try { await http.put(`/api/v1/order/maintenance/${id}/simulate-payment`); showSuccessToast('支付成功') }
  catch (error: any) { showFailToast(error.message || '支付操作失败') }
  finally { busy.value = false; await load() }
}

async function confirm(id: number, accepted: boolean) {
  busy.value = true
  try { await http.put(`/api/v1/order/maintenance/${id}/confirm`, { accepted, remark: accepted ? '学生验收通过' : '请安排返修' }); showSuccessToast(accepted ? '已完成验收' : '已申请返修') }
  catch (error: any) { showFailToast(error.message || '验收操作失败') }
  finally { busy.value = false; await load() }
}

async function saveWorkerSchedule() {
  if (!selectedWeekdays.value.length) return showFailToast('至少选择一个工作日')
  busy.value = true
  try {
    const schedules = selectedWeekdays.value.map(dayOfWeek => ({ dayOfWeek, startTime: `${scheduleStart.value}:00`, endTime: `${scheduleEnd.value}:00`, validFrom: scheduleFrom.value, validUntil: scheduleUntil.value }))
    await http.put('/api/v1/order/maintenance/worker/scheduling/weekly', schedules)
    showSuccessToast('每周排班已保存')
  } catch (error: any) { showFailToast(error.message || '排班保存失败') }
  finally { busy.value = false; await load() }
}

async function saveWorkerSkills() {
  busy.value = true
  try {
    const skills = skillCodes.value.split(',').map(code => code.trim()).filter(Boolean)
    await http.put('/api/v1/order/maintenance/worker/scheduling/skills', { skills })
    showSuccessToast('技能已提交审核')
  } catch (error: any) { showFailToast(error.message || '技能提交失败') }
  finally { busy.value = false; await load() }
}

async function saveWorkerAreas() {
  if (!selectedAreas.value.length) return showFailToast('至少选择一个服务区域')
  busy.value = true
  try { await http.put('/api/v1/order/maintenance/worker/scheduling/areas', { spaceIds: selectedAreas.value }); showSuccessToast('服务区域已保存') }
  catch (error: any) { showFailToast(error.message || '服务区域保存失败') }
  finally { busy.value = false; await load() }
}

async function requestWorkerLeave() {
  if (!leaveStart.value || !leaveEnd.value || !leaveReason.value.trim()) return showFailToast('请填写请假时段和原因')
  busy.value = true
  try {
    await http.post('/api/v1/order/maintenance/worker/scheduling/leaves', {
      startsAt: `${leaveStart.value}:00`, endsAt: `${leaveEnd.value}:00`, reason: leaveReason.value.trim(),
    })
    leaveReason.value = ''; showSuccessToast('请假申请已提交')
  } catch (error: any) { showFailToast(error.message || '请假申请失败') }
  finally { busy.value = false; await load() }
}

function openInspectionTask(row: any) {
  activeInspectionTask.value = row
  inspectionAnswers.value = Object.fromEntries(row.checklist.split('\n').filter(Boolean).map((item: string) => [item, undefined]))
  inspectionNote.value = ''
}

async function submitInspectionTask() {
  const task = activeInspectionTask.value
  if (!task) return
  const checks = task.checklist.split('\n').filter(Boolean).map((item: string) => ({ item, passed: inspectionAnswers.value[item] }))
  if (checks.some((item: any) => typeof item.passed !== 'boolean')) return showFailToast('请完成全部巡检检查项')
  busy.value = true
  try {
    await http.put(`/api/v1/order/maintenance/worker/inspection-tasks/${task.task.id}/submit`, { checks, note: inspectionNote.value.trim() })
    showSuccessToast(checks.some((item: any) => !item.passed) ? '已提交，异常已生成维修工单' : '巡检结果已提交')
    activeInspectionTask.value = null
  } catch (error: any) { showFailToast(error.message || '巡检结果提交失败') }
  finally { busy.value = false; await load() }
}

const statusText: Record<string, string> = {
  PENDING_QUOTE: '待报价', PENDING_PAYMENT: '待支付', OPEN: '待派单', ASSIGNED: '待师傅响应', ACCEPTED: '待到场',
  IN_PROGRESS: '维修中', WAIT_CONFIRM: '待验收', REWORK: '待返修', COMPLETED: '已完成',
}
onMounted(async () => {
  await load()
  if (typeof route.query.requestId === 'string' && /^\d+$/.test(route.query.requestId)) {
    await contacts(route.query.requestId)
  }
})
</script>

<template>
  <div class="maintenance-page">
    <van-nav-bar v-if="!props.embedded" :title="isWorker ? '维修工单' : '校园报修'" left-arrow @click-left="$router.back()" />
    <section v-if="submittedRequest" class="submitted-result" role="status"><strong>报修已提交</strong><p>{{ submittedRequest.requestNo }} · {{ statusText[submittedRequest.status] || submittedRequest.status }}</p><p>{{ submittedRequest.status === 'PENDING_QUOTE' ? '等待学校核定费用，报价后可在报修记录中继续支付。' : '等待学校安排师傅，派单后可查看联系方式并发起聊天。' }}</p><van-button size="small" @click="viewRecords">查看报修记录</van-button></section>
    <van-form v-if="!isWorker" class="form-card">
      <van-cell-group inset>
        <van-field v-model="selectedSpace" label="报修地点" is-link readonly placeholder="选择空间">
          <template #input><select v-model="selectedSpace" @change="loadAssets"><option value="">请选择空间</option><option v-for="space in spaces" :key="space.id" :value="space.id">{{ space.name }} · {{ space.spaceCode }}</option></select></template>
        </van-field>
        <van-field v-model="selectedAsset" label="设备" is-link readonly placeholder="选择设备，可不选">
          <template #input><select v-model="selectedAsset"><option value="">未登记设备，提交后由学校核定费用</option><option v-for="asset in assets" :key="asset.id" :value="asset.id">{{ asset.name }}{{ asset.publicFacility ? '（公共设施，学校承担）' : '' }}</option></select></template>
        </van-field>
        <van-field v-model="title" label="故障标题" placeholder="例如：热水器无法加热" maxlength="120" />
        <van-field v-model="contactName" label="联系人" maxlength="50" placeholder="填写方便联系的姓名" />
        <van-field v-model="contactPhone" label="联系电话" type="tel" maxlength="11" />
        <van-field v-model="description" label="问题描述" type="textarea" rows="3" maxlength="1000" placeholder="请描述故障情况和方便上门的时间" />
        <van-field label="紧急程度"><template #input><select v-model="priority"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option><option value="URGENT">紧急</option></select></template></van-field>
      </van-cell-group>
      <van-button class="submit" round block type="primary" :loading="busy" native-type="button" @click="createRequest">提交报修</van-button>
    </van-form>

    <div v-if="isWorker" class="worker-evidence">
      <details name="tools"><summary>设备巡检（{{ inspectionTasks.length }}）</summary>
      <van-cell v-if="!inspectionTasks.length" title="暂无巡检任务" />
      <van-cell v-for="row in inspectionTasks" :key="row.task.id" :title="`${row.assetCode} · ${row.assetName}`" :label="`${row.task.scheduledOn} · ${row.task.status}`">
        <template #right-icon><van-button v-if="row.task.status === 'PENDING'" size="small" type="primary" @click="openInspectionTask(row)">填写巡检</van-button></template>
      </van-cell>
      <van-cell-group v-if="activeInspectionTask" inset>
        <van-cell :title="`${activeInspectionTask.assetCode} · ${activeInspectionTask.assetName}`" />
        <van-field v-for="item in activeInspectionTask.checklist.split('\n').filter(Boolean)" :key="item" :label="item">
          <template #input><van-radio-group v-model="inspectionAnswers[item]" direction="horizontal"><van-radio :name="true">正常</van-radio><van-radio :name="false">异常</van-radio></van-radio-group></template>
        </van-field>
        <van-field v-model="inspectionNote" type="textarea" label="现场备注" maxlength="1000" />
        <van-button block type="primary" :loading="busy" @click="submitInspectionTask">提交巡检结果</van-button>
        <van-button block plain @click="activeInspectionTask = null">取消</van-button>
      </van-cell-group>
      </details>
      <details name="tools"><summary>排班、请假与维修区域</summary>
      <van-cell-group inset>
        <van-field label="工作日"><template #input><div class="weekday-options"><van-checkbox-group v-model="selectedWeekdays" direction="horizontal"><van-checkbox v-for="day in weekdays" :key="day.day" :name="day.day">{{ day.label }}</van-checkbox></van-checkbox-group></div></template></van-field>
        <van-field v-model="scheduleStart" type="time" label="开始时间" />
        <van-field v-model="scheduleEnd" type="time" label="结束时间" />
        <van-field v-model="scheduleFrom" type="date" label="生效日期" />
        <van-field v-model="scheduleUntil" type="date" label="结束日期" />
        <van-button block size="small" type="primary" :loading="busy" @click="saveWorkerSchedule">保存每周排班</van-button>
        <van-field v-model="skillCodes" label="技能编号" placeholder="例如 ELECTRICAL, PLUMBING" />
        <van-button block size="small" @click="saveWorkerSkills">提交技能审核</van-button>
        <van-field label="服务区域"><template #input><div class="area-options"><van-checkbox-group v-model="selectedAreas"><van-checkbox v-for="space in spaces" :key="space.id" :name="Number(space.id)">{{ space.name }} · {{ space.spaceCode }}</van-checkbox></van-checkbox-group></div></template></van-field>
        <van-button block size="small" @click="saveWorkerAreas">保存服务区域</van-button>
        <van-field v-model="leaveStart" type="datetime-local" label="请假开始" />
        <van-field v-model="leaveEnd" type="datetime-local" label="请假结束" />
        <van-field v-model="leaveReason" label="请假原因" maxlength="500" />
        <van-button block size="small" type="warning" @click="requestWorkerLeave">提交请假申请</van-button>
      </van-cell-group>
      <van-cell title="排班与请假状态" />
      <van-cell v-for="schedule in workerScheduling.schedules" :key="schedule.id" :title="`${weekdays[schedule.dayOfWeek - 1]?.label} ${schedule.startTime.slice(0, 5)}–${schedule.endTime.slice(0, 5)}`" :label="`${schedule.validFrom} 至 ${schedule.validUntil}`" />
      <van-cell v-for="skill in workerScheduling.skills" :key="skill.id" :title="skill.skillCode" :label="`技能状态：${skill.status}`" />
      <van-cell v-for="leave in workerScheduling.leaves" :key="leave.id" :title="leave.reason" :label="`${formatDateTime(leave.startsAt)} 至 ${formatDateTime(leave.endsAt)} · ${leave.status}`" />
      </details>
      <details name="tools"><summary>现场签到、维修记录与材料</summary>
      <van-field v-model="checkinNote" label="签到说明" /><div class="upload-row"><span>到场照片</span><van-uploader :max-count="1" :after-read="item => uploadEvidence('checkinPhoto', item)" /></div>
      <van-field v-model="resultText" label="维修结果" /><div class="upload-row"><span>维修前照片</span><van-uploader :max-count="1" :after-read="item => uploadEvidence('beforePhotos', item)" /></div>
      <div class="upload-row"><span>维修后照片</span><van-uploader :max-count="1" :after-read="item => uploadEvidence('afterPhotos', item)" /></div>
      <van-field v-model.number="laborMinutes" type="number" label="工时（分钟）" />
      <van-field label="材料"><template #input><select v-model="selectedMaterialId"><option value="">选择维修材料</option><option v-for="material in materials" :key="material.id" :value="material.id">{{ material.name }} · 库存 {{ material.stockQuantity }} {{ material.unit }}</option></select></template></van-field>
      <van-field v-model.number="materialQuantity" type="number" label="材料数量" />
      <van-field v-model="materialNote" label="材料说明" maxlength="500" placeholder="可选" />
      </details>
    </div>

    <div ref="records"><van-cell title="报修记录" class="section-title" /></div>
    <van-cell v-for="request in requests" :key="request.id" :title="request.title" :label="`${request.requestNo} · ${statusText[request.status] || request.status} · ${request.slaState}`">
      <template #value>
        <div class="actions">
          <van-button size="small" @click="contacts(String(request.id))">联系人与详情</van-button>
          <van-button v-if="!isWorker && request.status === 'COMPLETED' && request.workerId" size="small" type="primary" @click="contacts(String(request.id))">评价与打赏</van-button>
          <van-button v-if="!isWorker && request.status === 'PENDING_PAYMENT'" size="small" type="primary" :disabled="busy" @click="simulatePayment(request.id)">确认支付</van-button>
          <template v-if="isWorker">
            <van-button v-if="request.status === 'ASSIGNED'" size="small" type="primary" :disabled="busy" @click="workerAction(request.id, 'accept')">响应</van-button>
            <van-button v-if="request.status === 'ACCEPTED'" size="small" type="primary" :disabled="busy" @click="workerAction(request.id, 'checkin')">到场签到</van-button>
            <van-button v-if="request.status === 'IN_PROGRESS'" size="small" type="warning" :disabled="busy" @click="recordMaterial(request.id, 'consume')">登记材料领用</van-button>
            <van-button v-if="['IN_PROGRESS', 'WAIT_CONFIRM'].includes(request.status)" size="small" type="default" :disabled="busy" @click="recordMaterial(request.id, 'return')">登记材料退回</van-button>
            <van-button v-if="request.status === 'IN_PROGRESS'" size="small" type="success" :disabled="busy" @click="workerAction(request.id, 'complete')">提交完工</van-button>
          </template>
          <template v-else>
            <van-button v-if="request.status === 'WAIT_CONFIRM'" size="small" type="success" :disabled="busy" @click="confirm(request.id, true)">验收通过</van-button>
            <van-button v-if="request.status === 'WAIT_CONFIRM'" size="small" type="warning" :disabled="busy" @click="confirm(request.id, false)">申请返修</van-button>
          </template>
        </div>
      </template>
    </van-cell>
    <van-empty v-if="!requests.length" description="暂无报修记录" />
    <van-popup v-model:show="showContact" position="bottom" round closeable :style="{ maxHeight: '90vh' }" safe-area-inset-bottom>
      <van-cell-group v-if="contactDetail" title="报修联系人" style="padding:25px 0">
        <van-cell title="报修单号" :value="contactDetail.request.requestNo" />
        <van-cell title="故障标题" :value="contactDetail.request.title" />
        <van-cell title="问题描述" :label="contactDetail.request.description" />
        <van-cell title="服务地点" :value="spaces.find(space => String(space.id) === String(contactDetail.request.spaceId))?.name || '地点待确认'" />
        <van-cell title="预约时间" :value="formatDateTime(contactDetail.request.scheduledStartAt) || '等待安排'" :label="contactDetail.request.scheduledEndAt ? '预计结束 ' + formatDateTime(contactDetail.request.scheduledEndAt) : undefined" />
        <van-cell title="报修时间" :value="formatDateTime(contactDetail.request.createTime)" />
        <van-cell title="维修费用" :value="contactDetail.request.feeAmount == null ? '待核定' : '¥' + Number(contactDetail.request.feeAmount).toFixed(2)" />
        <van-cell title="当前进度" :value="statusText[contactDetail.request.status] || contactDetail.request.status" />
        <van-cell v-if="!contactDetail.request.workerId" title="下一步" :label="contactDetail.request.status === 'PENDING_QUOTE' ? '等待学校报价，报价后请在报修记录中继续支付。' : '等待学校派单，派单后可在这里联系师傅。'" />
        <van-cell title="学生" :value="contactDetail.request.contactName || contactDetail.studentContact?.nickname" />
        <van-cell v-if="contactDetail.request.contactPhone || contactDetail.studentContact?.phone" title="学生电话"><template #value><a :href="'tel:' + (contactDetail.request.contactPhone || contactDetail.studentContact?.phone)">{{ contactDetail.request.contactPhone || contactDetail.studentContact?.phone }}</a></template></van-cell>
        <van-cell title="师傅" :value="contactDetail.workerContact?.nickname || '等待派单'" />
        <van-cell v-if="contactDetail.workerContact?.phone" title="师傅电话"><template #value><a :href="'tel:' + contactDetail.workerContact.phone">{{ contactDetail.workerContact.phone }}</a></template></van-cell>
        <van-cell v-if="contactDetail.request.workerId" :title="isWorker ? '联系学生' : '联系师傅'" is-link @click="chat" />
        <van-cell title="查看报修记录" is-link @click="viewRecords" />
      </van-cell-group>
      <ServiceFeedback v-if="showContact && !isWorker && contactDetail?.request.status === 'COMPLETED' && contactDetail.request.workerId"
        :key="contactDetail.request.id" :order-id="contactDetail.request.id" :worker-name="contactDetail.workerContact?.nickname" />
    </van-popup>
    <p class="note">自费报修由学校核定费用，报价确认后可支付并等待派单。</p>
  </div>
</template>

<style scoped>
summary { padding:14px 16px; font-size:14px; cursor:pointer; color:#245b53; border-bottom:1px solid #edf1ef; }
details[open] summary { font-weight:600; background:#eef7f4; }

.submitted-result{margin:16px;padding:18px;border-radius:12px;background:#e4f2ed;color:#215d50}.submitted-result p{font-size:13px;margin:10px 0;line-height:1.7}
.maintenance-page{min-height:100vh;background:#f7f8fa;padding-bottom:28px}.form-card{padding:12px 0}.submit{width:calc(100% - 32px);margin:14px auto}.worker-evidence{padding:8px 0;background:#fff}.upload-row{display:flex;align-items:center;gap:16px;padding:10px 16px;color:#323233;font-size:14px}.section-title{margin-top:14px;font-weight:600}.actions{display:flex;gap:6px;justify-content:flex-end;flex-wrap:wrap}.note{margin:16px;color:#7a7f87;font-size:12px;text-align:center}.weekday-options,.area-options{width:100%;max-height:180px;overflow:auto}.area-options :deep(.van-checkbox){margin:8px 0}select{width:100%;border:0;background:transparent;color:#323233;padding:4px}
</style>
