<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'
const router = useRouter()
const worker = useRoute().path.startsWith('/worker')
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
    finished.value = rows.filter((item:any) => !['orders','support','coupons','school'].includes(item.type)).length < 30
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
    <van-nav-bar title="消息" :left-arrow="worker" @click-left="router.push('/worker')" right-text="刷新" @click-right="load(true)" />
    <p v-if="error" class="error">{{ error }}</p>
    <button v-for="session in sessions" :key="session.sessionId" class="session" @click="router.push((worker ? '/worker/im/' : '/student/im/') + session.sessionId)">
      <span class="avatar" :class="session.type"><van-icon :name="icons[session.type] || 'chat-o'" size="25" /><span v-if="Number(session.unread) > 0" class="unread-badge" :aria-label="session.unread + ' 条未读消息'">{{ session.unread }}</span></span>
      <span class="info"><strong>{{ session.title }}</strong><small>{{ session.lastMessage || (session.readOnly ? '暂无通知' : session.type === 'support' ? '本校管理员为你解答' : session.type === 'school' ? '接收本校信息与咨询' : '点击开始沟通') }}</small></span>
      <span class="meta"><time>{{ time(session.updatedAt) }}</time></span>
    </button>
    <van-empty v-if="!loading && !sessions.length" description="暂无会话，可从工单详情联系学生" />
    <van-button v-if="!finished" block :loading="loading" @click="load()">加载更多会话</van-button>
  </div>
</template>
<style scoped>
.messages-page { max-width:760px; margin:auto; }.session { width:100%; border:0; background:#fff; display:flex; gap:13px; padding:20px 18px; align-items:center; text-align:left; color:inherit; border-bottom:1px solid #f0f4f4; }
.avatar { width:50px; height:50px; border-radius:15px; display:grid; place-items:center; flex-shrink:0; background:#e4eeed; color:#387b76; }.orders{background:#e8eef9;color:#5976b4}.coupons{background:#fcf0dd;color:#a87727}.school{background:#e8efe4;color:#638351}
.avatar{position:relative}.unread-badge{position:absolute;top:-6px;right:-7px;min-width:20px;height:20px;padding:0 5px;display:grid;place-items:center;border:2px solid #fff;border-radius:12px;background:#ee4c4f;color:#fff;font-size:11px;font-weight:600;line-height:16px;font-variant-numeric:tabular-nums}
.info { min-width:0; flex:1; display:flex; flex-direction:column; gap:9px; }.info strong { font-size:15px; }.info small { overflow:hidden; white-space:nowrap; text-overflow:ellipsis; font-size:12px; color:#829096; }
.meta { display:flex; align-items:flex-end; flex-direction:column; gap:13px; } time { font-size:10px; color:#9aa5aa; }.error{padding:12px;color:#a64e25}
</style>
