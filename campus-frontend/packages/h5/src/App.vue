<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
const route = useRoute()
const worker = computed(() => route.path.startsWith('/worker'))
const navigation = computed(() => worker.value ? [
  { path:'/worker', icon:'home-o', title:'工作台' },
  { path:'/worker/orders', icon:'orders-o', title:'工单' },
  { path:'/worker/messages', icon:'chat-o', title:'消息' },
  { path:'/worker/profile', icon:'user-o', title:'我的' },
] : [
  { path:'/student', icon:'home-o', title:'首页' },
  { path:'/student/orders', icon:'orders-o', title:'订单' },
  { path:'/student/messages', icon:'chat-o', title:'消息' },
  { path:'/student/profile', icon:'user-o', title:'我的' },
])
const showNavigation = computed(() => navigation.value.some(item => item.path === route.path))
</script>
<template>
  <main :class="{ 'with-navigation': showNavigation }"><router-view /></main>
  <van-tabbar v-if="showNavigation" :model-value="route.path" active-color="#117e78" safe-area-inset-bottom>
    <van-tabbar-item v-for="item in navigation" :key="item.path" :icon="item.icon" :to="item.path" :name="item.path">{{ item.title }}</van-tabbar-item>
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
