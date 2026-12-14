<script setup lang="ts">
import { useRouter } from 'vue-router'
import BillingPanel from '@/components/BillingPanel.vue'
const router = useRouter()
</script>

<template>
  <div class="page">
    <van-nav-bar title="收入账单" left-arrow @click-left="router.push('/worker/income')" />
    <BillingPanel worker />
  </div>
</template>

<style scoped>
.page { max-width:760px; margin:auto; padding-bottom:30px; }
</style>
