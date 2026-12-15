<script setup lang="ts">
import { ref, watch, onUnmounted } from 'vue'
import http from '../utils/request'
const props = defineProps<{ src?:string; alt?:string }>()
const url = ref('')
let generation = 0
watch(() => props.src, async src => {
  const current = ++generation
  if (url.value.startsWith('blob:')) URL.revokeObjectURL(url.value)
  url.value = ''
  if (!src) return
  if (src.startsWith('https://') || src.startsWith('http://')) { url.value = src; return }
  if (!src.startsWith('/api/v1/file/')) return
  try {
    const response = await http.get(src, {responseType:'blob'})
    if (current !== generation) return
    url.value = URL.createObjectURL(response.data)
  } catch { url.value = '' }
}, {immediate:true})
onUnmounted(() => { generation++; if (url.value.startsWith('blob:')) URL.revokeObjectURL(url.value) })
</script>
<template><img v-if="url" :src="url" :alt="alt || '图片'" /><span v-else class="image-fallback" :aria-label="alt || '头像'">{{ (alt || '校').slice(0,1) }}</span></template>
<style scoped>.image-fallback{display:grid;place-items:center;background:#e0ece7;color:#37675c;font-size:18px;border-radius:8px;min-width:36px;min-height:36px}</style>
