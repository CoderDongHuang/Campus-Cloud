<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import TipPanel from './TipPanel.vue'

const props = defineProps<{ orderId: string | number; workerName?: string }>()
const review = ref<any>(null)
const rating = ref(5)
const content = ref('')
const busy = ref(false)
const loading = ref(true)
const error = ref('')
async function load() {
  loading.value = true
  try {
    review.value = (await http.get('/review/reviews/' + props.orderId)).data.data
    error.value = ''
  } catch (failure: any) {
    error.value = failure.message || '评价加载失败'
  } finally {
    loading.value = false
  }
}
async function submit() {
  if (busy.value || loading.value || error.value || review.value) return
  busy.value = true
  try {
    await http.post('/review/reviews', { orderId: props.orderId, rating: rating.value, content: content.value })
    showSuccessToast('评价已提交审核')
    await load()
  } catch (failure: any) {
    showFailToast(failure.message || '评价失败，请重试')
    await load()
  } finally {
    busy.value = false
  }
}
async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const files = input.files
  if (busy.value || !files?.length || !review.value) return
  if (files.length > 9 || Array.from(files).some(file => file.size > 5 * 1024 * 1024)) {
    showFailToast('最多上传9张图片，每张不超过5MB')
    input.value = ''
    return
  }
  busy.value = true
  const body = new FormData()
  for (const file of files) body.append('files', file)
  try {
    await http.post('/review/reviews/' + review.value.id + '/images', body)
    showSuccessToast('图片已保存')
    await load()
  } catch (failure: any) {
    showFailToast(failure.message || '上传失败')
  } finally {
    input.value = ''
    busy.value = false
  }
}
onMounted(load)
</script>

<template>
  <div class="feedback">
    <van-cell-group inset title="服务评价">
      <van-loading v-if="loading" class="loading" />
      <van-cell v-else-if="error" :title="error" is-link value="重试" @click="load" />
      <template v-else-if="!review">
        <van-field label="服务评分"><template #input><van-rate v-model="rating" :disabled="busy" /></template></van-field>
        <van-field v-model="content" label="评价" type="textarea" maxlength="500" show-word-limit placeholder="说说这次服务的感受" :disabled="busy" />
        <van-button block type="primary" :loading="busy" @click="submit">提交评价</van-button>
      </template>
      <template v-else>
        <van-cell :title="'评分 ' + review.rating" :label="review.content" :value="review.status === 'APPROVED' ? '已发布' : '待审核'" />
        <div v-if="review.images" class="images"><van-image v-for="url in review.images.split(',')" :key="url" :src="url" width="70" height="70" fit="cover" /></div>
        <van-field v-if="review.status === 'PENDING'" label="评价图片"><template #input><input type="file" accept="image/png,image/jpeg,image/webp" multiple :disabled="busy" @change="upload" /></template></van-field>
      </template>
    </van-cell-group>
    <TipPanel :order-id="orderId" :worker-name="workerName" />
  </div>
</template>

<style scoped>
.feedback { margin-top:20px; }.loading { padding:20px; text-align:center; }
.images { display:flex; flex-wrap:wrap; gap:8px; padding:12px 16px; }
input { max-width:100%; }
</style>
