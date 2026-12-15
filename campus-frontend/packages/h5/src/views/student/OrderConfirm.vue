<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
interface Sku { id:string; name:string; price:number; stock:number; duration?:number }
const route = useRoute()
const router = useRouter()
const spuId = String(route.query.spuId || '')
const draftKey = 'order-draft-' + spuId
let draft:any = {}
try { draft = JSON.parse(sessionStorage.getItem(draftKey) || '{}') } catch {}
const serviceName = ref('')
const prompts:Record<string,string> = {
  自行车维修:'请填写车型、停放位置和故障情况',
  校园代取:'请填写取件地点、物品和数量，服务地址为送达地点',
  自定义服务:'请填写任务内容、范围和完成要求',
}
const prompt = computed(() => prompts[serviceName.value])
const skus = ref<Sku[]>([])
const selectedSkuId = ref<string>(String(route.query.skuId || draft.skuId || ''))
const addressId = ref<string>(draft.addressId || '')
const appointmentTime = ref(draft.appointmentTime || '')
const serviceRequest = ref(draft.serviceRequest || '')
const addresses = ref<any[]>([])
const coupons = ref<any[]>([])
const couponId = ref(draft.couponId || '')
const submitting = ref(false)
const loading = ref(true)
const loadError = ref('')
const submitError = ref('')
const createdOrderNo = ref('')
const appointmentInput = ref<HTMLInputElement>()
const selectedSku = computed(() => skus.value.find(sku => String(sku.id) === selectedSkuId.value))
const selectedAddress = computed(() => addresses.value.find(address => String(address.id) === addressId.value))
const eligibleCoupons = computed(() => coupons.value.filter(coupon => Number(coupon.useThreshold || 0) <= Number(selectedSku.value?.price || 0) && new Date(coupon.expireTime) > new Date()))
function localTime(date:Date) { return new Date(date.getTime() - date.getTimezoneOffset()*60000).toISOString().slice(0,16) }
const minTime = computed(() => localTime(new Date(Date.now()+60000)))
const maxTime = computed(() => localTime(new Date(Date.now()+30*86400000)))
watch([selectedSkuId,addressId,appointmentTime,couponId,serviceRequest], () => sessionStorage.setItem(draftKey, JSON.stringify({ skuId:selectedSkuId.value,addressId:addressId.value,appointmentTime:appointmentTime.value,couponId:couponId.value,serviceRequest:serviceRequest.value })))
async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const product = (await http.get('/product/spu/' + spuId)).data.data
    if (!product?.spu || product.spu.status !== 1) throw new Error('该服务已下架，请重新选择')
    serviceName.value = product.spu.name
    skus.value = (product.skus || []).filter((sku:Sku) => sku.stock > 0)
    if (!selectedSku.value) selectedSkuId.value = String(skus.value[0]?.id || '')
    addresses.value = (await http.get('/user/address/list')).data.data || []
    if (!selectedAddress.value) addressId.value = String((addresses.value.find(item => item.isDefault === 1) || addresses.value[0])?.id || '')
    try { coupons.value = (await http.get('/coupon/my', { params:{status:'UNUSED'} })).data.data || [] }
    catch (error:any) { showFailToast(error.message || '优惠券加载失败，可不使用优惠券下单') }
  } catch (error:any) { loadError.value = error.message || '订单信息加载失败' }
  finally { loading.value = false }
}
async function submit() {
  if (submitting.value) return
  submitError.value = ''
  if (!selectedSku.value || !selectedAddress.value) {
    submitError.value = '请选择服务规格和服务地址'
    return
  }
  if (prompt.value && !serviceRequest.value.trim()) {
    submitError.value = prompt.value
    return
  }
  const appointment = new Date(appointmentTime.value)
  if (!appointmentTime.value || !Number.isFinite(appointment.getTime()) || appointment <= new Date() || appointment.getTime() > Date.now()+30*86400000) {
    submitError.value = '请选择未来 30 天内的预约时间'
    appointmentInput.value?.focus()
    return
  }
  submitting.value = true
  try {
    const response = await http.post('/order/orders', {
      spuId,skuId:selectedSku.value.id,addressId:addressId.value,
      appointmentTime:appointmentTime.value.length === 16 ? appointmentTime.value + ':00' : appointmentTime.value,
      couponId:couponId.value || undefined,
      serviceRequest:serviceRequest.value.trim() || undefined,
    })
    const orderNo = response.data.data?.orderNo
    if (!orderNo) throw new Error('订单提交结果异常，请到我的订单核查后再操作')
    createdOrderNo.value = orderNo
    sessionStorage.removeItem(draftKey)
    showSuccessToast('订单已创建，请完成支付')
    await router.replace('/student/orders/' + orderNo + '?created=1')
  } catch (error:any) { submitError.value = error.message || '下单失败，请重试' }
  finally { submitting.value = false }
}
onMounted(load)
</script>
<template>
  <div class="page">
    <van-nav-bar title="确认订单" left-arrow @click-left="router.back()" />
    <van-loading v-if="loading" class="loading" />
    <van-empty v-else-if="loadError" :description="loadError"><van-button @click="load">重新加载</van-button></van-empty>
    <section v-else-if="createdOrderNo" class="created-result" role="status">
      <h2>订单已创建</h2><p>请继续支付完成预约</p><p v-if="submitError" class="submit-error" role="alert">{{ submitError }}</p>
      <van-button block type="primary" @click="router.replace('/student/orders/' + createdOrderNo)">前往订单支付</van-button>
      <van-button block @click="router.replace('/student/orders')">查看我的订单</van-button>
    </section>
    <template v-else>
      <van-cell-group inset :title="serviceName">
        <button v-for="sku in skus" :key="sku.id" class="sku-option" :class="{selected:selectedSkuId === String(sku.id)}"
          type="button" :aria-pressed="selectedSkuId === String(sku.id)" @click="selectedSkuId=String(sku.id)">
          <span><strong>{{ sku.name }}</strong><small>{{ sku.duration ? '约 ' + sku.duration + ' 分钟' : '服务时长以实际情况为准' }} · 剩余 {{ sku.stock }} 份</small></span>
          <b>¥{{ Number(sku.price).toFixed(2) }}</b><i aria-hidden="true">{{ selectedSkuId === String(sku.id) ? '✓' : '' }}</i>
        </button>
        <van-empty v-if="!skus.length" description="暂无可预约规格" />
      </van-cell-group>
      <van-cell-group inset title="上门信息">
        <van-field label="服务地址"><template #input><select v-model="addressId" aria-label="服务地址"><option value="" disabled>请选择服务地址</option><option v-for="address in addresses" :key="address.id" :value="String(address.id)">{{ [address.campusName,address.buildingName,address.roomNumber].join(' ') }}</option></select></template></van-field>
        <van-cell v-if="selectedAddress" title="学生联系人" :value="selectedAddress.contactName + ' ' + selectedAddress.contactPhone" />
        <van-cell :title="addresses.length ? '新增或修改地址' : '请先添加服务地址'" is-link @click="router.push('/student/addresses')" />
        <van-field label="预约时间" required><template #input><input ref="appointmentInput" v-model="appointmentTime" type="datetime-local" aria-label="预约时间" :aria-invalid="!!submitError && !appointmentTime" :min="minTime" :max="maxTime" /></template></van-field>
        <van-field v-model="serviceRequest" label="服务需求" type="textarea" rows="3" maxlength="1000" show-word-limit :required="!!prompt" :placeholder="prompt || '请说明需要处理的问题、物品情况或其他上门要求'" />
        <van-cell title="预约说明" label="可预约未来 30 天。支付后等待师傅接单，接单后可在订单详情查看联系方式并自主发起聊天。" />
        <van-field label="优惠券"><template #input><select v-model="couponId" aria-label="优惠券"><option value="">不使用优惠券</option><option v-for="coupon in eligibleCoupons" :key="coupon.id" :value="String(coupon.id)">优惠值 {{ coupon.discountValue }} · 满 {{ coupon.useThreshold || 0 }} 可用</option></select></template></van-field>
      </van-cell-group>
      <div class="price-row"><span>{{ selectedSku?.name || '请选择服务规格' }}</span><b>¥{{ Number(selectedSku?.price || 0).toFixed(2) }}</b></div>
      <p v-if="couponId" class="hint">优惠和应付金额以创建后的订单为准。</p>
      <p v-if="submitError" class="submit-error" role="alert">{{ submitError }}</p>
      <div class="submit"><van-button round block type="primary" :disabled="!selectedSku || !selectedAddress" :loading="submitting" @click="submit">提交订单并去支付</van-button></div>
    </template>
  </div>
</template>
<style scoped>
.page { padding-bottom:24px; max-width:760px; margin:auto; }
.sku-option { width:100%;min-height:68px;padding:13px 14px;display:flex;align-items:center;gap:12px;text-align:left;color:#26393e;background:#fff;border:0;border-bottom:1px solid #edf1f1; }
.sku-option>span { min-width:0;flex:1;display:flex;flex-direction:column;gap:6px; }.sku-option strong { font-size:14px; }.sku-option small { color:#829096;font-size:11px; }.sku-option>b { color:#117e78;font-size:15px;white-space:nowrap; }.sku-option>i { width:20px;height:20px;border:1px solid #c5d2d0;border-radius:50%;display:grid;place-items:center;font-size:12px;font-style:normal; }.sku-option.selected { background:#f0f8f5; }.sku-option.selected>i { background:#117e78;color:#fff;border-color:#117e78; }
.price-row { display:flex; justify-content:space-between; gap:12px; padding:24px 18px; font-size:15px; } .price-row b { color:#117e78; font-size:24px;white-space:nowrap }
.submit { padding:0 16px; } input { width:100%; min-width:0; border:0; background:none; color:inherit; } .hint { font-size:12px; padding:0 18px; color:#74838b; } .loading { padding:40px; text-align:center; }
.submit-error { margin:0 16px 16px; padding:12px; border-radius:8px; color:#ad382b; background:#fff0ec; line-height:1.6; }
.created-result { padding:32px 18px; display:grid; gap:20px; text-align:center; }
</style>
