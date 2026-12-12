<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import axios from '@shared/utils/request'
const route = useRoute(); const router = useRouter()
const spu = ref<any>({}); const skus = ref<any[]>([])
const loading = ref(true)
const error = ref('')
const availableSkus = computed(() => skus.value.filter(sku => Number(sku.stock) > 0))
const selectedSkuId = ref('')
const selectedSku = computed(() => availableSkus.value.find(sku => String(sku.id) === selectedSkuId.value))
const price = computed(() => availableSkus.value.length ? '¥' + Math.min(...availableSkus.value.map(sku => Number(sku.price))).toFixed(2) + ' 起' : '暂无可预约规格')
async function load() {
  loading.value = true
  error.value = ''
  try {
    const res = await axios.get(`/api/v1/product/spu/${route.params.id}`)
    spu.value = res.data.data?.spu || res.data.data
    skus.value = res.data.data?.skus || []
    if (!spu.value || spu.value.status !== 1) throw new Error('该服务已下架，请重新选择')
    selectedSkuId.value = String(availableSkus.value[0]?.id || '')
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
      <van-cell-group inset title="选择服务规格">
        <button v-for="sku in skus" :key="sku.id" class="sku-option" :class="{selected:selectedSkuId === String(sku.id),unavailable:Number(sku.stock) <= 0}"
          type="button" :disabled="Number(sku.stock) <= 0" :aria-pressed="selectedSkuId === String(sku.id)" @click="selectedSkuId=String(sku.id)">
          <span class="sku-copy"><strong>{{ sku.name }}</strong><small>{{ sku.duration ? '约 ' + sku.duration + ' 分钟' : '服务时长以实际情况为准' }} · {{ Number(sku.stock) > 0 ? '可预约' : '暂不可预约' }}</small></span>
          <strong class="sku-price">¥{{ Number(sku.price).toFixed(2) }}</strong>
          <span class="sku-choice" aria-hidden="true">{{ selectedSkuId === String(sku.id) ? '✓' : '' }}</span>
        </button>
        <van-empty v-if="!skus.length" description="当前服务暂无可选规格" />
      </van-cell-group>
      <div class="bottom-bar"><div class="total"><small>当前选择</small><b>{{ selectedSku ? '¥' + Number(selectedSku.price).toFixed(2) : price }}</b></div><van-button round type="primary" block :disabled="!selectedSku" @click="router.push({path:'/student/order/confirm',query:{spuId:String(spu.id),skuId:selectedSkuId}})">立即预约</van-button></div>
    </template>
  </div>
</template>
<style scoped>.page{padding-bottom:96px}.hero{text-align:center;padding:32px 0;background:#fff;margin-bottom:12px}.hero-icon{font-size:64px}.hero-name{font-size:20px;font-weight:700;margin:8px 0}.hero-price{font-size:28px;font-weight:700;color:#FF6B6B}.section{background:#fff;padding:16px;margin-bottom:12px}.s-title{font-size:15px;font-weight:600;margin-bottom:8px}.desc{font-size:14px;color:#666;line-height:1.8}.sku-option{width:100%;min-height:70px;padding:13px 14px;display:flex;align-items:center;gap:12px;text-align:left;color:#26393e;background:#fff;border:0;border-bottom:1px solid #edf1f1}.sku-option:last-of-type{border-bottom:0}.sku-option.selected{background:#f0f8f5}.sku-option.unavailable{color:#a0aaad;background:#fafafa}.sku-copy{min-width:0;flex:1;display:flex;flex-direction:column;gap:6px}.sku-copy strong{font-size:14px}.sku-copy small,.total small{font-size:11px;color:#829096}.sku-price{color:#117e78;font-size:15px;white-space:nowrap}.sku-choice{width:20px;height:20px;border:1px solid #c5d2d0;border-radius:50%;display:grid;place-items:center;font-size:12px}.selected .sku-choice{background:#117e78;color:#fff;border-color:#117e78}.bottom-bar{position:fixed;bottom:0;left:0;right:0;background:#fff;padding:12px 16px calc(12px + env(safe-area-inset-bottom));display:flex;align-items:center;gap:12px;box-shadow:0 -2px 8px rgba(0,0,0,0.06)}.total{min-width:110px;display:flex;flex-direction:column;gap:3px}.total b{font-size:20px;color:#117e78}</style>
