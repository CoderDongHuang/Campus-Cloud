<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@shared/utils/request'
const profiles = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
async function load() {
  loading.value = true
  try { profiles.value = (await http.get('/user/admin/school/profiles', { params: { page: page.value, size: 50 } })).data.data || [] }
  catch (error: any) { ElMessage.error(error.message || '学校资料加载失败') }
  finally { loading.value = false }
}
onMounted(load)
</script>
<template>
  <el-card header="学校身份与宿舍同步资料" style="margin-top:20px">
    <el-table v-loading="loading" :data="profiles">
      <el-table-column prop="userId" label="本地账号" min-width="180" />
      <el-table-column prop="personNo" label="学工号" />
      <el-table-column prop="realName" label="姓名" />
      <el-table-column prop="personType" label="师生身份" />
      <el-table-column prop="academicStatus" label="在校状态" />
      <el-table-column prop="campusName" label="校区" />
      <el-table-column prop="buildingName" label="楼栋" />
      <el-table-column prop="roomNumber" label="房间" />
      <el-table-column prop="sourceVersion" label="源版本" />
      <el-table-column prop="updateTime" label="同步时间" min-width="180" />
    </el-table>
    <div style="margin-top:16px;display:flex;gap:12px;align-items:center">
      <el-button :disabled="page === 1 || loading" @click="page--; load()">上一页</el-button>
      <span>第 {{ page }} 页</span>
      <el-button :disabled="profiles.length < 50 || loading" @click="page++; load()">下一页</el-button>
      <el-button :disabled="loading" @click="load">刷新</el-button>
    </div>
  </el-card>
</template>
