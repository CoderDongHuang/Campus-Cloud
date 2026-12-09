<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'

interface Sku {
  id: string
  name: string
  price: number
  stock: number
  duration?: number
}

const route = useRoute()
const router = useRouter()
const spuId = String(route.query.spuId || '')
const serviceName = ref('')
const skus = ref<Sku[]>([])
const selectedSkuId = ref<string | undefined>()
const addressId = ref<string | undefined>()
const appointmentTime = ref('')
const addresses = ref<any[]>([])
const coupons = ref<any[]>([])
const couponId = ref('')
const submitting = ref(false)
const selectedSku = computed(() => skus.value.find((sku) => sku.id === selectedSkuId.value))

onMounted(async () => {
  if (!/^\d+$/.test(spuId)) {
    showFailToast('服务信息无效')
    router.back()
    return
  }
  try {
    const { data } = await http.get(`/product/spu/${spuId}`)
    serviceName.value = data.data?.spu?.name ?? ''
    skus.value = (data.data?.skus ?? []).filter((sku: Sku) => sku.stock > 0)
    selectedSkuId.value = skus.value[0]?.id
    const [addressResponse, couponResponse] = await Promise.all([http.get('/user/address/list'), http.get('/coupon/my', { params: { status: 'UNUSED' } })])
    addresses.value = addressResponse.data.data || []
    coupons.value = couponResponse.data.data || []
    addressId.value = (addresses.value.find((address) => address.isDefault === 1) || addresses.value[0])?.id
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
      appointmentTime: appointmentTime.value.length === 16 ? appointmentTime.value + ":00" : appointmentTime.value,
      couponId: couponId.value || undefined,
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
      <van-field label="服务地址"><template #input><select v-model="addressId"><option v-for="address in addresses" :key="address.id" :value="address.id">{{ address.contactName }} {{ address.campusName }} {{ address.buildingName }} {{ address.roomNumber }}</option></select></template></van-field>
      <van-cell title="管理地址簿" is-link @click="router.push('/student/addresses')" />
      <van-field label="优惠券"><template #input><select v-model="couponId"><option value="">不使用</option><option v-for="coupon in coupons" :key="coupon.id" :value="coupon.id">优惠值 {{ coupon.discountValue }}，满 {{ coupon.useThreshold || 0 }} 可用</option></select></template></van-field>
      <van-field v-model="appointmentTime" type="datetime-local" label="预约时间" />
    </van-cell-group>
    <div class="price-row"><span>服务原价</span><b>¥{{ Number(selectedSku?.price ?? 0).toFixed(2) }}</b></div>
    <div class="submit"><van-button round block type="danger" :loading="submitting" @click="submit">提交订单</van-button></div>
  </div>
</template>

<style scoped>
.page { padding-bottom: 24px; }
.price-row { display: flex; justify-content: space-between; padding: 20px 16px; font-size: 18px; }
.price-row b { color: #ee0a24; font-size: 22px; }
.submit { padding: 0 16px; }
</style>
