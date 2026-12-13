<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'

const rating = ref<{ avgRating:number; reviewCount:number }>({ avgRating:0, reviewCount:0 })
const reviews = ref<any[]>([])
const tips = ref<any[]>([])
const tipTotal = computed(() => (tips.value.reduce((sum,tip) => sum + Math.round(Number(tip.amount) * 100),0) / 100).toFixed(2))
const loading = ref(false)
const error = ref('')

async function load() {
  loading.value = true
  error.value = ''
  try {
    const workerId = localStorage.getItem('userId')
    const [summary, feedback, received] = await Promise.all([
      http.get(`/review/worker/${workerId}/rating`),
      http.get(`/review/worker/${workerId}/reviews`),
      http.get('/payment/worker/tips'),
    ])
    rating.value = summary.data.data || { avgRating:0, reviewCount:0 }
    reviews.value = feedback.data.data || []
    tips.value = received.data.data || []
  } catch (failure:any) {
    error.value = failure.message || '服务评价加载失败'
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>

<template>
  <section class="feedback" aria-label="我的服务评价">
    <header><h2>服务评价</h2><span>{{ rating.reviewCount || 0 }} 条已发布评价</span></header>
    <van-loading v-if="loading" />
    <div v-else-if="error" role="alert"><p>{{ error }}</p><van-button size="small" @click="load">重新加载</van-button></div>
    <template v-else>
      <van-cell title="收到的打赏" :value="'¥' + tipTotal" :label="tips.length + ' 笔打赏'" is-link to="/worker/income" />
      <div class="rating"><strong>{{ rating.reviewCount ? Number(rating.avgRating).toFixed(1) : '暂无评分' }}</strong><van-rate v-if="rating.reviewCount" :model-value="Number(rating.avgRating)" readonly allow-half /></div>
      <p v-if="!reviews.length" class="empty">完成服务后，学生发布的评价会展示在这里。</p>
      <article v-for="review in reviews" :key="review.id">
        <div class="review-heading"><van-rate :model-value="review.rating" readonly :size="15" /><time>{{ formatDateTime(review.createTime) }}</time></div>
        <p>{{ review.content || '学生已给出评分' }}</p>
        <small v-if="review.tags">{{ review.tags.split(',').join(' · ') }}</small>
      </article>
    </template>
  </section>
</template>

<style scoped>
.feedback { margin:18px 16px; padding:18px; border-radius:15px; background:#fff; }
header,.review-heading,.rating { display:flex; align-items:center; justify-content:space-between; gap:12px; }
h2 { margin:0; font-size:17px; } header span,time,small,.empty { font-size:12px; color:#718189; }
.rating { justify-content:flex-start; margin:18px 0; }.rating strong { font-size:24px; color:#117e78; }
article { border-top:1px solid #edf1f1; padding:16px 0; } article p,.empty { line-height:1.7; margin:10px 0; }
</style>
