<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'
import AftercarePanel from '@shared/components/AftercarePanel.vue'
import TipPanel from '@/components/TipPanel.vue'
import { formatDateTime } from '@shared/utils/date'
const route = useRoute()
const router = useRouter()
const order = ref<any>({})
const logs = ref<any[]>([])
const snapshot = ref<any>({})
const studentContact = ref<any>({})
const workerContact = ref<any>({})
async function contact() {
  try {
    await http.post('/im/sessions/' + order.value.orderNo)
    await router.push((worker ? '/worker/im/' : '/student/im/') + order.value.orderNo)
  } catch (error:any) { showFailToast(error.message || '暂时无法建立会话') }
}
const review = ref<any>(null)
const rating = ref(5)
const content = ref('')
const busy = ref(false)
const declineReason = ref('')
const actionError = ref('')
async function decline() {
  if (busy.value) return
  if (!declineReason.value.trim()) return showFailToast('请填写退回原因')
  busy.value = true
  try {
    await showConfirmDialog({ title:'退回工单池', message:'退回后将重新安排师傅，确认退回本工单？' })
    await http.put(`/order/worker/orders/${order.value.orderNo}/decline`, { reason:declineReason.value.trim() })
    showSuccessToast('已退回工单池')
    await router.push('/worker/orders')
  } catch (error:any) {
    if (error !== 'cancel' && error !== 'close') showFailToast(error.message || '退回失败')
  } finally {
    busy.value = false
  }
}
const confirmations: Record<string, { title:string; message:string; confirmButtonText:string }> = {
  pay: {title:'支付订单',message:'确认继续支付订单？支付结果将在本页更新。',confirmButtonText:'确认'},
  cancel: {title:'取消订单',message:'取消后本次预约将关闭，确认取消订单？',confirmButtonText:'确认'},
  refund: {title:'申请退款',message:'确认对这笔订单发起退款申请？处理进度可在订单中查看。',confirmButtonText:'确认'},
  confirm: {title:'确认验收',message:'请确认服务已经完成，再提交验收。',confirmButtonText:'确认'},
  complete: {title:'提交完工',message:'确认已完成服务并通知学生验收？',confirmButtonText:'确认'},
  accept: {title:'确认接单',message:'请核对服务需求、地址和预约时间，确认可以按时提供服务。',confirmButtonText:'确认接单'},
}
const worker = route.path.startsWith('/worker')
const statusMap: Record<string, string> = { PENDING_PAY: '待支付', PENDING_ACCEPT: '待接单', IN_PROGRESS: '服务中', WAIT_CONFIRM: '待验收', COMPLETED: '已完成', CANCELED: '已取消', REFUNDING: '退款处理中', REFUNDED: '已退款' }
async function load() {
  const response = await http.get(`/order/orders/${route.params.orderNo}`)
  order.value = response.data.data.order
  logs.value = response.data.data.logs || []
  snapshot.value = response.data.data.snapshot || {}
  studentContact.value = response.data.data.studentContact || {}
  workerContact.value = response.data.data.workerContact || {}
  if (!worker && order.value.status === 'COMPLETED') {
    const result = await http.get(`/review/reviews/${order.value.orderId}`)
    review.value = result.data.data
  }
}
async function action(name: string) {
  if (busy.value) return
  busy.value = true
  actionError.value = ''
  try {
    await showConfirmDialog({ ...confirmations[name], cancelButtonText:'取消', teleport:'body', closeOnClickOverlay:false })
    if (name === 'pay') {
      const response = await http.post('/payment/pay', { orderId: order.value.orderId, orderNo: order.value.orderNo, amount: order.value.actualAmount })
      if (response.data.data.channel === 'campus' && response.data.data.status === 'PAYING') {
        const launch = await http.get('/payment/orders/' + order.value.orderNo + '/launch')
        const checkoutUrl = launch.data.data.checkoutUrl
        if (!checkoutUrl || new URL(checkoutUrl).protocol !== 'https:') throw new Error('校园支付跳转地址无效')
        window.location.assign(checkoutUrl)
        return
      }
      // Payment events are durable and asynchronous. Refresh until the order receives confirmation.
      for (let attempt = 0; attempt < 5; attempt++) {
        await new Promise((resolve) => setTimeout(resolve, 1200))
        await load()
        if (order.value.status !== 'PENDING_PAY') break
      }
      showSuccessToast(order.value.status === 'PENDING_PAY' ? '支付已记录，订单状态同步中' : '支付成功')
    } else {
      const prefix = ['complete','accept'].includes(name) ? '/order/worker/orders' : '/order/orders'
      await http.put(`${prefix}/${order.value.orderNo}/${name}`, { reason: '用户取消' })
      showSuccessToast('操作成功')
    }
    await load()
  } catch (error: any) {
    if (error === 'cancel' || error === 'close') return
    actionError.value = error?.message || '操作失败，请重试'
    showFailToast(actionError.value)
  }
  finally { busy.value = false }
}
async function submitReview() {
  if (busy.value) return
  busy.value = true
  try { await http.post('/review/reviews', { orderId: order.value.orderId, rating: rating.value, content: content.value }); showSuccessToast('评价已提交审核'); await load() }
  catch (error: any) { showFailToast(error.message || '评价失败') }
  finally { busy.value = false }
}
async function upload(event: Event) {
  const files = (event.target as HTMLInputElement).files
  if (!files?.length || !review.value) return
  const body = new FormData()
  for (const file of files) body.append('files', file)
  try { await http.post(`/review/reviews/${review.value.id}/images`, body); showSuccessToast('图片已保存'); await load() }
  catch (error: any) { showFailToast(error.message || '上传失败') }
}
onMounted(() => load().catch((error) => showFailToast(error.message || '详情加载失败')))
</script>
<template>
  <div class="page">
    <van-nav-bar :title="worker ? '工单详情' : '订单详情'" left-arrow @click-left="router.back()" @click-right="load" right-text="刷新" />
    <div v-if="!worker && order.status === 'PENDING_PAY'" class="payment-next" role="status"><strong>{{ route.query.created ? '订单已创建，下一步请支付' : '订单待支付' }}</strong><p>请在创建后 15 分钟内完成支付。</p></div>
    <van-cell-group inset>
      <van-cell title="订单号" :value="order.orderNo" /><van-cell title="状态" :value="statusMap[order.status] || order.status" />
      <van-cell title="原价" :value="`¥${order.originalAmount ?? 0}`" /><van-cell title="优惠" :value="`¥${order.discountAmount ?? 0}`" />
      <van-cell title="实付金额" :value="`¥${order.actualAmount ?? 0}`" /><van-cell title="预约时间" :value="formatDateTime(order.appointmentTime)" />
    </van-cell-group>
    <van-cell-group inset title="服务与联系人">
      <van-cell title="服务" :value="snapshot.service?.name?.replace(/[（(]演示[）)]/g, '')" :label="snapshot.sku?.name" />
      <van-cell title="服务需求" :label="snapshot.serviceRequest || '无补充需求'" />
      <van-cell title="服务地点" :value="[snapshot.address?.campusName,snapshot.address?.buildingName,snapshot.address?.roomNumber].filter(Boolean).join(' ')" />
      <van-cell title="学生联系人" :value="snapshot.address?.contactName || studentContact.nickname" />
      <van-cell title="学生电话"><template #value><a :href="'tel:' + (snapshot.address?.contactPhone || studentContact.phone)">{{ snapshot.address?.contactPhone || studentContact.phone }}</a></template></van-cell>
      <van-cell title="服务师傅" :value="order.workerId ? workerContact.nickname || '师傅信息同步中' : '支付后等待接单或派单'" />
      <van-cell v-if="workerContact.phone" title="师傅电话"><template #value><a :href="'tel:' + workerContact.phone">{{ workerContact.phone }}</a></template></van-cell>
    </van-cell-group>
    <p v-if="actionError" class="action-error" role="alert">{{ actionError }}</p>
    <div class="actions">
      <van-button v-if="worker && order.status === 'PENDING_ACCEPT'" type="primary" :loading="busy" @click="action('accept')">接单</van-button>
      <van-button v-if="!worker && order.status === 'PENDING_PAY'" type="primary" :loading="busy" @click="action('pay')">支付</van-button>
      <van-button v-if="!worker && order.status === 'PENDING_PAY'" :disabled="busy" @click="action('cancel')">取消订单</van-button>
      <van-button v-if="!worker && ['PENDING_ACCEPT','IN_PROGRESS','WAIT_CONFIRM'].includes(order.status)" :disabled="busy" @click="action('refund')">申请退款</van-button>
      <van-button v-if="!worker && order.status === 'WAIT_CONFIRM'" type="success" :loading="busy" @click="action('confirm')">验收通过</van-button>
      <van-button v-if="worker && order.status === 'IN_PROGRESS'" type="primary" :loading="busy" @click="action('complete')">提交完工</van-button>
      <van-button v-if="order.workerId" @click="contact">{{ worker ? '联系学生' : '联系师傅' }}</van-button>
    </div>
    <van-cell-group v-if="worker && order.status === 'IN_PROGRESS'" inset>
      <van-field v-model="declineReason" label="退回原因" maxlength="400" />
      <van-button block :loading="busy" @click="decline">退回工单池</van-button>
    </van-cell-group>
    <van-cell-group v-if="!worker && order.status === 'COMPLETED'" inset title="服务评价">
      <template v-if="!review"><van-field label="评分"><template #input><van-rate v-model="rating" /></template></van-field><van-field v-model="content" label="评价" type="textarea" maxlength="500" /><van-button block :loading="busy" @click="submitReview">提交评价</van-button></template>
      <template v-else><van-cell :title="`评分 ${review.rating}`" :label="review.content" :value="review.status === 'APPROVED' ? '已发布' : '待审核'" /><van-field v-if="review.status === 'PENDING'" label="评价图片"><template #input><input type="file" accept="image/png,image/jpeg,image/webp" multiple @change="upload" /></template></van-field></template>
    </van-cell-group>
    <TipPanel v-if="!worker && order.status === 'COMPLETED' && order.workerId" :order-id="order.orderId" :worker-name="workerContact.nickname" />
    <van-cell-group inset title="服务进度"><van-cell v-for="item in logs" :key="item.logId" :title="item.remark" :label="formatDateTime(item.createTime)" /></van-cell-group>
    <AftercarePanel v-if="!worker && order.status === 'COMPLETED'" :order-no="order.orderNo" :completed="true" />
  </div>
</template>
<style scoped>.page { padding-bottom: 40px; }.actions { display:flex; flex-wrap:wrap; gap:8px; padding:16px; }.payment-next{margin:16px;padding:18px;background:#e4f2ed;color:#215d50;border-radius:12px}.payment-next p{margin-top:8px;font-size:13px}.action-error{margin:16px;color:#ad382b}</style>
