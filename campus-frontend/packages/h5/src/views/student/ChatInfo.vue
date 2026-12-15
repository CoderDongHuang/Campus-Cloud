<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'

const route = useRoute()
const router = useRouter()
const base = computed(() => (route.path.startsWith('/worker') ? '/worker/im/' : '/student/im/') + encodeURIComponent(String(route.params.sessionId)))
const contactPage = computed(() => route.path.endsWith('/contact'))
const session = ref<any>({})
const avatar = ref('')
const busy = ref(false)
let objectUrl = ''
async function load() {
  try {
    session.value = (await http.get('/im/sessions/' + encodeURIComponent(String(route.params.sessionId)))).data.data
    const url = session.value.contact?.avatar || ''
    if (url.startsWith('https://') || url.startsWith('http://')) avatar.value = url
    else if (url.startsWith('/api/v1/file/')) {
      try { objectUrl = URL.createObjectURL((await http.get(url, { responseType:'blob' })).data); avatar.value = objectUrl }
      catch { avatar.value = '' }
    }
  } catch (error:any) { showFailToast(error.message || '聊天信息加载失败') }
}
async function pin(value:boolean) {
  busy.value = true
  try { await http.put('/im/sessions/' + encodeURIComponent(String(route.params.sessionId)) + '/pin', null, { params:{ pinned:value } }); session.value.pinned = value }
  catch (error:any) { showFailToast(error.message || '设置失败') }
  finally { busy.value = false }
}
async function remove() {
  try {
    await showConfirmDialog({ title:'删除会话', message:'从你的消息列表删除此会话，对方的会话和消息不会受影响。' })
    busy.value = true
    await http.delete('/im/sessions/' + encodeURIComponent(String(route.params.sessionId)))
    showSuccessToast('会话已删除')
    await router.replace(route.path.startsWith('/worker') ? '/worker/messages' : '/student/messages')
  } catch (error:any) { if (error !== 'cancel' && error !== 'close') showFailToast(error.message || '删除失败') }
  finally { busy.value = false }
}
onMounted(load)
onUnmounted(() => { if (objectUrl) URL.revokeObjectURL(objectUrl) })
</script>
<template>
  <main class="page">
    <van-nav-bar :title="contactPage ? '联系人资料' : '聊天信息'" left-arrow @click-left="router.push(contactPage ? base + '/info' : base)" />
    <template v-if="contactPage">
      <div v-if="session.contact" class="profile"><img v-if="avatar" :src="avatar" alt="联系人头像" /><van-icon v-else name="contact" size="64" /><h2>{{ session.contact.nickname || '校园用户' }}</h2><p>{{ session.contact.userType === 'WORKER' ? '师傅' : session.contact.userType === 'STUDENT' ? '学生' : '校园用户' }}</p><a v-if="session.contact.phone" :href="'tel:' + session.contact.phone">{{ session.contact.phone }}</a></div>
      <div v-else class="profile"><van-icon name="service-o" size="64" /><h2>{{ session.title }}</h2><p>校园服务</p></div>
    </template>
    <template v-else>
      <button v-if="session.contact" class="person" @click="router.push(base + '/contact')"><img v-if="avatar" :src="avatar" alt="联系人头像" /><van-icon v-else name="contact" size="52" /><span>{{ session.contact.nickname || '联系人' }}</span></button>
      <button v-else class="person" @click="router.push(base + '/contact')"><van-icon name="service-o" size="52" /><span>{{ session.title }}</span></button>
      <van-cell center title="置顶聊天"><template #right-icon><van-switch :model-value="!!session.pinned" :disabled="busy" size="24" @update:model-value="pin" /></template></van-cell>
      <van-cell title="删除会话" is-link :clickable="!busy" @click="remove" />
    </template>
  </main>
</template>
<style scoped>
.page{min-height:100dvh;background:#f4f6f5}.person{display:flex;flex-direction:column;align-items:center;gap:8px;width:100%;border:0;background:#fff;padding:24px;color:#303e3b}.person img,.profile img{width:64px;height:64px;object-fit:cover;border-radius:8px}.profile{margin-top:12px;background:#fff;padding:32px;text-align:center}.profile h2{font-size:19px}.profile p{color:#718189}.profile a{color:#117e78}
</style>
