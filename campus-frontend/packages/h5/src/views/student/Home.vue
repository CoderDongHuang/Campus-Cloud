<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import http from '@shared/utils/request'
const router = useRouter()
const keyword = ref('')
const services = ref<any[]>([])
const categories = ref<any[]>([])
const selectedBusiness = ref('')
const loading = ref(false)
const businessStyles:Record<string, {icon:string; color:string}> = {
  校园报修:{icon:'setting-o',color:'#e5f3ed'},
  宿舍保洁:{icon:'brush-o',color:'#e8eefb'},
  洗衣服务:{icon:'cluster-o',color:'#f8eddd'},
  家电维修:{icon:'underway-o',color:'#f5e9ee'},
  电脑维护:{icon:'desktop-o',color:'#e8eefb'},
  校园代取:{icon:'logistics',color:'#e8eefb'},
  自定义服务:{icon:'edit',color:'#ece8f7'},
  自行车维修:{icon:'logistics',color:'#edf3de'},
  宿舍搬运:{icon:'bag-o',color:'#faebdf'},
  生活安装:{icon:'edit',color:'#ece8f7'},
}
const businesses = computed(() => ['校园报修', ...categories.value.filter(item => item.name !== '校园报修').map(item => item.name)]
  .map(name => ({name,...(businessStyles[name] || {icon:'apps-o',color:'#e5efef'})})))
async function loadServices() {
  loading.value = true
  try {
    const category = categories.value.find(item => item.name === selectedBusiness.value)
    if (selectedBusiness.value && !category) { services.value = []; return }
    services.value = (await http.get('/product/spu/list', { params:{ categoryId:category?.id, keyword:keyword.value.trim() || undefined } })).data.data || []
  } catch (error:any) { showFailToast(error.message || '服务加载失败') }
  finally { loading.value = false }
}
function selectBusiness(name:string) {
  if (name === '校园报修') { router.push('/student/maintenance'); return }
  selectedBusiness.value = name
  loadServices()
}
onMounted(async () => {
  try { categories.value = (await http.get('/product/categories/tree')).data.data || [] }
  catch (error:any) { showFailToast(error.message || '分类加载失败') }
  await loadServices()
})
</script>
<template>
  <div class="home">
    <header><div><h1>校享云</h1><p>校园生活服务</p></div><button class="plain-button" @click="router.push('/student/addresses')"><van-icon name="location-o" /> 服务地址</button></header>
    <form class="search" @submit.prevent="loadServices"><van-icon name="search" size="20" /><input v-model="keyword" aria-label="搜索服务" placeholder="搜索维修、保洁、代取等服务" /><button>搜索</button></form>
    <section class="business-grid" aria-label="校园业务">
      <button v-for="business in businesses" :key="business.name" :class="{selected:selectedBusiness === business.name}" @click="selectBusiness(business.name)">
        <span class="business-icon" :style="{background:business.color}"><van-icon :name="business.icon" size="27" /></span>
        <strong>{{ business.name }}</strong>
      </button>
    </section>
    <button class="coupon-entry" @click="router.push('/student/coupon')"><span><strong>校园优惠</strong><small>查看可领优惠券与已领券</small></span><van-icon name="arrow" /></button>
    <div class="section-heading"><h2>{{ selectedBusiness || '全部服务' }}</h2><button v-if="selectedBusiness" class="plain-button" @click="selectedBusiness=''; loadServices()">查看全部</button></div>
    <van-loading v-if="loading" class="loading" />
    <div v-else class="service-list">
      <button v-for="spu in services" :key="spu.id" class="service-card" @click="router.push('/student/service/' + spu.id)">
        <span class="service-icon"><van-icon name="bag-o" size="30" /></span>
        <span class="service-info"><strong>{{ spu.name }}</strong><small>{{ spu.description }}</small><b>{{ spu.startingPrice == null ? '查看规格与价格' : '¥' + Number(spu.startingPrice).toFixed(2) + ' 起' }}</b></span><van-icon name="arrow" />
      </button>
      <van-empty v-if="!services.length" description="当前分类暂无已上架服务"><van-button size="small" @click="selectedBusiness='';keyword='';loadServices()">查看全部服务</van-button></van-empty>
    </div>
  </div>
</template>
<style scoped>
.home { max-width:760px; margin:auto; padding:24px 18px; }
header,.section-heading { display:flex; justify-content:space-between; align-items:center; }
h1 { font-size:27px; margin:0; letter-spacing:1px; } header p { margin:6px 0 0; color:#6d8187; font-size:13px; }
.plain-button { border:0; background:none; color:#117e78; padding:8px 0; font-size:13px; }
.search { margin:24px 0; background:#fff; border:1px solid #e4eceb; border-radius:14px; display:flex; align-items:center; gap:10px; padding:12px 14px; }
.search input { min-width:0; flex:1; border:0; outline:none; background:none; font-size:14px; }
.search button { background:none; border:0; color:#117e78; }
.business-grid { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:10px; }
.business-grid button { text-align:center; align-items:center; padding:14px 2px; background:#fff; border:1px solid transparent; border-radius:14px; display:flex; flex-direction:column; gap:9px; color:inherit; }
.business-grid button.selected { border-color:#117e78; } .business-icon { display:grid; place-items:center; width:48px; height:48px; border-radius:14px; }
.business-grid strong { font-size:12px; } small { color:#7a898f; line-height:1.5; font-size:12px; }
.coupon-entry { width:100%; margin-top:20px; display:flex; justify-content:space-between; align-items:center; text-align:left; padding:18px; border:0; border-radius:16px; background:#e3efea; color:#23574c; }
.coupon-entry span { display:flex; flex-direction:column; gap:5px; } .coupon-entry small { color:#54786e; }
h2 { font-size:19px; margin:26px 0 14px; } .service-list { display:flex; flex-direction:column; gap:12px; }
.service-card { width:100%; display:flex; gap:14px; align-items:center; padding:18px 14px; border:0; background:#fff; border-radius:16px; text-align:left; color:inherit; }
.service-icon { background:#f1f5f4; padding:16px; border-radius:12px; color:#54807b; } .service-info { flex:1; min-width:0; display:flex; flex-direction:column; gap:7px; } .service-info b { font-size:14px; color:#117e78; } .loading { padding:30px; text-align:center; }
</style>
