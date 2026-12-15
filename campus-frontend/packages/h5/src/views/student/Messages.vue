<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import ChatImage from '@shared/components/ChatImage.vue'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
const router = useRouter()
const worker = useRoute().path.startsWith('/worker')
const menu = ref(false)
const scope = worker ? '/worker' : '/student'
const actions = [
  {mode:'friends', label:'添加好友', icon:'friends-o'},
  {mode:'group', label:'发起群聊', icon:'chat-o'},
  {mode:'scan', label:'扫一扫', icon:'scan'},
  {mode:'code', label:'我的二维码', icon:'qr'},
]
function social(mode:string) { menu.value = false; router.push(scope + '/social/' + mode) }
const sessions = ref<any[]>([])
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const error = ref('')
let timer:ReturnType<typeof setInterval> | undefined
const icons:Record<string,string> = {orders:'orders-o',support:'service-o',coupons:'coupon-o',school:'friends-o',order:'user-o',maintenance:'setting-o'}
async function load(reset=false, silent=false) {
  if (loading.value) return
  loading.value = true
  try {
    const rows = (await http.get('/im/sessions', {params:{page:reset ? 1 : page.value,size:30}})).data.data || []
    if (reset) sessions.value = rows
    else {
      const all = new Map(sessions.value.map(item => [item.sessionId,item]))
      for (const row of rows) all.set(row.sessionId,row)
      sessions.value = [...all.values()]
    }
    page.value = reset ? 2 : page.value+1
    finished.value = rows.length < 30
    error.value = ''
  } catch (failure:any) { error.value = failure.message || '消息列表加载失败'; if (!silent) showFailToast(error.value) }
  finally { loading.value = false }
}
onMounted(async () => { await load(true); timer = setInterval(() => { if (page.value === 2) load(true,true) },10000) })
onUnmounted(() => { if (timer) clearInterval(timer) })
function time(value:string) { return formatDateTime(value) }
</script>
<template>
  <div class="messages-page">
    <van-nav-bar title="消息" :left-arrow="worker" @click-left="router.push('/worker')" >
      <template #right><button class="open-menu" aria-label="消息操作" :aria-expanded="menu" @click="menu=!menu"><van-icon name="add-o" size="24" /></button></template>
    </van-nav-bar>
    <template v-if="menu"><button class="menu-mask" aria-label="关闭菜单" @click="menu=false"></button><div class="menu"><button v-for="action in actions" :key="action.mode" :aria-label="action.label" @click="social(action.mode)"><van-icon :name="action.icon" size="18" />{{ action.label }}</button></div></template>
    <p v-if="error" class="error">{{ error }}</p>
    <button v-for="session in sessions" :key="session.sessionId" class="session" :class="{ pinned:session.pinned }" @click="router.push((worker ? '/worker/im/' : '/student/im/') + session.sessionId)">
      <span class="avatar" :class="session.type"><ChatImage v-if="session.contact" :src="session.contact.avatar" :alt="session.title" />
        <van-icon v-else :name="icons[session.type] || 'chat-o'" size="25" />
        <span v-if="Number(session.unread) > 0" class="unread-badge" :class="{dot:session.muted}" :aria-label="session.unread + ' 条未读消息'">{{ session.muted ? '' : session.unread }}</span></span>
      <span class="info"><strong>{{ session.title }}</strong><small>{{ session.lastMessage || (session.readOnly ? '暂无通知' : session.type === 'support' ? '本校管理员为你解答' : session.type === 'school' ? '接收本校信息与咨询' : '点击开始沟通') }}</small></span>
      <span class="meta"><time>{{ time(session.updatedAt) }}</time><van-icon v-if="session.muted" name="bell" aria-label="消息免打扰" /></span>
    </button>
    <van-empty v-if="!loading && !sessions.length" description="暂无会话" />
    <van-button v-if="!finished" block :loading="loading" @click="load()">加载更多会话</van-button>
  </div>
</template>
<style scoped>
.messages-page { max-width:760px; margin:auto; }.session { width:100%; border:0; background:#fff; display:flex; gap:13px; padding:20px 18px; align-items:center; text-align:left; color:inherit; border-bottom:1px solid #f0f4f4; }
.session.pinned { background:#edf2f1; }
.avatar { width:50px; height:50px; border-radius:15px; display:grid; place-items:center; flex-shrink:0; background:#e4eeed; color:#387b76; }.orders{background:#e8eef9;color:#5976b4}.coupons{background:#fcf0dd;color:#a87727}.school{background:#e8efe4;color:#638351}
.avatar{position:relative}.unread-badge{position:absolute;top:-6px;right:-7px;min-width:20px;height:20px;padding:0 5px;display:grid;place-items:center;border:2px solid #fff;border-radius:12px;background:#ee4c4f;color:#fff;font-size:11px;font-weight:600;line-height:16px;font-variant-numeric:tabular-nums}
.info { min-width:0; flex:1; display:flex; flex-direction:column; gap:9px; }.info strong { font-size:15px; }.info small { overflow:hidden; white-space:nowrap; text-overflow:ellipsis; font-size:12px; color:#829096; }
.meta { display:flex; align-items:flex-end; flex-direction:column; gap:13px; } time { font-size:10px; color:#9aa5aa; }.error{padding:12px;color:#a64e25}
.messages-page{position:relative}.open-menu{display:grid;place-items:center;width:44px;height:44px;border:0;background:none;color:#25463c;padding:0}.menu-mask{position:fixed;inset:0;z-index:4;border:0;background:transparent}.menu{position:absolute;z-index:5;top:48px;right:12px;border-radius:11px;background:#23332e;box-shadow:0 4px 20px #152c252f;min-width:152px;overflow:hidden}.menu button{display:flex;gap:10px;align-items:center;width:100%;padding:13px 16px;border:0;border-bottom:1px solid #ffffff18;background:none;color:#fff;text-align:left}.avatar :deep(img),.avatar :deep(.image-fallback){width:100%;height:100%;object-fit:cover;border-radius:inherit}.unread-badge.dot{min-width:11px;width:11px;height:11px;padding:0;top:-2px;right:-2px}.meta{color:#829096}
</style>
