<script setup lang="ts">
import { computed, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import http from '@shared/utils/request'

const props = defineProps<{ skills?: string[] }>()
const emit = defineEmits<{ saved:[skills:string[]] }>()
const groups = [
  { name:'校园维修', items:[['ELECTRICAL','电路维修'],['PLUMBING','水管卫浴'],['LOCK','门窗锁具'],['FURNITURE','家具维修'],['NETWORK','网络调试']] },
  { name:'保洁服务', items:[['ROOM_CLEANING','宿舍保洁'],['DEEP_CLEANING','深度清洁'],['AIRCON_CLEANING','空调清洗'],['APPLIANCE_CLEANING','家电清洗']] },
  { name:'洗护服务', items:[['LAUNDRY','日常洗衣'],['BEDDING','床品洗护'],['SHOE_CLEANING','鞋靴清洗'],['DRY_CLEANING','衣物干洗']] },
  { name:'校园生活', items:[['BICYCLE_REPAIR','自行车维修'],['CAMPUS_PICKUP','校园代取'],['CUSTOM_SERVICE','自定义服务']] },
  { name:'家电维修', items:[['AIRCON_REPAIR','空调维修'],['WASHER_REPAIR','洗衣机维修'],['FRIDGE_REPAIR','冰箱维修'],['HEATER_REPAIR','热水器维修'],['SMALL_APPLIANCE','小家电维修']] },
]
const names = Object.fromEntries(groups.flatMap(group => group.items))
const labels = computed(() => (props.skills || []).map(code => names[code] || code))
const editing = ref(false)
const selected = ref<string[]>([])
const saving = ref(false)
function edit() { selected.value = [...(props.skills || [])]; editing.value = true }
async function save() {
  if (saving.value) return
  saving.value = true
  try {
    await http.put('/auth/profile', { serviceSkills:JSON.stringify(selected.value) })
    emit('saved', [...selected.value])
    editing.value = false
    showSuccessToast('擅长服务已保存')
  } catch (failure:any) { showFailToast(failure.message || '技能保存失败') }
  finally { saving.value = false }
}
</script>

<template>
  <section class="skills">
    <header><h2>擅长服务</h2><van-button size="small" plain type="primary" @click="edit">选择技能</van-button></header>
    <div v-if="labels.length" class="tags"><van-tag v-for="label in labels" :key="label" size="large" color="#e6f3ee" text-color="#276957">{{ label }}</van-tag></div>
    <p v-else>选择你可以提供的服务，保存后会展示在这里。</p>
    <van-popup v-model:show="editing" position="bottom" round closeable :close-on-click-overlay="!saving">
      <div class="editor"><h2>选择擅长服务</h2><van-checkbox-group v-model="selected"><section v-for="group in groups" :key="group.name"><h3>{{ group.name }}</h3><div class="options"><van-checkbox v-for="[code,label] in group.items" :key="code" :name="code" shape="square">{{ label }}</van-checkbox></div></section></van-checkbox-group><van-button block type="primary" :loading="saving" @click="save">保存技能</van-button></div>
    </van-popup>
  </section>
</template>

<style scoped>
.skills{margin:18px 16px;padding:18px;border-radius:15px;background:#fff}header{display:flex;align-items:center;justify-content:space-between}h2{margin:0;font-size:17px}.tags{display:flex;flex-wrap:wrap;gap:10px;margin-top:16px}p{color:#718189;font-size:13px;line-height:1.7}.editor{padding:26px 20px calc(22px + env(safe-area-inset-bottom));max-height:80dvh;overflow:auto}.editor h3{font-size:15px;margin:24px 0 16px}.options{display:grid;grid-template-columns:1fr 1fr;gap:18px 12px;font-size:14px}.editor .van-button{margin-top:28px}
</style>
