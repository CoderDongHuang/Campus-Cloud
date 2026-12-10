<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '@shared/utils/request'
import ProcurementPanel from './ProcurementPanel.vue'

const requests = ref<any[]>([])
const spaces = ref<any[]>([])
const assets = ref<any[]>([])
const policies = ref<any[]>([])
const materials = ref<any[]>([])
const workers = ref<any[]>([])
const pendingSkills = ref<any[]>([])
const pendingLeaves = ref<any[]>([])
const inspectionPlans = ref<any[]>([])
const inspectionTasks = ref<any[]>([])
const maintenanceReminders = ref<any[]>([])
const materialHistory = ref<any[] | null>(null)
const pendingStockOperations = new Map<string, string>()
const history = ref<any[] | null>(null)
const spaceForm = ref({ parentId: undefined as number | undefined, spaceType: 'BUILDING', spaceCode: '', name: '', locationDesc: '' })
const assetForm = ref({ spaceId: undefined as number | undefined, assetCode: '', name: '', category: '', publicFacility: true })
const materialForm = ref({ materialCode: '', name: '', unit: '' })
const inspectionForm = ref({ id: undefined as number | undefined, assetId: undefined as number | undefined, workerId: undefined as number | undefined, title: '', inspectionIntervalDays: 30, nextInspectionOn: '', checklist: '', maintenanceIntervalDays: undefined as number | undefined, nextMaintenanceOn: '' as string, enabled: true })
const loading = ref(false)

function formatLocalDateTime(date: Date) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function formatLocalDate(date: Date) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

inspectionForm.value.nextInspectionOn = formatLocalDate(new Date())

async function load() {
  loading.value = true
  try {
    const [requestResponse, spaceResponse, assetResponse, policyResponse, materialResponse, workerResponse, skillResponse, leaveResponse, planResponse, taskResponse, reminderResponse] = await Promise.all([
      http.get('/api/v1/order/maintenance', { params: { page: 1 } }),
      http.get('/api/v1/order/maintenance/spaces'),
      http.get('/api/v1/order/maintenance/assets'),
      http.get('/api/v1/order/maintenance/admin/sla'),
      http.get('/api/v1/order/maintenance/materials'),
      http.get('/api/v1/order/maintenance/admin/workers'),
      http.get('/api/v1/order/maintenance/admin/worker-skills/pending'),
      http.get('/api/v1/order/maintenance/admin/worker-leaves/pending'),
      http.get('/api/v1/order/maintenance/admin/inspection-plans'),
      http.get('/api/v1/order/maintenance/admin/inspection-tasks'),
      http.get('/api/v1/order/maintenance/admin/maintenance-reminders', { params: { openOnly: true } }),
    ])
    requests.value = requestResponse.data.data || []
    spaces.value = spaceResponse.data.data || []
    assets.value = assetResponse.data.data || []
    policies.value = policyResponse.data.data || []
    materials.value = materialResponse.data.data || []
    workers.value = workerResponse.data.data || []
    pendingSkills.value = skillResponse.data.data || []
    pendingLeaves.value = leaveResponse.data.data || []
    inspectionPlans.value = planResponse.data.data || []
    inspectionTasks.value = taskResponse.data.data || []
    maintenanceReminders.value = reminderResponse.data.data || []
  } catch (error: any) { ElMessage.error(error.message || '校园维修数据加载失败') }
  finally { loading.value = false }
}

async function saveSpace() {
  try {
    await http.post('/api/v1/order/maintenance/admin/spaces', spaceForm.value)
    spaceForm.value = { parentId: undefined, spaceType: 'BUILDING', spaceCode: '', name: '', locationDesc: '' }
    ElMessage.success('空间已保存'); await load()
  } catch (error: any) { ElMessage.error(error.message || '空间保存失败') }
}

async function saveAsset() {
  try {
    await http.post('/api/v1/order/maintenance/admin/assets', assetForm.value)
    assetForm.value = { spaceId: undefined, assetCode: '', name: '', category: '', publicFacility: true }
    ElMessage.success('设备已保存'); await load()
  } catch (error: any) { ElMessage.error(error.message || '设备保存失败') }
}

async function saveMaterial() {
  try {
    await http.post('/api/v1/order/maintenance/admin/materials', materialForm.value)
    materialForm.value = { materialCode: '', name: '', unit: '' }
    ElMessage.success('材料已建档'); await load()
  } catch (error: any) { ElMessage.error(error.message || '材料建档失败') }
}

async function restockMaterial(material: any) {
  try {
    const answer = await ElMessageBox.prompt(`输入补库数量，单位为 ${material.unit}`, `补充 ${material.name}`, {
      inputPattern: /^[1-9]\d{0,4}$/, inputErrorMessage: '请输入 1 至 10000 的整数',
    })
    const quantity = Number(answer.value)
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > 10000) return ElMessage.error('请输入 1 至 10000 的整数')
    const costAnswer = await ElMessageBox.prompt('输入本次补库的单位成本', '材料成本', {
      inputValue: Number(material.averageUnitCost || 0).toFixed(4),
      inputPattern: /^\d{1,6}(\.\d{1,4})?$/, inputErrorMessage: '请输入 0 至 999999.9999 的单位成本',
    })
    const retryKey = `${material.id}:${quantity}`
    const operationId = pendingStockOperations.get(retryKey) || crypto.randomUUID()
    pendingStockOperations.set(retryKey, operationId)
    await http.put(`/api/v1/order/maintenance/admin/materials/${material.id}/stock`, {
      operationId, quantity, note: '管理端补库', unitCost: costAnswer.value,
    })
    pendingStockOperations.delete(retryKey)
    ElMessage.success('库存已增加'); await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function loadMaterialHistory(id: string) {
  try { materialHistory.value = (await http.get(`/api/v1/order/maintenance/admin/materials/${id}/history`)).data.data || [] }
  catch (error: any) { ElMessage.error(error.message || '材料流水加载失败') }
}

async function savePolicy(policy: any) {
  try { await http.post('/api/v1/order/maintenance/admin/sla', policy); ElMessage.success(`${policy.priority} SLA 已保存`) }
  catch (error: any) { ElMessage.error(error.message || 'SLA 保存失败') }
}

async function quote(row: any) {
  try {
    const answer = await ElMessageBox.prompt('输入校方确认的维修金额，填 0 表示免收', '维修报价', {
      inputValue: String(row.feeAmount || '0'), inputPattern: /^\d+(\.\d{1,2})?$/, inputErrorMessage: '请输入有效金额',
    })
    await http.put(`/api/v1/order/maintenance/admin/${row.id}/quote`, { amount: answer.value })
    ElMessage.success('报价已提交'); await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function assign(row: any) {
  try {
    const defaultStart = new Date()
    defaultStart.setDate(defaultStart.getDate() + 1)
    defaultStart.setHours(9, 0, 0, 0)
    const startAnswer = await ElMessageBox.prompt('选择预约开始时间', '派单时段', {
      inputType: 'datetime-local', inputValue: formatLocalDateTime(defaultStart),
      inputPattern: /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/, inputErrorMessage: '请填写 YYYY-MM-DDTHH:mm',
    })
    const durationAnswer = await ElMessageBox.prompt('预计服务时长（分钟）', '派单时段', {
      inputValue: '60', inputPattern: /^(?:[1-9]\d|[1-9]\d{2}|1[0-3]\d{2}|14[0-3]\d|1440)$/, inputErrorMessage: '时长应为 15 至 1440 分钟',
    })
    const durationMinutes = Number(durationAnswer.value)
    if (durationMinutes < 15) return ElMessage.error('时长应为 15 至 1440 分钟')
    const skillAnswer = await ElMessageBox.prompt('必需技能编号，可留空', '技能条件', { inputValue: '' })
    const requiredSkill = skillAnswer.value.trim().toUpperCase()
    const candidates = await http.get(`/api/v1/order/maintenance/admin/${row.id}/candidates`, {
      params: { startsAt: `${startAnswer.value}:00`, durationMinutes, requiredSkill: requiredSkill || undefined },
    })
    const available = candidates.data.data || []
    if (!available.length) return ElMessage.error('该时段没有同时满足技能、服务区域、排班和请假条件的师傅')
    const answer = await ElMessageBox.prompt(`可派师傅：${available.map((item: any) => item.workerId).join(', ')}`, '选择师傅', {
      inputValue: String(available[0].workerId), inputPattern: /^\d+$/, inputErrorMessage: '请选择可派师傅编号',
    })
    const workerId = Number(answer.value)
    if (!available.some((item: any) => item.workerId === workerId)) return ElMessage.error('所选师傅不在可派名单中')
    await http.put(`/api/v1/order/maintenance/admin/${row.id}/assign`, {
      workerId, scheduledStartAt: `${startAnswer.value}:00`, durationMinutes, requiredSkill: requiredSkill || null,
    })
    ElMessage.success('维修工单已派发'); await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function decideSkill(row: any, approved: boolean) {
  try {
    const note = await ElMessageBox.prompt(approved ? '技能核验备注' : '驳回原因', '师傅技能审核', { inputValue: approved ? '材料已核验' : '' })
    await http.put(`/api/v1/order/maintenance/admin/worker-skills/${row.id}/decision`, { approved, note: note.value })
    await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function decideLeave(row: any, approved: boolean) {
  try {
    const note = await ElMessageBox.prompt(approved ? '审批备注' : '驳回原因', '师傅请假审核', { inputValue: approved ? '已核对排班' : '' })
    await http.put(`/api/v1/order/maintenance/admin/worker-leaves/${row.id}/decision`, { approved, note: note.value })
    await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function saveInspectionPlan() {
  try {
    await http.put('/api/v1/order/maintenance/admin/inspection-plans', {
      ...inspectionForm.value,
      maintenanceIntervalDays: inspectionForm.value.maintenanceIntervalDays || null,
      nextMaintenanceOn: inspectionForm.value.nextMaintenanceOn || null,
    })
    ElMessage.success('巡检计划已保存')
    inspectionForm.value = { id: undefined, assetId: undefined, workerId: undefined, title: '', inspectionIntervalDays: 30, nextInspectionOn: formatLocalDate(new Date()), checklist: '', maintenanceIntervalDays: undefined, nextMaintenanceOn: '', enabled: true }
    await load()
  } catch (error: any) { ElMessage.error(error.message || '巡检计划保存失败') }
}

function editInspectionPlan(row: any) {
  inspectionForm.value = { ...row, enabled: row.status === 'ACTIVE', nextMaintenanceOn: row.nextMaintenanceOn || '' }
}

async function acknowledgeMaintenance(row: any) {
  try {
    const answer = await ElMessageBox.prompt('填写保养完成情况', '确认完成设备保养', { inputValue: '已完成计划保养' })
    await http.put(`/api/v1/order/maintenance/admin/maintenance-reminders/${row.id}/acknowledge`, {
      completedOn: formatLocalDate(new Date()), note: answer.value,
    })
    ElMessage.success('保养提醒已关闭'); await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}

async function confirmInspectionRequest(row: any) {
  try {
    await http.put(`/api/v1/order/maintenance/admin/inspection-requests/${row.id}/confirm`, { remark: '管理员已核验维修结果' })
    ElMessage.success('巡检异常工单已结案'); await load()
  } catch (error: any) { ElMessage.error(error.message || '异常工单结案失败') }
}

async function loadHistory(assetId: string) {
  try { history.value = (await http.get(`/api/v1/order/maintenance/admin/assets/${assetId}/history`)).data.data || [] }
  catch (error: any) { ElMessage.error(error.message || '维修历史加载失败') }
}

async function escalate() {
  try { const response = await http.post('/api/v1/order/maintenance/admin/escalate'); ElMessage.success(`本次发现 ${response.data.data || 0} 项 SLA 超时`) ; await load() }
  catch (error: any) { ElMessage.error(error.message || 'SLA 检查失败') }
}

const statusLabel: Record<string, string> = {
  PENDING_QUOTE: '待报价', PENDING_PAYMENT: '待模拟支付', OPEN: '待派单', ASSIGNED: '已派单', ACCEPTED: '已响应',
  IN_PROGRESS: '维修中', WAIT_CONFIRM: '待学生验收', REWORK: '待返修', COMPLETED: '已完成',
}
onMounted(load)
</script>

<template>
  <div class="maintenance-admin" v-loading="loading">
    <div class="page-header"><div><h2>校园维修</h2><p>空间资产、费用承担和维修验收</p></div><el-button type="warning" @click="escalate">检查 SLA 超时</el-button></div>
    <div class="form-grid">
      <el-card header="新增校园空间">
        <el-form label-position="top" :model="spaceForm">
          <el-form-item label="上级空间"><el-select v-model="spaceForm.parentId" clearable><el-option v-for="space in spaces" :key="space.id" :label="space.name" :value="space.id"/></el-select></el-form-item>
          <el-form-item label="空间层级"><el-select v-model="spaceForm.spaceType"><el-option label="学校" value="SCHOOL"/><el-option label="校区" value="CAMPUS"/><el-option label="楼栋" value="BUILDING"/><el-option label="房间" value="ROOM"/><el-option label="公共区域" value="AREA"/></el-select></el-form-item>
          <el-form-item label="空间编号"><el-input v-model="spaceForm.spaceCode" placeholder="例如 BLD-01"/></el-form-item>
          <el-form-item label="名称"><el-input v-model="spaceForm.name" placeholder="例如 一号宿舍楼"/></el-form-item>
          <el-form-item label="位置说明"><el-input v-model="spaceForm.locationDesc"/></el-form-item>
          <el-button type="primary" @click="saveSpace">保存空间</el-button>
        </el-form>
      </el-card>
      <el-card header="新增设施设备">
        <el-form label-position="top" :model="assetForm">
          <el-form-item label="所属空间"><el-select v-model="assetForm.spaceId"><el-option v-for="space in spaces" :key="space.id" :label="space.name" :value="space.id"/></el-select></el-form-item>
          <el-form-item label="资产编号"><el-input v-model="assetForm.assetCode"/></el-form-item>
          <el-form-item label="设备名称"><el-input v-model="assetForm.name"/></el-form-item>
          <el-form-item label="设备类别"><el-input v-model="assetForm.category"/></el-form-item>
          <el-checkbox v-model="assetForm.publicFacility">公共设施，学校承担报修费用</el-checkbox>
          <div><el-button type="primary" @click="saveAsset">保存设备</el-button></div>
        </el-form>
      </el-card>
    </div>
    <el-card header="维修材料库存" class="section">
      <el-form inline :model="materialForm">
        <el-form-item label="材料编号"><el-input v-model="materialForm.materialCode" maxlength="64" /></el-form-item>
        <el-form-item label="材料名称"><el-input v-model="materialForm.name" maxlength="120" /></el-form-item>
        <el-form-item label="单位"><el-input v-model="materialForm.unit" maxlength="20" placeholder="个、米、盒" /></el-form-item>
        <el-button type="primary" @click="saveMaterial">新增材料</el-button>
      </el-form>
      <el-table :data="materials">
        <el-table-column prop="materialCode" label="编号" />
        <el-table-column prop="name" label="材料" />
        <el-table-column prop="unit" label="单位" width="90" />
        <el-table-column prop="stockQuantity" label="现有库存" width="120" />
        <el-table-column label="平均成本" width="120"><template #default="{row}">¥{{ Number(row.averageUnitCost || 0).toFixed(4) }}</template></el-table-column>
        <el-table-column label="库存金额" width="120"><template #default="{row}">¥{{ (Number(row.averageUnitCost || 0) * Number(row.stockQuantity || 0)).toFixed(2) }}</template></el-table-column>
        <el-table-column label="操作" width="180"><template #default="{row}"><el-button link type="primary" @click="restockMaterial(row)">补库</el-button><el-button link type="primary" @click="loadMaterialHistory(row.id)">材料流水</el-button></template></el-table-column>
      </el-table>
    </el-card>
    <ProcurementPanel :materials="materials" @stock-changed="load" />
    <el-card header="响应时限（分钟）" class="section">
      <el-table :data="policies">
        <el-table-column prop="priority" label="优先级" width="130"/>
        <el-table-column label="响应"><template #default="{row}"><el-input-number v-model="row.responseMinutes" :min="1"/></template></el-table-column>
        <el-table-column label="到场"><template #default="{row}"><el-input-number v-model="row.arrivalMinutes" :min="1"/></template></el-table-column>
        <el-table-column label="完工"><template #default="{row}"><el-input-number v-model="row.resolutionMinutes" :min="1"/></template></el-table-column>
        <el-table-column label="操作"><template #default="{row}"><el-button @click="savePolicy(row)">保存</el-button></template></el-table-column>
      </el-table>
      <p class="hint">默认时限为紧急 5/15/120、高 15/30/240、普通 60/180/1440、低 240/480/4320 分钟。</p>
    </el-card>
    <el-card header="设备巡检与预防性保养" class="section">
      <el-form inline :model="inspectionForm">
        <el-form-item label="设备"><el-select v-model="inspectionForm.assetId"><el-option v-for="asset in assets" :key="asset.id" :label="`${asset.assetCode} · ${asset.name}`" :value="asset.id"/></el-select></el-form-item>
        <el-form-item label="责任师傅"><el-select v-model="inspectionForm.workerId"><el-option v-for="worker in workers" :key="worker.workerId" :label="`师傅 ${worker.workerId}`" :value="worker.workerId"/></el-select></el-form-item>
        <el-form-item label="计划名称"><el-input v-model="inspectionForm.title" maxlength="120"/></el-form-item>
        <el-form-item label="巡检间隔（天）"><el-input-number v-model="inspectionForm.inspectionIntervalDays" :min="1" :max="365"/></el-form-item>
        <el-form-item label="首次巡检"><el-date-picker v-model="inspectionForm.nextInspectionOn" type="date" value-format="YYYY-MM-DD"/></el-form-item>
        <el-form-item label="保养间隔（天）"><el-input-number v-model="inspectionForm.maintenanceIntervalDays" :min="1" :max="3650" clearable/></el-form-item>
        <el-form-item label="下次保养"><el-date-picker v-model="inspectionForm.nextMaintenanceOn" type="date" value-format="YYYY-MM-DD" clearable/></el-form-item>
        <el-form-item label="检查项"><el-input v-model="inspectionForm.checklist" type="textarea" placeholder="每行一个检查项"/></el-form-item>
        <el-checkbox v-model="inspectionForm.enabled">启用计划</el-checkbox>
        <el-button type="primary" @click="saveInspectionPlan">{{ inspectionForm.id ? '更新计划' : '新增计划' }}</el-button>
      </el-form>
      <el-table :data="inspectionPlans" class="section">
        <el-table-column prop="title" label="计划"/><el-table-column prop="assetId" label="设备编号"/><el-table-column prop="workerId" label="责任师傅"/>
        <el-table-column prop="nextInspectionOn" label="下次巡检"/><el-table-column prop="nextMaintenanceOn" label="下次保养"/><el-table-column prop="status" label="状态"/>
        <el-table-column label="操作"><template #default="{row}"><el-button link type="primary" @click="editInspectionPlan(row)">编辑</el-button></template></el-table-column>
      </el-table>
      <el-table :data="inspectionTasks" class="section">
        <el-table-column prop="assetName" label="巡检设备"/><el-table-column prop="task.scheduledOn" label="计划日期"/>
        <el-table-column prop="task.workerId" label="师傅"/><el-table-column prop="task.status" label="结果"/>
        <el-table-column prop="task.maintenanceRequestId" label="异常工单"/>
      </el-table>
      <el-table :data="maintenanceReminders" class="section">
        <el-table-column prop="assetId" label="设备编号"/><el-table-column prop="dueOn" label="保养到期日"/><el-table-column prop="status" label="状态"/>
        <el-table-column label="操作"><template #default="{row}"><el-button link type="success" @click="acknowledgeMaintenance(row)">确认保养完成</el-button></template></el-table-column>
      </el-table>
    </el-card>
    <div class="form-grid section">
      <el-card header="师傅与认证技能">
        <el-table :data="workers" size="small"><el-table-column prop="workerId" label="师傅用户编号" /></el-table>
        <el-table :data="pendingSkills" size="small" class="section">
          <el-table-column prop="workerId" label="师傅"/><el-table-column prop="skillCode" label="申请技能"/>
          <el-table-column label="审核"><template #default="{row}"><el-button link type="success" @click="decideSkill(row, true)">通过</el-button><el-button link type="danger" @click="decideSkill(row, false)">驳回</el-button></template></el-table-column>
        </el-table>
      </el-card>
      <el-card header="师傅请假审批">
        <el-table :data="pendingLeaves" size="small">
          <el-table-column prop="workerId" label="师傅"/><el-table-column prop="startsAt" label="开始"/><el-table-column prop="endsAt" label="结束"/>
          <el-table-column prop="reason" label="原因" min-width="120"/>
          <el-table-column label="审核"><template #default="{row}"><el-button link type="success" @click="decideLeave(row, true)">通过</el-button><el-button link type="danger" @click="decideLeave(row, false)">驳回</el-button></template></el-table-column>
        </el-table>
      </el-card>
    </div>
    <el-card header="维修请求" class="section">
      <el-table :data="requests">
        <el-table-column prop="requestNo" label="报修单号" min-width="180"/>
        <el-table-column prop="title" label="故障" min-width="150"/>
        <el-table-column prop="priority" label="优先级" width="90"/>
        <el-table-column label="承担方" width="100"><template #default="{row}">{{ row.payer === 'SCHOOL' ? '学校承担' : '学生承担' }}</template></el-table-column>
        <el-table-column label="金额" width="100"><template #default="{row}">¥{{ row.feeAmount }}</template></el-table-column>
        <el-table-column label="状态" width="130"><template #default="{row}">{{ statusLabel[row.status] || row.status }}</template></el-table-column>
        <el-table-column label="SLA" width="120"><template #default="{row}">{{ row.slaState }} · {{ row.escalationLevel }}</template></el-table-column>
        <el-table-column label="操作" width="160" fixed="right"><template #default="{row}">
          <el-button v-if="row.status === 'PENDING_QUOTE'" link type="primary" @click="quote(row)">报价</el-button>
          <el-button v-if="row.status === 'OPEN' || row.status === 'REWORK'" link type="primary" @click="assign(row)">派单</el-button>
          <el-button v-if="row.requestId?.startsWith('INSP-') && row.status === 'WAIT_CONFIRM'" link type="success" @click="confirmInspectionRequest(row)">结案</el-button>
        </template></el-table-column>
      </el-table>
    </el-card>
    <el-card header="校园空间与设备" class="section">
      <el-table :data="spaces"><el-table-column prop="spaceCode" label="空间编号"/><el-table-column prop="name" label="空间"/><el-table-column prop="spaceType" label="类型"/></el-table>
      <el-table :data="assets" style="margin-top:16px"><el-table-column prop="assetCode" label="资产编号"/><el-table-column prop="name" label="设备"/><el-table-column prop="category" label="类别"/><el-table-column label="费用规则"><template #default="{row}">{{ row.publicFacility ? '学校承担' : '校方报价' }}</template></el-table-column><el-table-column label="历史"><template #default="{row}"><el-button link type="primary" @click="loadHistory(row.id)">维修记录</el-button></template></el-table-column></el-table>
    </el-card>
    <el-dialog :model-value="history !== null" title="设备维修历史" @close="history = null"><el-table :data="history || []"><el-table-column prop="requestNo" label="报修单号"/><el-table-column prop="title" label="故障"/><el-table-column prop="status" label="状态"/><el-table-column prop="resolvedAt" label="完工时间"/></el-table></el-dialog>
    <el-dialog :model-value="materialHistory !== null" title="材料出入库流水（最近 20 条）" @close="materialHistory = null">
      <el-table :data="materialHistory || []">
        <el-table-column label="操作"><template #default="{row}">{{ ({ STOCK_IN: '补库', CONSUME: '工单领用', RETURN: '工单退料' } as Record<string, string>)[row.action] || row.action }}</template></el-table-column>
        <el-table-column prop="quantity" label="数量" />
        <el-table-column prop="requestId" label="维修工单编号" />
        <el-table-column prop="actorId" label="操作人" />
        <el-table-column prop="note" label="说明" />
        <el-table-column prop="createTime" label="时间" />
      </el-table>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.page-header h2{margin:0;font-size:20px}.page-header p,.hint{color:#64748b;font-size:13px}.form-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}.el-form-item{margin-bottom:12px}.el-select{width:100%}.section{margin-top:16px}.hint{margin-bottom:0}@media(max-width:900px){.form-grid{grid-template-columns:1fr}}
</style>
