<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import ChatImage from './ChatImage.vue'
import http from '../utils/request'
import { formatDateTime } from '../utils/date'

const props = defineProps<{ sessionId:string; contactPage?:boolean; contactId?:string; admin?:boolean }>()
const emit = defineEmits<{ back:[]; removed:[]; contact:[id?:string]; social:[mode:string, session?:string] }>()
const session = ref<any>(null)
const busy = ref(false)
const notice = ref('')
const mode = ref('')
const keyword = ref('')
const history = ref<any[]>([])
const searched = ref(false)
const historyPage = ref(1)
const more = ref(false)
const reason = ref('')
const name = ref('')
const friends = ref<any[]>([])
const target = ref('')
const nextAction = ref('')
const userId = localStorage.getItem('userId')
const endpoint = computed(() => '/im/sessions/' + encodeURIComponent(props.sessionId))
const people = computed(() => session.value?.members || (session.value?.contact ? [session.value.contact] : []))
const owner = computed(() => session.value?.type === 'group' && String(session.value.ownerId) === userId)
const person = computed(() => props.contactId
  ? people.value.find((member:any) => String(member.id) === props.contactId)
  : session.value?.contact)
const backgrounds = [
  {label:'默认', value:''}, {label:'灰白', value:'#f2f5f6'}, {label:'浅绿', value:'#e9f2ec'},
  {label:'浅紫', value:'#ececfa'}, {label:'暖橙', value:'#fff1e7'},
]
let reportId = ''
function select(value:string) { mode.value = value; notice.value = '' }
async function load() {
  const path = endpoint.value
  const data = (await http.get(path)).data.data
  if (path !== endpoint.value) return
  session.value = data
  name.value = data.title
}
async function act(task:() => Promise<void>) {
  if (busy.value) return
  busy.value = true
  notice.value = ''
  try { await task() }
  catch (failure:any) { notice.value = failure.message || '操作失败，请重试' }
  finally { busy.value = false }
}
watch(() => props.sessionId, () => { session.value = null; select(''); void act(load) }, {immediate:true})
function configure(key:string, value:boolean|string) {
  return act(async () => {
    await http.put(endpoint.value + '/preferences', {[key]:value})
    session.value[key] = value
    if (key === 'background' && mode.value === 'background') mode.value = ''
  })
}
function pin(value:boolean) {
  return act(async () => {
    await http.put(endpoint.value + '/pin', null, {params:{pinned:value}})
    session.value.pinned = value
  })
}
function search(reset = true) {
  if (!keyword.value.trim()) return
  return act(async () => {
    const page = reset ? 1 : historyPage.value + 1
    const rows = (await http.get(endpoint.value + '/search', {params:{keyword:keyword.value.trim(),page,size:20}})).data.data
    history.value = reset ? rows : [...history.value, ...rows]
    historyPage.value = page
    searched.value = true
    more.value = rows.length === 20
  })
}
function confirm(action:string, who?:string) {
  nextAction.value = action
  target.value = who || ''
  select('confirm')
}
const confirmations:Record<string,string> = {
  clear:'清空你在此会话中的全部聊天记录？其他成员的记录仍可查看。',
  hide:'从你的消息列表移除此会话？收到新消息后会重新出现。',
  remove:'将该成员移出群聊？',
  transfer:'将群主权限转让给该成员？',
  leave:'退出此群聊？',
  dissolve:'解散群聊？所有成员将无法进入。',
}
function group(action:string, body:Record<string,string> = {}) {
  return http.post('/im/groups/' + encodeURIComponent(props.sessionId) + '/' + action, body)
}
function applyConfirmation() {
  return act(async () => {
    const action = nextAction.value
    if (action === 'clear') {
      await http.post(endpoint.value + '/clear')
      history.value = []
      notice.value = '已清空聊天记录'
    } else if (action === 'hide') {
      await http.delete(endpoint.value)
      emit('removed')
    } else {
      await group(action, target.value ? {target:target.value} : {})
      if (action === 'leave' || action === 'dissolve') emit('removed')
      else await load()
    }
    mode.value = ''
  })
}
function report() {
  return act(async () => {
    reportId ||= crypto.randomUUID()
    await http.post(endpoint.value + '/report', {reason:reason.value.trim(), requestId:reportId})
    reportId = ''
    reason.value = ''
    mode.value = ''
    notice.value = '投诉已提交至本校管理员'
  })
}
function addPeople() {
  if (!owner.value) { emit('social', 'group', session.value.contact?.id); return }
  return act(async () => {
    const rows = (await http.get('/im/friends')).data.data
    friends.value = rows.filter((row:any) => !people.value.some((member:any) => String(member.id) === String(row.id)))
    select('add')
  })
}
function changeGroup(action:string, body:Record<string,string>) {
  return act(async () => {
    await group(action, body)
    await load()
    if (mode.value === 'add') friends.value = friends.value.filter(friend => String(friend.id) !== body.target)
    else mode.value = ''
  })
}
</script>

<template>
  <section class="chat-settings" :aria-label="contactPage ? '联系人资料' : '聊天信息'">
    <header><button aria-label="返回" @click="emit('back')">‹</button><strong>{{ contactPage ? '联系人资料' : '聊天信息' }}</strong></header>
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <button v-if="!session && notice" class="setting" @click="act(load)">重新加载</button>
    <p v-else-if="!session" class="notice">正在加载…</p>
    <template v-else-if="contactPage">
      <div class="profile">
        <ChatImage v-if="person?.cover" :src="person.cover" alt="个人封面" class="cover" />
        <ChatImage :src="person?.avatar" :alt="person?.nickname || session.title" class="profile-avatar" />
        <h2>{{ person?.nickname || session.title }}</h2>
        <p>{{ person?.userType === 'WORKER' ? '师傅' : person?.userType === 'STUDENT' ? '学生' : '校园服务' }}</p>
        <p v-if="person?.personNo">{{ person.userType === 'WORKER' ? '工号' : '学号' }} {{ person.personNo }}</p>
        <a v-if="person?.phone" :href="'tel:' + person.phone">{{ person.phone }}</a>
      </div>
    </template>
    <template v-else>
      <div v-if="!session.readOnly" class="people">
        <button v-for="member in people" :key="member.id" @click="emit('contact', String(member.id))"><ChatImage :src="member.avatar" :alt="member.nickname" /><span>{{ member.nickname }}</span></button>
        <button v-if="!people.length && session.type !== 'group'" @click="emit('contact')"><ChatImage :alt="session.title" /><span>{{ session.title }}</span></button>
        <button v-if="owner || session.type === 'friend'" @click="addPeople"><span class="add">＋</span><span>添加成员</span></button>
      </div>
      <div class="settings-block">
        <button class="setting" @click="select('search')">查找聊天记录 <span>›</span></button>
        <label class="setting">消息免打扰 <input type="checkbox" role="switch" :checked="session.muted" :disabled="busy" @change="configure('muted', ($event.target as HTMLInputElement).checked)" /></label>
        <label class="setting">置顶聊天 <input type="checkbox" role="switch" :checked="session.pinned" :disabled="busy" @change="pin(($event.target as HTMLInputElement).checked)" /></label>
        <button class="setting" @click="select('background')">设置聊天背景 <span>›</span></button>
      </div>
      <div v-if="session.type === 'group'" class="settings-block">
        <button v-if="owner" class="setting" @click="select('rename')">群名称 <span>{{ session.title }} ›</span></button>
        <button v-if="owner" class="setting" @click="emit('social', 'code', sessionId)">群邀请二维码 <span>›</span></button>
        <button v-if="owner" class="setting" @click="select('members')">群成员与入群申请 <span>›</span></button>
        <button class="setting danger" @click="confirm(owner ? 'dissolve' : 'leave')">{{ owner ? '解散群聊' : '退出群聊' }}</button>
      </div>
      <div class="settings-block">
        <button class="setting" @click="confirm('clear')">清空聊天记录 <span>›</span></button>
        <button v-if="!admin && !session.readOnly" class="setting" @click="select('report')">投诉 <span>›</span></button>
        <button class="setting danger" @click="confirm('hide')">删除会话 <span>›</span></button>
      </div>
      <div v-if="session.supportHistory?.length" class="settings-block content">
        <strong>历史人工服务</strong>
        <p v-for="item in session.supportHistory" :key="item.id">{{ formatDateTime(item.endedAt) }} · {{ item.score ? item.score + ' 分' : '未评价' }}</p>
      </div>
      <div v-if="mode" class="sheet-backdrop" @click.self="select('')">
        <section class="sheet" role="dialog" aria-label="聊天设置">
          <button class="close" aria-label="关闭设置" @click="select('')">×</button>
          <p v-if="notice" class="notice" role="status">{{ notice }}</p>
          <template v-if="mode === 'search'">
            <h3>查找聊天记录</h3>
            <form class="inline" @submit.prevent="search()"><input v-model="keyword" aria-label="聊天关键词" placeholder="输入关键词" maxlength="100" required /><button :disabled="busy">搜索</button></form>
            <p v-if="searched && !history.length">未找到聊天记录</p>
            <article v-for="message in history" :key="message.id"><small>{{ formatDateTime(message.createdAt) }}</small><ChatImage v-if="message.msgType === 'IMAGE'" :src="message.content" alt="聊天图片" class="result-image" /><p v-else>{{ message.content }}</p></article>
            <button v-if="more" :disabled="busy" @click="search(false)">更多记录</button>
          </template>
          <template v-else-if="mode === 'background'">
            <h3>聊天背景</h3>
            <div class="inline swatches"><button v-for="choice in backgrounds" :key="choice.label" :style="{background:choice.value || '#fff'}" :aria-pressed="(session.background || '') === choice.value" :disabled="busy" @click="configure('background', choice.value)">{{ choice.label }}</button></div>
          </template>
          <form v-else-if="mode === 'report'" @submit.prevent="report">
            <h3>投诉会话</h3><textarea v-model="reason" placeholder="说明遇到的问题" aria-label="投诉原因" required maxlength="1000" @input="reportId=''" /><button :disabled="busy || !reason.trim()">提交投诉</button>
          </form>
          <form v-else-if="mode === 'rename'" @submit.prevent="changeGroup('rename', {name})">
            <h3>修改群名称</h3><div class="inline"><input v-model="name" aria-label="群名称" maxlength="40" required /><button :disabled="busy || !name.trim()">保存</button></div>
          </form>
          <template v-else-if="mode === 'members'">
            <h3>群成员与入群申请</h3>
            <div v-for="member in people.filter((row:any) => String(row.id) !== userId)" :key="member.id" class="inline row"><span>{{ member.nickname }}</span><button @click="confirm('transfer', String(member.id))">转让群主</button><button @click="confirm('remove', String(member.id))">移出</button></div>
            <p v-if="!session.joinRequests?.length">暂无入群申请</p>
            <div v-for="member in session.joinRequests" :key="member.id" class="inline row"><span>{{ member.nickname }}</span><button :disabled="busy" @click="changeGroup('approve', {target:String(member.id)})">同意</button><button :disabled="busy" @click="changeGroup('reject', {target:String(member.id)})">拒绝</button></div>
          </template>
          <template v-else-if="mode === 'add'">
            <h3>添加好友入群</h3><p v-if="!friends.length">暂无可添加的好友，可分享群邀请二维码</p>
            <div v-for="friend in friends" :key="friend.id" class="inline row"><span>{{ friend.nickname }}</span><button :disabled="busy" @click="changeGroup('add', {target:String(friend.id)})">添加</button></div>
          </template>
          <template v-else-if="mode === 'confirm'">
            <h3>{{ confirmations[nextAction] }}</h3><button class="danger" :disabled="busy" @click="applyConfirmation">确认</button>
          </template>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.chat-settings { height:100%; overflow:auto; color:#233532; background:#f2f4f4; }
header { display:flex; align-items:center; gap:8px; background:#fff; min-height:52px; }
header button { width:44px; height:44px; border:0; background:none; color:inherit; font-size:27px; }
.people { display:grid; grid-template-columns:repeat(auto-fill,minmax(68px,1fr)); gap:16px 8px; padding:20px 16px; background:#fff; }
.people button { display:grid; justify-items:center; gap:6px; min-width:0; border:0; background:none; color:inherit; font-size:12px; }
.people button>span:last-child { max-width:100%; overflow:hidden; white-space:nowrap; text-overflow:ellipsis; }
.people :deep(img),.people :deep(.image-fallback),.add { width:48px; height:48px; border-radius:8px; object-fit:cover; }
.add { display:grid; place-items:center; border:1px dashed #8aa49b; font-size:24px; color:#587b70; }
.settings-block { background:white; margin-top:10px; }
.setting { display:flex; justify-content:space-between; align-items:center; width:100%; min-height:49px; padding:12px 18px; text-align:left; font:inherit; color:inherit; border:0; border-bottom:1px solid #edf0ef; background:#fff; }
.setting>span { color:#667d74; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; margin-left:12px; }
.setting input { appearance:none; width:37px; height:21px; border-radius:20px; background:#cad4d1; position:relative; margin:0; }
.setting input:checked { background:#117e78; }
.setting input::before { position:absolute; content:''; width:17px; height:17px; left:2px; top:2px; background:#fff; border-radius:50%; }
.setting input:checked::before { left:18px; }
.profile { display:grid; justify-items:center; background:#fff; padding:24px; text-align:center; }
.profile :deep(.cover) { width:100%; max-height:200px; object-fit:cover; margin-bottom:14px; border-radius:10px; }
.profile :deep(.profile-avatar) { width:72px; height:72px; border-radius:12px; object-fit:cover; }
.profile h2 { font-size:20px; margin:12px 0 0; }.profile p { margin:8px 0; }.profile a { color:#117e78; }
.notice,.content { padding:12px 18px; }.notice { color:#725221; }
.sheet-backdrop { position:fixed; z-index:2000; inset:0; display:grid; place-items:center; padding:16px; background:#14282177; }
.sheet { position:relative; width:min(100%,440px); max-height:75dvh; overflow:auto; padding:22px; border-radius:15px; background:#fff; box-sizing:border-box; }
.sheet h3 { margin:0 27px 15px 0; }.sheet button { border:0; background:#e6f0ec; color:#145d52; padding:8px 10px; border-radius:7px; }.sheet .close { position:absolute; right:10px; top:8px; background:none; font-size:22px; }.sheet button:disabled { opacity:.5; }
.sheet input,.sheet textarea { box-sizing:border-box; padding:9px; border:1px solid #cadbd4; border-radius:7px; min-width:0; font:inherit; }.sheet textarea { display:block; width:100%; margin-bottom:10px; min-height:86px; }
.inline { display:flex; align-items:center; gap:7px; }.inline input,.inline span { flex:1; }.swatches { flex-wrap:wrap; }.swatches button { border:1px solid #c8d7d2; }.swatches [aria-pressed=true] { border-color:#117e78; }
.row,.sheet article { border-bottom:1px solid #edf0ef; padding:9px 0; overflow-wrap:anywhere; }.sheet p { margin:8px 0; }.sheet .result-image { display:block; max-width:150px; margin-top:6px; }
.danger,.sheet .danger { color:#a53137; }
</style>
