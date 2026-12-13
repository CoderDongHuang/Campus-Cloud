<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage } from 'element-plus'
import { formatDateTime } from '@shared/utils/date'
const reviews = ref<any[]>([])
const status = ref('PENDING')
const visibleReviews = computed(() => reviews.value.filter(review => !status.value || review.status === status.value))
async function fetch() {
  try { reviews.value = (await http.get('/review/admin/reviews')).data.data || [] }
  catch (error:any) { ElMessage.error(error.message || '评价加载失败') }
}
async function approve(id: string) {
  try { await http.put(`/review/admin/reviews/${id}/approve`); ElMessage.success('审核通过'); await fetch() }
  catch (error:any) { ElMessage.error(error.message || '审核失败') }
}
onMounted(fetch)
</script>
<template>
  <div><div class="ph"><h2>评价管理</h2></div>
    <el-card header="服务评价">
      <el-radio-group v-model="status"><el-radio-button value="PENDING">待审核</el-radio-button><el-radio-button value="APPROVED">已发布</el-radio-button><el-radio-button value="">全部评价</el-radio-button></el-radio-group>
      <el-table :data="visibleReviews">
        <el-table-column prop="id" label="ID" width="80"/>
        <el-table-column prop="orderId" label="订单ID"/>
        <el-table-column prop="userId" label="用户ID" width="100"/>
        <el-table-column prop="workerId" label="师傅ID" width="100"/>
        <el-table-column prop="rating" label="评分" width="60"/>
        <el-table-column prop="content" label="内容"/>
        <el-table-column label="提交时间" width="170"><template #default="{row}">{{ formatDateTime(row.createTime) }}</template></el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{row}"><el-button v-if="row.status === 'PENDING'" size="small" type="success" @click="approve(row.id)">通过</el-button><span v-else>已发布</span></template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>
<style scoped>.ph{margin-bottom:20px}.ph h2{margin:0;font-size:20px}</style>
