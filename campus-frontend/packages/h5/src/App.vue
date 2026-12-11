<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
const route = useRoute()
const showNavigation = computed(() => ['/student', '/student/orders', '/student/messages', '/student/profile'].includes(route.path))
</script>
<template>
  <main :class="{ 'with-navigation': showNavigation }"><router-view /></main>
  <van-tabbar v-if="showNavigation" :model-value="route.path" active-color="#117e78" safe-area-inset-bottom>
    <van-tabbar-item icon="home-o" to="/student" name="/student">首页</van-tabbar-item>
    <van-tabbar-item icon="orders-o" to="/student/orders" name="/student/orders">订单</van-tabbar-item>
    <van-tabbar-item icon="chat-o" to="/student/messages" name="/student/messages">消息</van-tabbar-item>
    <van-tabbar-item icon="user-o" to="/student/profile" name="/student/profile">我的</van-tabbar-item>
  </van-tabbar>
</template>
<style>
#app { min-height:100vh; background:#f4f7f8; color:#21343b; font-family:Inter,-apple-system,'PingFang SC',sans-serif; --van-primary-color:#117e78; }
body { margin:0; }
* { box-sizing:border-box; }
.with-navigation { padding-bottom:calc(58px + env(safe-area-inset-bottom)); }
button,input,select,textarea { font:inherit; }
select { width:100%; border:0; background:transparent; color:inherit; min-height:28px; }
</style>
