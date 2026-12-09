<script setup lang="ts">
import { appUrl } from '@shared/utils/navigation'
const nickname = localStorage.getItem('nickname') || '校园用户'
const userId = localStorage.getItem('userId') || ''
function logout() {
  for (const key of ['accessToken','refreshToken','userId','userType','nickname']) localStorage.removeItem(key)
  window.location.assign(appUrl('admin', '/login').toString())
}
</script>
<template><div><van-nav-bar title="我的" /><van-cell :title="nickname" :label="`用户编号 ${userId}`" /><van-cell-group inset><van-cell title="我的地址" is-link to="/student/addresses" /><van-cell title="我的订单" is-link to="/student/orders" /><van-cell title="校园报修" is-link to="/student/maintenance" /><van-cell title="优惠券" is-link to="/student/coupon" /><van-cell title="退出登录" @click="logout" /></van-cell-group></div></template>
