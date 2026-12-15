<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ConversationPanel from '@shared/components/ConversationPanel.vue'
const route = useRoute()
const router = useRouter()
const worker = computed(() => route.path.startsWith('/worker'))
function navigate(session:string) {
  if (session === 'coupons') router.push('/student/coupon')
  else if (session.startsWith('maintenance-')) router.push(worker.value ? '/worker/maintenance' : '/student/maintenance')
  else router.push((worker.value ? '/worker/orders/' : '/student/orders/') + session)
}
</script>
<template>
  <div class="chat-page">
    <ConversationPanel mobile :session-id="String(route.params.sessionId)" @back="router.push(worker ? '/worker/messages' : '/student/messages')" @navigate="navigate" @settings="router.push(route.path + '/info')" @contact="id => router.push({path:route.path + '/contact',query:id ? {id} : {}})" />
  </div>
</template>
<style scoped>.chat-page { height:100dvh; display:flex; flex-direction:column; }.chat-page :deep(.conversation) { flex:1; height:0; }</style>
