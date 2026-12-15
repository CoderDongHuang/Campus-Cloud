<script setup lang="ts">
import { onMounted, ref } from 'vue'
import http from '@shared/utils/request'
import { showFailToast, showSuccessToast } from 'vant'
const methods:Record<string,string> = { BANK:'银行卡', ALIPAY:'支付宝', WECHAT:'微信' }
const accounts = ref<any[]>([])
const editing = ref(false)
const saving = ref(false)
const form = ref({method:'BANK',recipientName:'',account:'',bankName:''})
async function load() {
  try { accounts.value = (await http.get('/settlement/payout-accounts')).data.data || [] }
  catch (error:any) { showFailToast(error.message || '收款账户加载失败') }
}
function edit(method:string) {
  const row = accounts.value.find(item => item.method === method)
  form.value = {method,recipientName:row?.recipientName || '',account:'',bankName:row?.bankName || ''}
  editing.value = true
}
async function save() {
  if (saving.value) return
  if (!form.value.recipientName.trim() || !form.value.account.trim()
      || form.value.method === 'BANK' && !form.value.bankName.trim()) {
    showFailToast('请填写完整收款信息')
    return
  }
  saving.value = true
  try {
    await http.put('/settlement/payout-accounts',form.value)
    editing.value = false
    showSuccessToast('收款账户已保存')
    await load()
  } catch (error:any) {
    showFailToast(error.message || '保存失败')
  } finally {
    saving.value = false
  }
}
onMounted(load)
</script>
<template>
  <van-cell-group inset title="收款账户">
    <van-cell v-for="account in accounts" :key="account.id" :title="methods[account.method]" :value="account.account" :label="[account.recipientName,account.bankName].filter(Boolean).join(' · ')" />
    <van-cell v-for="(name,method) in methods" :key="method" :title="(accounts.some(item => item.method === method) ? '修改' : '绑定') + name" is-link @click="edit(String(method))" />
  </van-cell-group>
  <van-popup v-model:show="editing" round position="bottom" :closeable="!saving" :close-on-click-overlay="!saving">
    <div class="form">
      <h2>绑定{{ methods[form.method] }}</h2>
      <van-field v-model="form.recipientName" label="收款人姓名" maxlength="50" placeholder="本人真实姓名" />
      <van-field v-if="form.method === 'BANK'" v-model="form.bankName" label="开户银行" maxlength="100" placeholder="银行名称及支行" />
      <van-field v-model="form.account" :label="form.method === 'BANK' ? '银行卡号' : form.method === 'WECHAT' ? '微信号' : '支付宝账号'" maxlength="100" placeholder="填写完整账号" />
      <p class="hint">{{ form.method === 'BANK' ? '填写本人 12–19 位银行卡号，并填写开户银行。' : form.method === 'WECHAT' ? '微信号为 6–64 位，可包含字母、数字、下划线和连字符。' : '填写本人支付宝绑定的手机号或邮箱。' }}</p>
      <van-button block type="primary" :loading="saving" @click="save">保存收款信息</van-button>
    </div>
  </van-popup>
</template>
<style scoped>.form{padding:26px 16px calc(24px + env(safe-area-inset-bottom))}.form h2{margin:0 0 16px;font-size:18px}.form .van-button{margin-top:20px}.hint{padding:10px 16px;color:#718189;font-size:12px;line-height:1.7}</style>
