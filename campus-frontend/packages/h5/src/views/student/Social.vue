<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import QRCode from 'qrcode'
import jsQR from 'jsqr'
import ChatImage from '@shared/components/ChatImage.vue'
import http from '@shared/utils/request'
import { formatDateTime } from '@shared/utils/date'

const route = useRoute()
const router = useRouter()
const userId = localStorage.getItem('userId')
const scope = localStorage.getItem('userType') === 'WORKER' ? '/worker' : '/student'
const mode = computed(() => String(route.params.mode || 'resolve'))
const titles:Record<string,string> = {friends:'校园好友', group:'发起群聊', code:'二维码', scan:'扫一扫', resolve:'校园邀请'}
const title = computed(() => titles[mode.value] || '校园好友')
const keyword = ref('')
const results = ref<any[]>([])
const searched = ref(false)
const requests = ref<any[]>([])
const friends = ref<any[]>([])
const selected = ref<string[]>([])
const groupName = ref('')
const qr = ref('')
const expires = ref('')
const invitation = ref<any>()
const token = ref('')
const busy = ref(false)
const notice = ref('')
const video = ref<HTMLVideoElement>()
const album = ref<HTMLInputElement>()
const active = ref(false)
let stream:MediaStream | undefined
let frame = 0
let cameraGeneration = 0
let generation = 0
let requestId = ''
const sent = ref<Set<string>>(new Set())
const canvas = document.createElement('canvas')
const ctx = canvas.getContext('2d', {willReadFrequently:true})

function back() {
  const from = route.query.from
  router.push(typeof from === 'string' ? scope + '/im/' + encodeURIComponent(from) + '/info' : scope + '/messages')
}
function chat(session:string) { router.push(scope + '/im/' + encodeURIComponent(session)) }
function jump(next:string) { router.push(scope + '/social/' + next) }
function label(person:any) {
  const role = person.userType === 'WORKER' ? '师傅' : '学生'
  return person.personNo ? role + ' · ' + (person.userType === 'WORKER' ? '工号 ' : '学号 ') + person.personNo : role
}
async function act(task:(current:number) => Promise<void>) {
  if (busy.value) return
  const current = generation
  busy.value = true
  notice.value = ''
  try { await task(current) }
  catch (error:any) { if (current === generation) notice.value = error.message || '操作失败，请重试' }
  finally { if (current === generation) busy.value = false }
}
async function loadLists(current:number) {
  const [friendRows, requestRows] = await Promise.all([http.get('/im/friends'), http.get('/im/friend-requests')])
  if (current !== generation) return
  friends.value = friendRows.data.data
  requests.value = requestRows.data.data
  if (mode.value === 'group' && friends.value.some(person => String(person.id) === route.query.member)) selected.value = [String(route.query.member)]
}
function search() {
  return act(async current => {
    const rows = (await http.get('/im/people', {params:{keyword:keyword.value.trim()}})).data.data
    if (current !== generation) return
    results.value = rows
    searched.value = true
  })
}
function request(person:any) {
  return act(async current => {
    await http.post('/im/friends/' + person.id + '/request')
    if (current !== generation) return
    sent.value.add(String(person.id))
    notice.value = '已发送好友申请'
  })
}
function decide(person:any, accepted:boolean) {
  return act(async current => {
    await http.put('/im/friends/' + person.id + '/decision', null, {params:{accepted}})
    if (current === generation) await loadLists(current)
  })
}
function toggle(id:string) {
  selected.value = selected.value.includes(id) ? selected.value.filter(value => value !== id) : [...selected.value, id]
  requestId = ''
}
function createGroup() {
  return act(async current => {
    requestId ||= crypto.randomUUID?.() || String(Date.now()) + '-' + Math.random().toString(36).slice(2)
    const response = await http.post('/im/groups', {name:groupName.value, members:selected.value, requestId})
    if (current === generation) chat(response.data.data)
  })
}
function inviteCode(current:number) {
  return (async () => {
    const {token, expiresAt} = (await http.post('/im/invitations', null, {params:{session:route.query.session || undefined}})).data.data
    const url = new URL('/invite', location.origin)
    url.searchParams.set('code', token)
    const image = await QRCode.toDataURL(url.toString(), {width:520, margin:3})
    if (current !== generation) return
    qr.value = image
    expires.value = expiresAt
  })()
}
function stopCamera() {
  cameraGeneration++
  if (frame) cancelAnimationFrame(frame)
  stream?.getTracks().forEach(track => track.stop())
  stream = undefined
  active.value = false
  if (video.value) video.value.srcObject = null
}
function decode(source:CanvasImageSource, width:number, height:number) {
  if (!width || !height || !ctx) return
  const scale = Math.min(1, 1600 / Math.max(width,height))
  canvas.width = Math.round(width * scale)
  canvas.height = Math.round(height * scale)
  ctx.drawImage(source,0,0,canvas.width,canvas.height)
  const pixels = ctx.getImageData(0,0,canvas.width,canvas.height)
  return jsQR(pixels.data,pixels.width,pixels.height)?.data
}
function scanned(value:string) {
  try {
    const url = new URL(value)
    const code = url.searchParams.get('code')
    if (!['https:','http:'].includes(url.protocol) || url.pathname !== '/invite' || !code || !/^[a-f0-9-]{36}$/.test(code)) throw new Error()
    stopCamera()
    router.push({path:'/invite',query:{code}})
    return true
  } catch {
    notice.value = '请扫描校享云个人名片或群邀请二维码'
    return false
  }
}
async function startCamera() {
  if (active.value) { stopCamera(); return }
  if (!navigator.mediaDevices?.getUserMedia) {
    notice.value = '摄像头扫码需要 HTTPS 或本机地址，可从相册识别'
    return
  }
  const current = ++cameraGeneration
  active.value = true
  notice.value = ''
  try {
    const camera = await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'}}})
    if (current !== cameraGeneration || !video.value) { camera.getTracks().forEach(track => track.stop()); return }
    stream = camera
    video.value.srcObject = camera
    await video.value.play()
    let last = 0
    const read = (now:number) => {
      if (current !== cameraGeneration || !video.value) return
      if (now - last > 180) {
        last = now
        const raw = decode(video.value, video.value.videoWidth, video.value.videoHeight)
        if (raw && scanned(raw)) return
      }
      frame = requestAnimationFrame(read)
    }
    frame = requestAnimationFrame(read)
  } catch {
    if (current !== cameraGeneration) return
    stopCamera()
    notice.value = '无法开启摄像头，请检查权限或从相册识别'
  }
}
async function readAlbum(event:Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  stopCamera()
  await act(async current => {
    const bitmap = await createImageBitmap(file)
    try {
      if (current !== generation) return
      const value = decode(bitmap,bitmap.width,bitmap.height)
      if (!value) { notice.value = '未识别到二维码，请换一张清晰图片'; return }
      scanned(value)
    } finally { bitmap.close() }
  })
}
async function loadInvite(current:number) {
  if (typeof route.query.code !== 'string' || !/^[a-f0-9-]{36}$/.test(route.query.code)) throw new Error('邀请链接无效')
  token.value = route.query.code
  const data = (await http.get('/im/invitations/' + token.value)).data.data
  if (current !== generation) return
  invitation.value = data
  if (data.type === 'person') friends.value = (await http.get('/im/friends')).data.data
}
function join() {
  return act(async current => {
    const data = (await http.post('/im/invitations/' + token.value + '/join')).data.data
    if (current !== generation) return
    if (data.member) chat(data.sessionId)
    else { sent.value.add(data.sessionId); notice.value = '已提交入群申请，等待群主确认' }
  })
}
function refresh() {
  return act(async current => {
    if (mode.value === 'friends' || mode.value === 'group') await loadLists(current)
    else if (mode.value === 'code') await inviteCode(current)
    else if (mode.value === 'resolve') await loadInvite(current)
  })
}
function friendSession(id:any) { return friends.value.find(person => String(person.id) === String(id))?.sessionId }
watch(() => route.fullPath, () => {
  generation++
  stopCamera()
  busy.value = false
  notice.value = ''; qr.value = ''; invitation.value = undefined; requestId = ''
  friends.value = []; requests.value = []; results.value = []; searched.value = false
  selected.value = []; sent.value = new Set()
  keyword.value = ''; groupName.value = ''
  void refresh()
}, {immediate:true})
onUnmounted(() => { generation++; stopCamera() })
</script>

<template>
  <main class="social-page">
    <van-nav-bar :title="title" left-arrow @click-left="back" />
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <p v-if="busy" class="status">处理中…</p>
    <template v-if="mode === 'friends'">
      <section class="card">
        <form class="inline" @submit.prevent="search"><input v-model.trim="keyword" aria-label="好友搜索" placeholder="手机号、学号或工号" minlength="3" maxlength="50" required /><button :disabled="busy">搜索</button></form>
        <p v-if="searched && !results.length">未找到匹配的同校用户</p>
        <div v-for="person in results" :key="person.id" class="person">
          <ChatImage :src="person.avatar" :alt="person.nickname" class="avatar" /><div><strong>{{ person.nickname }}</strong><small>{{ label(person) }}</small></div>
          <button v-if="friendSession(person.id)" @click="chat(friendSession(person.id))">发消息</button>
          <button v-else :disabled="busy || sent.has(String(person.id))" @click="request(person)">{{ sent.has(String(person.id)) ? '已申请' : '添加' }}</button>
        </div>
      </section>
      <section class="card">
        <h2>好友申请</h2><p v-if="!requests.length && !busy">暂无待处理申请</p>
        <div v-for="person in requests" :key="person.id" class="person">
          <ChatImage :src="person.avatar" :alt="person.nickname" class="avatar" /><div><strong>{{ person.nickname }}</strong><small>{{ label(person) }}</small></div>
          <button :disabled="busy" @click="decide(person,true)">同意</button><button class="plain" :disabled="busy" @click="decide(person,false)">拒绝</button>
        </div>
      </section>
      <section class="card">
        <h2>我的好友</h2><p v-if="!friends.length && !busy">添加同校好友后可发消息</p>
        <div v-for="person in friends" :key="person.id" class="person">
          <ChatImage :src="person.avatar" :alt="person.nickname" class="avatar" /><div><strong>{{ person.nickname }}</strong><small>{{ label(person) }}</small></div>
          <button @click="chat(person.sessionId)">发消息</button>
        </div>
      </section>
    </template>
    <form v-else-if="mode === 'group'" class="card" @submit.prevent="createGroup">
      <label for="new-group">群名称</label><input id="new-group" v-model.trim="groupName" maxlength="40" required @input="requestId=''" />
      <h2>选择好友 · {{ selected.length }}/49</h2>
      <p v-if="!friends.length && !busy">请先添加同校好友</p>
      <label v-for="person in friends" :key="person.id" class="person">
        <ChatImage :src="person.avatar" :alt="person.nickname" class="avatar" /><div><strong>{{ person.nickname }}</strong><small>{{ label(person) }}</small></div>
        <input type="checkbox" :checked="selected.includes(String(person.id))" :disabled="busy || (selected.length >= 49 && !selected.includes(String(person.id)))" @change="toggle(String(person.id))" />
      </label>
      <button v-if="friends.length" class="wide" :disabled="busy || !selected.length || !groupName">创建群聊</button><button v-else type="button" @click="jump('friends')">添加好友</button>
    </form>
    <section v-else-if="mode === 'code'" class="card code">
      <h2>{{ route.query.session ? '群邀请二维码' : '我的名片码' }}</h2>
      <template v-if="qr">
        <img :src="qr" alt="校园邀请二维码" /><p>有效期至 {{ formatDateTime(expires) }}</p>
        <a :href="qr" download="校园邀请.png">保存二维码</a>
      </template>
      <button v-else-if="!busy" @click="refresh">重新生成</button>
    </section>
    <section v-else-if="mode === 'scan'" class="card scanner">
      <video v-show="active" ref="video" autoplay muted playsinline aria-label="扫码预览"></video>
      <button @click="startCamera">{{ active ? '关闭摄像头' : '开启摄像头' }}</button>
      <button class="plain" :disabled="busy" @click="album?.click()">从相册识别</button>
      <input ref="album" type="file" accept="image/*" hidden @change="readAlbum" />
    </section>
    <section v-else-if="invitation" class="card code">
      <template v-if="invitation.type === 'group'">
        <h2>{{ invitation.title }}</h2>
        <button v-if="invitation.member" @click="chat(invitation.sessionId)">进入群聊</button>
        <button v-else :disabled="busy || sent.has(invitation.sessionId)" @click="join">{{ sent.has(invitation.sessionId) ? '等待群主审核' : '申请入群' }}</button>
      </template>
      <template v-else>
        <ChatImage v-if="invitation.person.cover" :src="invitation.person.cover" alt="个人封面" class="cover" />
        <ChatImage :src="invitation.person.avatar" :alt="invitation.person.nickname" class="profile-avatar" />
        <h2>{{ invitation.person.nickname }}</h2><p>{{ label(invitation.person) }}</p>
        <p v-if="String(invitation.person.id) === userId">这是你的个人名片</p>
        <button v-else-if="friendSession(invitation.person.id)" @click="chat(friendSession(invitation.person.id))">发消息</button>
        <button v-else :disabled="busy || sent.has(String(invitation.person.id))" @click="request(invitation.person)">{{ sent.has(String(invitation.person.id)) ? '已申请' : '申请添加好友' }}</button>
      </template>
    </section>
  </main>
</template>

<style scoped>
.social-page{min-height:100dvh;background:#f1f4f3;color:#233532;max-width:760px;margin:auto}
.card{background:white;margin:13px 14px;padding:16px;border-radius:13px}.card h2{font-size:16px;margin:0 0 12px}.card p,.status{color:#657971;font-size:13px}.status,.notice{margin:13px 16px}.notice{color:#826022}
.inline{display:flex;gap:8px}.inline input{flex:1;min-width:0}.card input:not([type=checkbox]):not([type=file]){padding:10px;border:1px solid #cedbd6;border-radius:8px;font:inherit;color:inherit}.card label[for]{display:block;margin-bottom:8px}#new-group{margin-bottom:20px;width:100%;box-sizing:border-box}
.card button,.card a{border:0;border-radius:8px;padding:9px 13px;background:#117e78;color:white;white-space:nowrap;text-decoration:none;font-size:13px}.card button:disabled{opacity:.5}.card .plain{background:#eaf1ef;color:#245d50}
.person{display:flex;align-items:center;gap:9px;padding:12px 0;border-bottom:1px solid #edf1ef}.person:last-child{border-bottom:0}.person div{min-width:0;flex:1;overflow-wrap:anywhere}.person small{display:block;color:#71857e;margin-top:5px}.person input{accent-color:#117e78}.avatar{width:42px;height:42px;border-radius:8px;object-fit:cover}.wide{margin-top:12px;width:100%}
.code,.scanner{text-align:center}.code>img:not(.cover):not(.profile-avatar){display:block;width:min(100%,260px);margin:auto}.code a{display:inline-block}.cover{width:100%;max-height:180px;object-fit:cover;border-radius:8px;margin-bottom:12px}.profile-avatar{display:grid;width:68px;height:68px;border-radius:10px;object-fit:cover;margin:0 auto 12px}
.scanner video{width:100%;max-height:55vh;background:#142821;border-radius:10px;margin-bottom:12px}.scanner button{margin:4px}
</style>
