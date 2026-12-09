<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { useRoute } from 'vue-router'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
const route = useRoute()
const messages = ref<any[]>([])
const inputText = ref('')
const sending = ref(false)
const userId = localStorage.getItem('userId')
let timer: ReturnType<typeof setInterval> | undefined
let pendingId = ''
let pendingText = ''
async function load() {
  const response = await http.get(`/im/messages/${route.params.sessionId}`, { params: { size: 100 } })
  messages.value = (response.data.data || []).reverse()
  await http.put(`/im/messages/${route.params.sessionId}/read`)
}
async function send() {
  if (!inputText.value.trim() || sending.value) return
  sending.value = true
  if (pendingText !== inputText.value || !pendingId) { pendingId = crypto.randomUUID(); pendingText = inputText.value }
  try {
    await http.post(`/im/messages/${route.params.sessionId}`, { id: pendingId, content: inputText.value })
    inputText.value = ''; pendingId = ''; pendingText = ''; await load()
  } catch (error: any) { showFailToast(error.message || '消息发送失败，可重试') }
  finally { sending.value = false }
}
onMounted(async () => {
  try { await load() } catch (error: any) { showFailToast(error.message || '消息加载失败') }
  timer = setInterval(() => { load().catch(() => {}) }, 3000)
})
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>
<template>
  <div class="page"><van-nav-bar :title="'会话: '+route.params.sessionId" left-arrow @click-left="() => $router.back()" />
    <div class="msg-list"><div v-for="m in messages" :key="m.id" :class="['msg', String(m.senderId) === userId?'msg-right':'msg-left']"><div class="msg-bubble" :class="String(m.senderId) === userId?'bubble-right':'bubble-left'">{{m.content}}</div></div></div>
    <div class="input-bar"><van-field v-model="inputText" placeholder="输入消息..." maxlength="2000" @keyup.enter="send" /><van-button size="small" type="primary" :loading="sending" @click="send">发送</van-button></div>
  </div>
</template>
<style scoped>.page{padding-bottom:60px}.msg-list{padding:12px 16px;min-height:calc(100vh - 160px)}.msg{display:flex;margin-bottom:12px}.msg-right{justify-content:flex-end}.msg-left{justify-content:flex-start}.msg-bubble{max-width:70%;padding:10px 14px;border-radius:16px;font-size:14px;line-height:1.6}.bubble-right{background:#FF9800;color:#fff;border-bottom-right-radius:4px}.bubble-left{background:#fff;color:#333;border-bottom-left-radius:4px}.input-bar{position:fixed;bottom:0;left:0;right:0;display:flex;align-items:center;gap:8px;padding:8px 12px;background:#fff;border-top:1px solid #f0f0f0}</style>
