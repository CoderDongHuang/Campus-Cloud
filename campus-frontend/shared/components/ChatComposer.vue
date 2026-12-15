<script setup lang="ts">
import { computed, ref, watch } from 'vue'
const props = defineProps<{ modelValue:string; busy:boolean; disabled?:boolean; support?:boolean; friend?:boolean; actions?:boolean; admin?:boolean; status?:string; rated?:boolean; worker?:boolean; related?:string }>()
const emit = defineEmits<{ 'update:modelValue':[value:string]; send:[]; image:[file:File]; order:[session:string]; support:[]; rate:[] }>()
const panel = ref('')
const orderNo = ref('')
const picker = ref<HTMLInputElement>()
const input = ref<HTMLTextAreaElement>()
const canShareOrder = computed(() => props.support || props.related || props.friend)
const questions = computed(() => props.worker ? ['提现进度如何查询？','如何接单和提交完工？','如何修改收款账户？'] : ['订单进度如何查询？','如何申请退款？','如何修改预约信息？'])
const phrases = computed(() => props.worker ? ['你好，我正在前往服务地点。','请确认方便上门的时间。','服务已完成，请验收。'] : ['你好，请问预计几点到？','我在预约地址等你。','谢谢，辛苦了。'])
watch(() => props.modelValue, () => { if (input.value) { input.value.style.height='24px'; input.value.style.height=Math.min(input.value.scrollHeight,96)+'px' } })
function quick(value:string) { emit('update:modelValue', value); emit('send'); panel.value = '' }
function selected(event:Event) { const target = event.target as HTMLInputElement; const file = target.files?.[0]; if (file) emit('image',file); target.value=''; panel.value='' }
function shareOrder() { const id=props.related || orderNo.value.trim(); if (id) { emit('order',id); panel.value='' } }
</script>
<template>
  <footer class="chat-input">
    <div v-if="actions && !admin" class="quick-actions">
      <button :disabled="busy || status === 'WAITING' || status === 'ACTIVE'" @click="emit('support')">{{ status === 'WAITING' ? '等待人工' : status === 'ACTIVE' ? '人工服务中' : '转人工客服' }}</button>
      <button :disabled="busy || status !== 'ENDED' || rated" @click="emit('rate')">{{ rated ? '已评价' : '评价客服' }}</button>
      <div class="quick-questions" aria-label="常见问题"><button v-for="question in questions" :key="question" :disabled="busy" @click="quick(question)">{{ question }}</button></div>
    </div>
    <form class="input-row" @submit.prevent="emit('send')">
      <textarea ref="input" :value="modelValue" aria-label="消息内容" placeholder="输入消息" maxlength="2000" rows="1" :disabled="disabled" @input="emit('update:modelValue',($event.target as HTMLTextAreaElement).value)" @keydown.enter.exact="event => { if (!event.isComposing) { event.preventDefault(); emit('send') } }" />
      <button type="button" :disabled="disabled || busy" class="icon-button" aria-label="表情" :aria-expanded="panel === 'emoji'" @click="panel=panel === 'emoji' ? '' : 'emoji'">☺</button>
      <button type="button" class="icon-button order-icon" aria-label="关联订单" :aria-expanded="panel === 'order'" @click="panel=panel === 'order' ? '' : 'order'">▤</button>
      <button v-if="modelValue.trim()" type="submit" class="send-button" :disabled="busy || disabled">{{ busy ? '发送中' : '发送' }}</button>
      <button v-else type="button" :disabled="disabled || busy" class="icon-button" aria-label="更多功能" :aria-expanded="panel === 'more'" @click="panel=panel === 'more' ? '' : 'more'">＋</button>
    </form>
    <div v-if="panel && !disabled" class="panel">
      <div v-if="panel === 'emoji'" class="emoji-grid"><button v-for="emoji in ['😊','😃','👍','🙏','👌','🎉','🌹','❤️','🤝','✅','🛠️','🚲']" :key="emoji" @click="emit('update:modelValue', modelValue+emoji)">{{ emoji }}</button></div>
      <div v-else-if="panel === 'more'" class="tool-grid"><button aria-label="图片" @click="picker?.click()"><span>▧</span>图片</button><button aria-label="关联订单" @click="panel='order'"><span>▤</span>关联订单</button><button aria-label="常用语" @click="panel='phrases'"><span>☷</span>常用语</button></div>
      <div v-else-if="panel === 'phrases'" class="phrases"><button v-for="phrase in phrases" :key="phrase" :disabled="busy" @click="quick(phrase)">{{ phrase }}</button></div>
      <form v-else-if="panel === 'order'" class="order-share" @submit.prevent="shareOrder"><p>{{ friend ? "可以和订单里的学生或师傅分享这笔订单。" : canShareOrder ? "选择当前订单，或输入要咨询的订单编号。" : "请在订单沟通、好友私聊或客服会话中发送订单。" }}</p><input v-if="canShareOrder && !related" v-model="orderNo" aria-label="订单编号" placeholder="输入订单编号或报修编号" /><span v-else-if="related">{{ related }}</span><button v-if="canShareOrder" :disabled="busy || (!related && !orderNo.trim())">发送订单</button></form>
    </div>
    <input ref="picker" class="file-input" type="file" accept="image/png,image/jpeg,image/webp" @change="selected" />
  </footer>
</template>
<style scoped>
.chat-input{flex-shrink:0;background:#f6f7f8;border-top:1px solid #e6e9e8;padding-bottom:env(safe-area-inset-bottom)}.quick-actions,.quick-questions{display:flex;gap:8px}.quick-actions{padding:10px 12px 6px}.quick-questions{min-width:0;overflow-x:auto;scrollbar-width:none}.quick-actions button{flex-shrink:0;border:0;background:#fff;color:#33413c;border-radius:10px;font-size:12px;padding:10px 12px}.input-row{display:flex;align-items:flex-end;gap:5px;padding:8px 10px 12px}.input-row textarea{display:block;flex:1;min-width:0;min-height:44px;max-height:116px;border:0;border-radius:10px;background:#fff;resize:none;line-height:24px;padding:10px 12px;color:inherit;font:inherit;outline:none}.icon-button{flex-shrink:0;width:35px;height:44px;padding:0;border:0;border-radius:9px;background:#fff;font-size:28px;line-height:1;color:#263532;cursor:pointer}.order-icon{font-size:25px}.send-button,.order-share button{border:0;border-radius:8px;background:#117e78;color:#fff;padding:11px;font-size:13px;height:44px}.panel{padding:14px 16px 20px;max-height:220px;overflow:auto}.emoji-grid{display:grid;grid-template-columns:repeat(6,1fr);gap:15px}.emoji-grid button{font-size:26px;border:0;background:none}.tool-grid{display:flex;gap:24px}.tool-grid button{display:flex;align-items:center;flex-direction:column;gap:8px;border:0;background:none;font-size:12px}.tool-grid span{display:grid;place-items:center;width:52px;height:52px;background:white;border-radius:12px;font-size:29px}.phrases{display:flex;flex-direction:column;gap:8px}.phrases button{background:white;border:0;border-radius:8px;padding:12px;text-align:left;color:inherit}.order-share{display:flex;flex-wrap:wrap;gap:10px;align-items:center}.order-share p{width:100%;font-size:12px;color:#718189;margin:0}.order-share input{min-width:0;flex:1;background:#fff;border:1px solid #d4dfdb;border-radius:8px;padding:10px}.file-input{display:none}button:disabled{opacity:.45;cursor:default}
</style>
