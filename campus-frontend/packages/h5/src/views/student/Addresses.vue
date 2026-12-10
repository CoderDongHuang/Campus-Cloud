<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast, showConfirmDialog } from 'vant'
import http from '@shared/utils/request'
const router = useRouter()
const addresses = ref<any[]>([])
const editing = ref(false)
const saving = ref(false)
const form = ref<any>({ isDefault: 0 })
async function load() {
  try { addresses.value = (await http.get('/user/address/list')).data.data || [] }
  catch (error: any) { showFailToast(error.message) }
}
function edit(address?: any) { form.value = address ? { ...address } : { isDefault: 0 }; editing.value = true }
async function fillSchoolDorm() {
  try {
    const profile = (await http.get('/user/school/profile')).data.data
    if (!profile || profile.academicStatus !== 'ACTIVE' || !profile.buildingName || !profile.roomNumber) {
      showFailToast('学校尚未同步有效宿舍')
      return
    }
    form.value = { ...form.value, contactName: profile.realName, campusName: profile.campusName, buildingName: profile.buildingName, roomNumber: profile.roomNumber }
  } catch (error: any) { showFailToast(error.message || '学校宿舍加载失败') }
}
async function save() {
  if (saving.value) return
  if (!form.value.contactName || !form.value.contactPhone || !form.value.buildingName || !form.value.roomNumber) { showFailToast('请填写联系人、手机号、楼栋和房间'); return }
  saving.value = true
  try {
    if (form.value.id) await http.put(`/user/address/${form.value.id}`, form.value)
    else await http.post('/user/address', form.value)
    editing.value = false; await load()
  } catch (error: any) { showFailToast(error.message || '地址保存失败') }
  finally { saving.value = false }
}
async function remove(id: string) {
  try { await showConfirmDialog({ title: '删除地址', message: '确认删除该地址？' }); await http.delete(`/user/address/${id}`); await load() }
  catch (error: any) { if (error?.message) showFailToast(error.message) }
}
async function makeDefault(id: string) {
  try { await http.put(`/user/address/${id}/default`); await load() }
  catch (error: any) { showFailToast(error.message) }
}
onMounted(load)
</script>
<template>
  <div>
    <van-nav-bar title="地址簿" left-arrow @click-left="router.back()" right-text="新增" @click-right="edit()" />
    <van-cell-group v-for="address in addresses" :key="address.id" inset>
      <van-cell :title="`${address.contactName} ${address.contactPhone}`" :label="`${address.campusName || ''} ${address.buildingName} ${address.roomNumber}`" :value="address.isDefault === 1 ? '默认' : ''" @click="edit(address)" />
      <div class="actions"><van-button size="small" @click="edit(address)">编辑</van-button><van-button size="small" @click="makeDefault(address.id)">设为默认</van-button><van-button size="small" type="danger" @click="remove(address.id)">删除</van-button></div>
    </van-cell-group>
    <van-empty v-if="!addresses.length" description="请新增服务地址" />
    <van-popup v-model:show="editing" position="bottom" round>
      <van-button block native-type="button" @click="fillSchoolDorm">从学校宿舍填写</van-button>
      <van-form @submit="save"><van-field v-model="form.contactName" label="联系人" required /><van-field v-model="form.contactPhone" label="手机号" required /><van-field v-model="form.campusName" label="校区" /><van-field v-model="form.buildingName" label="楼栋" required /><van-field v-model="form.roomNumber" label="房间" required /><van-button block type="primary" native-type="submit" :loading="saving">保存</van-button></van-form>
    </van-popup>
  </div>
</template>
<style scoped>.actions { display:flex; gap:8px; padding:8px 16px; }</style>
