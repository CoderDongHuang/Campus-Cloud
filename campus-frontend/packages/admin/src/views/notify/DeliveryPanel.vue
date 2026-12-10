<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'
const records = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
const retrying = ref('')
async function load() {
  loading.value = true
  try { records.value = (await http.get('/notify/admin/deliveries', { params: { page: page.value, size: 50 } })).data.data || [] }
  catch (error: any) { ElMessage.error(error.message || '送达记录加载失败') }
  finally { loading.value = false }
}
async function retry(id: string) {
  retrying.value = id
  try { await http.post('/notify/admin/deliveries/' + id + '/retry'); await load() }
  catch (error: any) { ElMessage.error(error.message || '重试失败') }
  finally { retrying.value = '' }
}
onMounted(load)
</script>
<template>
  <el-card header="外部消息送达" style="margin-top:20px">
    <el-table v-loading="loading" :data="records">
      <el-table-column prop="userId" label="收件账号" min-width="180" />
      <el-table-column prop="type" label="渠道" />
      <el-table-column prop="title" label="标题" />
      <el-table-column label="状态">
        <template #default="{ row }">{{ row.status === 1 ? '已送达' : row.status === 2 ? '失败' : '待发送' }}</template>
      </el-table-column>
      <el-table-column prop="attempts" label="尝试次数" />
      <el-table-column prop="providerReceipt" label="平台回执" />
      <el-table-column prop="lastError" label="失败原因" />
      <el-table-column label="操作">
        <template #default="{ row }"><el-button v-if="row.status !== 1" :loading="retrying === row.id" :disabled="!!retrying" @click="retry(row.id)">重试</el-button></template>
      </el-table-column>
    </el-table>
    <div style="margin-top:16px;display:flex;gap:12px;align-items:center">
      <el-button :disabled="page === 1 || loading" @click="page--; load()">上一页</el-button>
      <span>第 {{ page }} 页</span>
      <el-button :disabled="records.length < 50 || loading" @click="page++; load()">下一页</el-button>
      <el-button :disabled="loading" @click="load">刷新</el-button>
    </div>
  </el-card>
</template>
