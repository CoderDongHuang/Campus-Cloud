<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage, ElMessageBox } from 'element-plus'
const tenants = ref<any[]>([])
const packages = ref<any[]>([])
const usage = ref<any | null>(null)
const usageError = ref('')
const usageTenantId = ref('')
async function load() {
  try {
    const [t,p] = await Promise.all([http.get('/api/v1/tenant/admin/list'), http.get('/api/v1/tenant/packages')])
    tenants.value = t.data.data || []
    packages.value = p.data.data || []
    if (!usageTenantId.value && tenants.value.length) usageTenantId.value = String(tenants.value[0].id)
  } catch {}
}
async function loadUsage() {
  if (!usageTenantId.value) return
  usageError.value = ''
  usage.value = null
  try {
    const response = await http.get('/api/v1/tenant/usage', { params: { tenantId: usageTenantId.value } })
    usage.value = response.data.data
  } catch (error: any) {
    usageError.value = error.message || '用量加载失败'
  }
}
const statusNames: Record<number, string> = { 0: '待审', 1: '正式', 2: '试用', 3: '欠费', 4: '关闭' }
async function audit(id: string, approved: boolean) {
  try { await http.put(`/tenant/admin/${id}/audit`, { approved }); await load() }
  catch (error: any) { ElMessage.error(error.message || '审核失败') }
}
async function toggle(row: any) {
  try { await http.put(`/tenant/admin/${row.id}/status`, { status: row.status === 4 ? 1 : 4 }); await load() }
  catch (error: any) { ElMessage.error(error.message || '状态更新失败') }
}
async function renew(row: any) {
  try {
    const { value: packageId } = await ElMessageBox.prompt('输入套餐 ID', '配置套餐并模拟续期', { inputValue: String(row.packageId || packages.value[0]?.id || ''), inputPattern: /^\d+$/, inputErrorMessage: '请输入有效套餐 ID' })
    const { value: months } = await ElMessageBox.prompt('续期月数（1 至 36）', '模拟续期', { inputValue: '1', inputPattern: /^(?:[1-9]|[12]\d|3[0-6])$/, inputErrorMessage: '请输入 1 至 36' })
    await http.put(`/tenant/admin/${row.id}/renew`, { packageId, months })
    ElMessage.success('套餐及有效期已更新')
    await load()
  } catch (error: any) { if (error?.message) ElMessage.error(error.message) }
}
onMounted(async () => { await load(); await loadUsage() })
</script>
<template>
  <div><div class="ph"><h2>租户管理</h2></div>
    <el-card class="usage-card" header="当前学校用量">
      <el-select v-model="usageTenantId" placeholder="选择学校" @change="loadUsage">
        <el-option v-for="tenant in tenants" :key="tenant.id" :label="tenant.name" :value="String(tenant.id)" />
      </el-select>
      <div v-if="usage" class="usage-row">
        <span>今日订单 {{usage.todayOrders}}</span>
        <span>已存储 {{(usage.usedBytes / 1048576).toFixed(2)}} MB</span>
        <span>上传预占 {{(usage.reservedBytes / 1048576).toFixed(2)}} MB</span>
        <span>文件 {{usage.objectCount}} 个</span>
        <el-button size="small" @click="loadUsage">刷新</el-button>
      </div>
      <el-alert v-else-if="usageError" :title="usageError" type="error" show-icon />
      <span v-else>正在加载用量</span>
    </el-card>
    <el-row :gutter="20">
      <el-col :span="16">
        <el-card header="学校列表">
          <el-table :data="tenants">
            <el-table-column prop="id" label="ID" width="80"/>
            <el-table-column prop="name" label="学校名称"/>
            <el-table-column prop="contactName" label="联系人"/>
            <el-table-column prop="contactPhone" label="联系电话" width="120"/>
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{row}">
                <el-tag :type="row.status===1?'success':row.status===0?'warning':'danger'" size="small">
                  {{statusNames[row.status] || row.status}}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="expireTime" label="到期日期" width="110" />
            <el-table-column label="操作" min-width="230">
              <template #default="{row}">
                <el-button v-if="row.status === 0" size="small" @click="audit(row.id,true)">通过</el-button>
                <el-button v-if="row.status === 0" size="small" @click="audit(row.id,false)">驳回</el-button>
                <el-button size="small" @click="renew(row)">套餐续期</el-button>
                <el-button size="small" @click="toggle(row)">{{row.status === 4 ? '启用' : '关闭'}}</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card header="套餐方案">
          <div v-for="pkg in packages" :key="pkg.id" class="pkg-item">
            <b>{{pkg.name}}</b> <small>（ID {{pkg.id}}）</small> <span style="color:#999">¥{{pkg.price}}/月</span>
            <div class="pkg-detail">月订单上限:{{pkg.maxOrders}} | 师傅上限:{{pkg.maxWorkers}} | 存储:{{pkg.maxStorageMb}}MB</div>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>
<style scoped>.ph{margin-bottom:20px}.ph h2{margin:0;font-size:20px}.usage-card{margin-bottom:20px}.usage-row{display:flex;align-items:center;gap:24px;flex-wrap:wrap}.pkg-item{margin-bottom:12px;padding-bottom:12px;border-bottom:1px solid #f0f0f0}.pkg-detail{font-size:12px;color:#bbb;margin-top:4px}</style>
