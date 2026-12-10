<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
import { appUrl } from '@shared/utils/navigation'
const nickname = localStorage.getItem('nickname') || '校园用户'
const userId = localStorage.getItem('userId') || ''
const profile = ref<any>(null)
onMounted(async () => {
  try { profile.value = (await http.get('/user/school/profile')).data.data }
  catch (error: any) { showFailToast(error.message || '学校资料加载失败') }
})
function logout() {
  for (const key of ['accessToken','refreshToken','userId','userType','nickname']) localStorage.removeItem(key)
  window.location.assign(appUrl('admin', '/login').toString())
}
</script>
<template>
  <div>
    <van-nav-bar title="我的" />
    <van-cell :title="nickname" :label="'用户编号 ' + userId" />
    <van-cell-group v-if="profile" inset title="学校同步资料">
      <van-cell title="姓名" :value="profile.realName" />
      <van-cell :title="profile.personType === 'STAFF' ? '工号' : '学号'" :value="profile.personNo" />
      <van-cell title="身份状态" :value="profile.academicStatus === 'ACTIVE' ? '在校' : '已停用'" />
      <van-cell title="宿舍" :value="[profile.campusName, profile.buildingName, profile.roomNumber].filter(Boolean).join(' ') || '未分配'" />
      <van-cell title="同步时间" :value="profile.updateTime" />
    </van-cell-group>
    <van-cell-group inset>
      <van-cell title="我的地址" is-link to="/student/addresses" />
      <van-cell title="我的订单" is-link to="/student/orders" />
      <van-cell title="校园报修" is-link to="/student/maintenance" />
      <van-cell title="优惠券" is-link to="/student/coupon" />
      <van-cell title="退出登录" @click="logout" />
    </van-cell-group>
  </div>
</template>
