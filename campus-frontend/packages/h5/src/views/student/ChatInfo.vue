<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ConversationSettings from '@shared/components/ConversationSettings.vue'

const route = useRoute()
const router = useRouter()
const scope = computed(() => route.path.startsWith('/worker') ? '/worker' : '/student')
const session = computed(() => String(route.params.sessionId))
const base = computed(() => scope.value + '/im/' + encodeURIComponent(session.value))
const contactPage = computed(() => route.path.endsWith('/contact'))
function social(mode:string, related?:string) {
  router.push({path:scope.value + '/social/' + mode, query:{...(related ? {[mode === 'group' ? 'member' : 'session']:related} : {}), from:session.value}})
}
</script>

<template>
  <ConversationSettings class="page" :session-id="session" :contact-page="contactPage" :contact-id="typeof route.query.id === 'string' ? route.query.id : undefined"
    @back="router.push(contactPage ? base + '/info' : base)"
    @removed="router.replace(scope + '/messages')"
    @contact="id => router.push({path:base + '/contact', query:id ? {id} : {}})" @social="social" />
</template>

<style scoped>.page { min-height:100dvh; }</style>
