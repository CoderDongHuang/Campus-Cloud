<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'

interface Sku {
  id: number
  name: string
  price: number
  stock: number
  duration?: number
}

const route = useRoute()
const router = useRouter()
const spuId = Number(route.query.spuId)
const serviceName = ref('')
const skus = ref<Sku[]>([])
const selectedSkuId = ref<number | undefined>()
const addressId = ref<number | undefined>()
const appointmentTime = ref('')
const submitting = ref(false)
const selectedSku = computed(() => skus.value.find((sku) => sku.id === selectedSkuId.value))

onMounted(async () => {
  if (!Number.isInteger(spuId) || spuId <= 0) {
    showFailToast('服务信息无效')
    router.back()
    return
  }
  try {
    const { data } = await http.get(`/product/spu/${spuId}`)
    serviceName.value = data.data?.spu?.name ?? ''
    skus.value = (data.data?.skus ?? []).filter((sku: Sku) => sku.stock > 0)
    selectedSkuId.value = skus.value[0]?.id
  } catch {
    showFailToast('服务信息加载失败')
  }
})

async function submit() {
  if (!selectedSku.value || !addressId.value || !appointmentTime.value || submitting.value) {
    showFailToast('请选择服务规格、地址和预约时间')
    return
  }
  submitting.value = true
  try {
    await http.post('/order/orders', {
      spuId,
      skuId: selectedSku.value.id,
      addressId: addressId.value,
      appointmentTime: new Date(appointmentTime.value).toISOString(),
    })
    showSuccessToast('订单已创建')
    await router.push('/student/orders')
  } catch {
    showFailToast('下单失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="page">
    <van-nav-bar title="确认订单" left-arrow @click-left="router.back()" />
    <van-cell-group inset title="服务规格">
      <van-radio-group v-model="selectedSkuId" :disabled="skus.length === 0">
        <van-cell v-for="sku in skus" :key="sku.id" :title="sku.name || serviceName"
          :label="sku.duration ? `${sku.duration} 分钟` : undefined" clickable
          @click="selectedSkuId = sku.id">
          <template #right-icon>
            <van-radio :name="sku.id" />
          </template>
          <template #value>¥{{ Number(sku.price).toFixed(2) }}</template>
        </van-cell>
      </van-radio-group>
    </van-cell-group>
    <van-cell-group inset title="上门信息">
      <van-field v-model.number="addressId" type="number" label="地址编号" placeholder="请输入已保存的地址编号" />
      <van-field v-model="appointmentTime" type="datetime-local" label="预约时间" />
    </van-cell-group>
    <div class="price-row"><span>应付金额</span><b>¥{{ Number(selectedSku?.price ?? 0).toFixed(2) }}</b></div>
    <div class="submit"><van-button round block type="danger" :loading="submitting" @click="submit">提交订单</van-button></div>
  </div>
</template>

<style scoped>
.page { padding-bottom: 24px; }
.price-row { display: flex; justify-content: space-between; padding: 20px 16px; font-size: 18px; }
.price-row b { color: #ee0a24; font-size: 22px; }
.submit { padding: 0 16px; }
</style>
