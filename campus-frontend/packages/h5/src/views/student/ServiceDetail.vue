<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import axios from '@shared/utils/request'
const route = useRoute(); const router = useRouter()
const spu = ref<any>({}); const skus = ref<any[]>([])
const loading = ref(true)
const error = ref('')
const availableSkus = computed(() => skus.value.filter(sku => Number(sku.stock) > 0))
const price = computed(() => availableSkus.value.length ? '¥' + Math.min(...availableSkus.value.map(sku => Number(sku.price))).toFixed(2) + ' 起' : '暂无可预约规格')
async function load() {
  loading.value = true
  error.value = ''
  try {
    const res = await axios.get(`/api/v1/product/spu/${route.params.id}`)
    spu.value = res.data.data?.spu || res.data.data
    skus.value = res.data.data?.skus || []
    if (!spu.value || spu.value.status !== 1) throw new Error('该服务已下架，请重新选择')
  } catch (failure:any) { error.value = failure.message || '服务加载失败' }
  finally { loading.value = false }
}
onMounted(load)
</script>
<template>
  <div class="page"><van-nav-bar title="服务详情" left-arrow @click-left="() => $router.back()" />
    <van-loading v-if="loading" class="hero" />
    <van-empty v-else-if="error" :description="error"><van-button @click="load">重新加载</van-button></van-empty>
    <template v-else>
      <div class="hero"><div class="hero-name">{{spu.name}}</div><div class="hero-price">{{price}}</div></div>
      <div v-if="spu.description" class="section"><div class="s-title">服务说明</div><p class="desc">{{spu.description}}</p></div>
      <van-cell-group inset title="服务规格">
        <van-cell v-for="sku in skus" :key="sku.id" :title="sku.name" :label="[sku.duration ? sku.duration + ' 分钟' : '', Number(sku.stock) > 0 ? '可预约' : '暂不可预约'].filter(Boolean).join(' · ')" :value="'¥' + Number(sku.price).toFixed(2)" />
      </van-cell-group>
      <div class="bottom-bar"><div class="total"><b>{{price}}</b></div><van-button round type="primary" block :disabled="!availableSkus.length" @click="() => router.push('/student/order/confirm?spuId='+spu.id)">立即下单</van-button></div>
    </template>
  </div>
</template>
<style scoped>.page{padding-bottom:80px}.hero{text-align:center;padding:32px 0;background:#fff;margin-bottom:12px}.hero-icon{font-size:64px}.hero-name{font-size:20px;font-weight:700;margin:8px 0}.hero-price{font-size:28px;font-weight:700;color:#FF6B6B}.section{background:#fff;padding:16px;margin-bottom:12px}.s-title{font-size:15px;font-weight:600;margin-bottom:8px}.desc{font-size:14px;color:#666;line-height:1.8}.bottom-bar{position:fixed;bottom:0;left:0;right:0;background:#fff;padding:12px 16px;display:flex;align-items:center;gap:12px;box-shadow:0 -2px 8px rgba(0,0,0,0.06)}.total b{font-size:20px;color:#FF6B6B;margin-left:8px}</style>
