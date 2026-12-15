<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import { appUrl } from '@shared/utils/navigation'
import ImageCropper from '@/components/ImageCropper.vue'
import ServiceFeedback from '@/views/worker/ServiceFeedback.vue'
import Skills from '@/views/worker/Skills.vue'
import PayoutAccounts from '@/components/PayoutAccounts.vue'
import PasswordInput from '@shared/components/PasswordInput.vue'
const worker = useRoute().path.startsWith('/worker')
const profile = ref<any>({})
const school = ref<any>(null)
const avatar = ref('')
const cover = ref('')
const editing = ref(false)
const phoneEditing = ref(false)
const passwordEditing = ref(false)
const nickname = ref('')
const phone = ref('')
const code = ref('')
const password = ref('')
const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const busy = ref(false)
const smsBusy = ref(false)
const smsHint = ref('')
const error = ref('')
const rating = ref<any>({ avgRating: 0 })
const uploadBusy = ref(false)
const avatarInput = ref<HTMLInputElement>()
const coverInput = ref<HTMLInputElement>()
const urls = new Set<string>()
const cropFile = ref<File>()
const cropError = ref('')
const cropKind = ref<'avatar'|'cover'>('avatar')
const cropRatio = ref(1)
const coverElement = ref<HTMLElement>()
async function image(url:string) {
  if (!url) return ''
  if (/^https?:\/\//.test(url)) return url
  if (!url.startsWith('/api/v1/file/')) return ''
  const response = await http.get(url,{responseType:'blob'})
  const objectUrl = URL.createObjectURL(response.data)
  urls.add(objectUrl)
  return objectUrl
}
async function load() {
  try {
    profile.value = (await http.get('/auth/profile')).data.data
    nickname.value = profile.value.nickname
    avatar.value = await image(profile.value.avatar)
    cover.value = await image(profile.value.cover)
    error.value = ''
  } catch (failure:any) { error.value = failure.message || '账户资料加载失败'; showFailToast(error.value) }
  if (worker) { try { rating.value = (await http.get(`/review/worker/${localStorage.getItem('userId')}/rating`)).data.data || { avgRating:0 } } catch {} }
  if (!worker) {
    try { school.value = (await http.get('/user/school/profile')).data.data }
    catch (failure:any) { showFailToast(failure.message || '学校资料加载失败') }
  }
}
function logout() {
  for (const key of ['accessToken','refreshToken','userId','userType','nickname']) localStorage.removeItem(key)
  window.location.assign(appUrl('admin','/login').toString())
}
async function upload(kind:'avatar'|'cover',event:Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || uploadBusy.value) return
  if (!['image/png','image/jpeg','image/webp'].includes(file.type) || file.size > 10*1024*1024) {
    input.value = ''; return showFailToast('请选择不超过 10MB 的 PNG、JPEG 或 WebP 图片')
  }
  input.value = ''
  cropError.value = ''
  cropKind.value = kind
  cropRatio.value = kind === 'avatar' ? 1 : (coverElement.value!.clientWidth / coverElement.value!.clientHeight)
  cropFile.value = file
}
async function saveImage(kind:'avatar'|'cover',file:File) {
  if (uploadBusy.value) return
  cropError.value = ''
  uploadBusy.value = true
  try {
    const bitmap = await createImageBitmap(file)
    bitmap.close()
    const form = new FormData()
    form.append('file',file)
    const url = (await http.post('/file/upload',form)).data.data
    await http.put('/auth/profile',{[kind]:url})
    profile.value[kind] = url
    const preview = await image(url)
    const previous = kind === 'avatar' ? avatar.value : cover.value
    if (previous) { URL.revokeObjectURL(previous); urls.delete(previous) }
    if (kind === 'avatar') avatar.value = preview
    else cover.value = preview
    cropFile.value = undefined
    showSuccessToast(kind === 'avatar' ? '头像已保存' : '封面已保存')
  } catch (failure:any) {
    const message = failure.message || '图片上传失败'
    cropError.value = message
  }
  finally { uploadBusy.value = false }
}
async function saveNickname() {
  if (!nickname.value.trim()) return showFailToast('请填写昵称')
  busy.value = true
  try { await http.put('/auth/profile',{nickname:nickname.value.trim()}); profile.value.nickname=nickname.value.trim(); localStorage.setItem('nickname',profile.value.nickname); editing.value=false; showSuccessToast('昵称已保存') }
  catch (failure:any) { showFailToast(failure.message || '保存失败') }
  finally { busy.value=false }
}
async function sendCode() {
  if (!/^1[3-9]\d{9}$/.test(phone.value)) return showFailToast('请填写有效的新手机号')
  smsBusy.value = true
  try {
    const data = (await http.post('/auth/sms/send',{phone:phone.value})).data.data
    smsHint.value = data?.demoCode ? '短信验证码：' + data.demoCode : '验证码已发送，请查收短信'
    showSuccessToast('验证码已发送')
  } catch (failure:any) { showFailToast(failure.message || '验证码发送失败') }
  finally { smsBusy.value = false }
}
async function savePhone() {
  busy.value = true
  try { await http.put('/auth/phone',{phone:phone.value,code:code.value,password:password.value}); profile.value.phone=phone.value; phoneEditing.value=false; password.value='';code.value='';smsHint.value='';showSuccessToast('手机号已修改') }
  catch (failure:any) { showFailToast(failure.message || '手机号修改失败') }
  finally { busy.value=false }
}
async function savePassword() {
  if (newPassword.value !== confirmPassword.value) return showFailToast('两次新密码输入不一致')
  if (newPassword.value.length < 8 || new TextEncoder().encode(newPassword.value).length > 72) return showFailToast('新密码至少 8 个字符且不超过 72 字节')
  busy.value = true
  try { await http.put('/auth/password',{oldPassword:oldPassword.value,newPassword:newPassword.value}); showSuccessToast('密码已修改，请重新登录'); logout() }
  catch (failure:any) { showFailToast(failure.message || '密码修改失败') }
  finally { busy.value=false }
}
onMounted(load)
onUnmounted(() => { for (const url of urls) URL.revokeObjectURL(url) })
</script>
<template>
  <div class="profile-page">
    <ImageCropper v-if="cropFile" :file="cropFile" :kind="cropKind" :aspect-ratio="cropRatio" :saving="uploadBusy" :error="cropError" @cancel="cropFile=undefined" @confirm="saveImage(cropKind,$event)" />
    <section ref="coverElement" class="cover" :style="cover ? {backgroundImage:'url(' + cover + ')'} : {}">
      <div class="cover-shade"></div><header><h1>我的</h1><button :disabled="uploadBusy" @click="coverInput?.click()"><van-icon name="photograph" /> 更换封面</button></header>
      <div class="identity"><button class="avatar" aria-label="更换头像" :disabled="uploadBusy" @click="avatarInput?.click()"><img v-if="avatar" :src="avatar" alt="我的头像" /><van-icon v-else name="user-o" size="35" /><span><van-icon name="photograph" size="12" /></span></button><div><h2>{{ profile.nickname || '校园用户' }} <small v-if="worker && rating.avgRating">{{ Number(rating.avgRating).toFixed(1) }} 分</small></h2><p>{{ profile.phone }}</p></div></div>
      <input ref="avatarInput" hidden type="file" accept="image/png,image/jpeg,image/webp" aria-label="头像文件" @change="upload('avatar',$event)" /><input ref="coverInput" hidden type="file" accept="image/png,image/jpeg,image/webp" aria-label="封面文件" @change="upload('cover',$event)" />
    </section>
    <p v-if="uploadBusy" class="hint">图片上传保存中…</p><p v-if="error" class="error" @click="load">{{ error }}，点击重试</p>
    <div v-if="worker" class="quick-links"><button @click="$router.push('/worker/orders')"><van-icon name="orders-o" size="25" />我的工单</button><button @click="$router.push('/worker/income')"><van-icon name="balance-o" size="25" />收入与提现</button><button @click="$router.push('/worker/messages')"><van-icon name="chat-o" size="25" />我的消息</button></div>
    <div v-else class="quick-links"><button @click="$router.push('/student/orders')"><van-icon name="orders-o" size="25" />我的订单</button><button @click="$router.push('/student/orders?view=bills')"><van-icon name="balance-o" size="25" />我的账单</button><button @click="$router.push('/student/coupon')"><van-icon name="coupon-o" size="25" />优惠券</button></div>
    <Skills v-if="worker" :skills="profile.serviceSkills" @saved="profile.serviceSkills=$event" />
    <ServiceFeedback v-if="worker" />
    <PayoutAccounts v-if="worker" />
    <van-cell-group inset title="个人资料">
      <van-cell title="昵称" :value="profile.nickname" is-link @click="editing=true" />
      <van-cell title="更换头像" is-link @click="avatarInput?.click()" /><van-cell title="更换个人封面" is-link @click="coverInput?.click()" />
      <van-cell title="修改手机号" :value="profile.phone" is-link @click="phoneEditing=true" /><van-cell title="修改密码" is-link @click="passwordEditing=true" />
    </van-cell-group>
    <van-cell-group v-if="school" inset title="学校同步资料"><van-cell title="姓名" :value="school.realName" /><van-cell title="学号" :value="school.personNo" /><van-cell title="宿舍" :value="[school.campusName,school.buildingName,school.roomNumber].filter(Boolean).join(' ') || '未分配'" /><van-cell title="身份状态" :value="school.academicStatus === 'ACTIVE' ? '在校' : '已停用'" /></van-cell-group>
    <van-cell-group v-if="worker" inset title="工作服务"><van-cell title="校园维修工单" is-link to="/worker/maintenance" /><van-cell title="消息与客服" is-link to="/worker/messages" /><van-cell title="退出登录" @click="logout" /></van-cell-group>
    <van-cell-group v-else inset title="校园服务"><van-cell title="地址簿" is-link to="/student/addresses" /><van-cell title="校园报修" is-link to="/student/maintenance" /><van-cell title="消息与客服" is-link to="/student/messages" /><van-cell title="退出登录" @click="logout" /></van-cell-group>
    <van-popup v-model:show="editing" round position="bottom" closeable>
      <div class="settings">
        <h2>修改昵称</h2>
        <van-field v-model="nickname" label="昵称" maxlength="40" />
        <p class="hint">昵称为 1–40 个字符，可使用中文、字母和数字。</p>
        <van-button block type="primary" :loading="busy" @click="saveNickname">保存昵称</van-button>
      </div>
    </van-popup>
    <van-popup v-model:show="phoneEditing" round position="bottom" closeable>
      <div v-if="phoneEditing" class="settings">
        <h2>修改手机号</h2>
        <van-field v-model="phone" label="新手机号" type="tel" maxlength="11" />
        <p class="hint">请输入可接收验证码的 11 位手机号。</p>
        <van-field label="当前密码"><template #input><PasswordInput v-model="password" label="当前密码" autocomplete="current-password" placeholder="填写登录密码" /></template></van-field>
        <van-field v-model="code" label="验证码" maxlength="6"><template #button><van-button size="small" :loading="smsBusy" @click="sendCode">获取验证码</van-button></template></van-field>
        <p v-if="smsHint" class="hint">{{ smsHint }}</p>
        <van-button block type="primary" :loading="busy" @click="savePhone">保存手机号</van-button>
      </div>
    </van-popup>
    <van-popup v-model:show="passwordEditing" round position="bottom" closeable>
      <div v-if="passwordEditing" class="settings">
        <h2>修改密码</h2>
        <van-field label="当前密码"><template #input><PasswordInput v-model="oldPassword" label="当前密码" autocomplete="current-password" /></template></van-field>
        <van-field label="新密码"><template #input><PasswordInput v-model="newPassword" label="新密码" autocomplete="new-password" /></template></van-field>
        <p class="hint">新密码至少 8 个字符，最多 72 字节。建议组合大小写字母、数字和特殊字符。</p>
        <van-field label="确认新密码"><template #input><PasswordInput v-model="confirmPassword" label="确认新密码" autocomplete="new-password" /></template></van-field>
        <p class="hint">再次输入相同的新密码。修改后所有设备需重新登录。</p>
        <van-button block type="primary" :loading="busy" @click="savePassword">确认修改密码</van-button>
      </div>
    </van-popup>
  </div>
</template>
<style scoped>
.profile-page { max-width:760px; margin:auto; padding-bottom:20px; }.cover { height:270px; padding:22px; position:relative; background:linear-gradient(125deg,#284f57,#6e9983 70%,#bbbd9c); background-position:center; background-size:cover; color:#fff; }.cover-shade { position:absolute; inset:0; background:linear-gradient(180deg,rgba(0,0,0,.08),rgba(0,0,0,.33)); }
header { position:relative; display:flex; align-items:center; justify-content:space-between; } h1 { font-size:20px; margin:0; } header button { background:rgba(0,0,0,.17); border:1px solid rgba(255,255,255,.3); border-radius:20px; padding:8px 12px; color:#fff; font-size:12px; }
.identity { position:absolute; left:22px; bottom:30px; display:flex; align-items:center; gap:18px; }.avatar { position:relative; border:3px solid rgba(255,255,255,.8); background:#dce9e4; width:84px; height:84px; border-radius:26px; color:#456d62; display:grid; place-items:center; padding:0; }.avatar img { width:100%; height:100%; object-fit:cover; border-radius:23px; }.avatar span { position:absolute; bottom:-5px; right:-5px; background:#fff; width:24px; height:24px; border-radius:50%; display:grid; place-items:center; }.identity h2 { margin:0; font-size:23px; }.identity p { font-size:13px; margin:10px 0 0; opacity:.9; }
.quick-links { margin:18px 16px 0; background:#fff; border-radius:15px; padding:20px 10px; display:flex; }.quick-links button { flex:1; display:flex; flex-direction:column; align-items:center; gap:11px; background:none; border:0; font-size:13px; color:#356d63; }.hint { padding:8px 16px; color:#7c898e; font-size:12px; line-height:1.6; }.error { color:#a75b2c; padding:12px; font-size:13px; }.settings { padding:26px 16px calc(25px + env(safe-area-inset-bottom)); }.settings h2 { margin:0 0 20px; font-size:20px; }.settings :deep(.van-button--block) { margin-top:20px; }
</style>
<style scoped>.identity h2 small{display:inline-block;margin-left:8px;padding:3px 7px;border-radius:9px;background:#f6c453;color:#5d4314;font-size:12px;vertical-align:middle}</style>
