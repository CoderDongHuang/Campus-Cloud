<script setup lang="ts">
import { onMounted, ref } from 'vue'
import http from '@shared/utils/request'
const rating = ref<any>({avgRating:0,reviewCount:0})
const tips = ref<any>({totalAmount:0,tipCount:0})
const loading = ref(false)
const error = ref('')
async function load() {
  loading.value = true
  error.value = ''
  try {
    const [score, received] = await Promise.all([
      http.get(`/review/worker/${localStorage.getItem('userId')}/rating`),
      http.get('/payment/worker/tips/summary'),
    ])
    rating.value = score.data.data || rating.value
    tips.value = received.data.data || tips.value
  } catch (failure:any) {
    error.value = failure.message || '服务表现加载失败'
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>
<template><section class="summary"><header><h2>服务表现</h2><span>自注册以来累计</span></header><van-loading v-if="loading" /><van-cell v-else-if="error" :title="error" value="重试" clickable @click="load" /><div v-else class="stats"><div><strong>{{ rating.avgRating ? Number(rating.avgRating).toFixed(1) : '暂无' }}</strong><small>服务评价总分</small></div><div><strong>¥{{ Number(tips.totalAmount || 0).toFixed(2) }}</strong><small>学生打赏总额</small></div></div></section></template>
<style scoped>.summary{margin:18px 16px;padding:18px;border-radius:15px;background:#fff}.summary header{display:flex;align-items:center;justify-content:space-between}.summary h2{margin:0;font-size:17px}.summary header span,.stats small{font-size:12px;color:#718189}.stats{display:grid;grid-template-columns:repeat(2,1fr);gap:18px;margin-top:18px}.stats div{display:flex;flex-direction:column;gap:6px}.stats strong{font-size:20px;color:#117e78}.stats small{line-height:1.4}</style>
