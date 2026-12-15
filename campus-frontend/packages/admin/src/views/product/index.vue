<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http from '@shared/utils/request'
import { ElMessage } from 'element-plus'

const templates = [
  { name:'自行车维修', description:'校内自行车检修，请填写车型和故障情况。', specs:['补胎','刹车调试','链条调试'] },
  { name:'校园代取', description:'从校内指定地点取件并送至服务地址，请填写取件地点和物品信息。', specs:['小件代取','中件代取','多件代取'] },
  { name:'自定义服务', description:'按时长预约校内协助，请写明任务内容、范围和完成要求。', specs:['协助 30 分钟','协助 60 分钟','协助 120 分钟'] },
]
const publishing = ref(false)
const campusDialog = ref(false)
const campusForm = ref<{name:string, description:string, options:{name:string,price?:number,stock:number,duration:number}[]}>({name:'', description:'', options:[]})
function prepare(template:typeof templates[number]) {
  campusForm.value = {
    name:template.name, description:template.description,
    options:template.specs.map((name,index) => ({name, stock:10, duration:template.name === '自定义服务' ? [30,60,120][index] : 30})),
  }
  campusDialog.value = true
}
async function publish() {
  if (publishing.value) return
  if (!campusForm.value.description.trim() || campusForm.value.options.some(item => !item.name.trim() || !item.price || !item.stock || !item.duration)) {
    return ElMessage.warning('请填写服务说明、规格名称、价格、库存和时长')
  }
  publishing.value = true
  try {
    await http.post('/product/admin/campus-services', campusForm.value)
    campusDialog.value = false
    keyword.value = ''
    await Promise.all([fetchCategories(), fetchSpu()])
    ElMessage.success('服务已上架')
  } catch (error:any) { ElMessage.error(error.message || '上架失败') }
  finally { publishing.value = false }
}
const categories = ref<any[]>([])
const spuList = ref<any[]>([])
const loading = ref(false)
const keyword = ref('')
const dialogVisible = ref(false)
const categoryDialog = ref(false)
const categoryName = ref('')
const skuDialog = ref(false)
const activeProduct = ref<any>(null)
const skus = ref<any[]>([])
const skuForm = ref<any>({name:'',price:0,stock:100,duration:60})
const saving = ref(false)
async function saveCategory() {
  if (!categoryName.value.trim()) return ElMessage.warning('请输入类目名称')
  try { await http.post('/product/admin/categories',{name:categoryName.value.trim()}); categoryDialog.value=false; categoryName.value=''; await fetchCategories(); ElMessage.success('类目已创建') }
  catch (error:any) { ElMessage.error(error.message || '创建失败') }
}
async function manageSkus(product:any) {
  activeProduct.value = product
  skuForm.value = {name:'',price:0,stock:100,duration:60}
  try { skus.value=(await http.get('/product/spu/' + product.id)).data.data.skus || []; skuDialog.value=true }
  catch (error:any) { ElMessage.error(error.message || '规格加载失败') }
}
async function saveSku() {
  if (!skuForm.value.name.trim() || Number(skuForm.value.price) < 0 || !Number.isInteger(skuForm.value.stock) || skuForm.value.stock < 0) return ElMessage.warning('请填写有效的规格、价格和库存')
  saving.value = true
  try {
    const data = {...skuForm.value,spuId:activeProduct.value.id,originalPrice:skuForm.value.price}
    if (skuForm.value.id) await http.put('/product/admin/sku/' + skuForm.value.id,data)
    else await http.post('/product/admin/sku',data)
    await manageSkus(activeProduct.value); await fetchSpu(); ElMessage.success('规格已保存')
  } catch (error:any) { ElMessage.error(error.message || '保存失败') }
  finally { saving.value=false }
}
const form = ref({ name: '', description: '', categoryId: null as any, status: 1, salesCount: 0 })

async function fetchCategories() {
  try { const res = await http.get('/api/v1/product/categories/tree'); categories.value = res.data.data } catch { /* 降级 */ }
}
async function fetchSpu() {
  loading.value = true
  try { const res = await http.get('/api/v1/product/spu/list', { params: { keyword: keyword.value || undefined } }); spuList.value = res.data.data } catch { /* 降级 */ }
  loading.value = false
}
async function saveSpu() {
  if (!form.value.name) { ElMessage.warning('请输入商品名称'); return }
  await http.post('/api/v1/product/admin/spu', form.value)
  ElMessage.success('创建成功')
  dialogVisible.value = false
  form.value = { name: '', description: '', categoryId: null, status: 1, salesCount: 0 }
  fetchSpu()
}
async function toggleStatus(row: any) {
  const newStatus = row.status === 1 ? 0 : 1
  await http.put(`/api/v1/product/admin/spu/${row.id}/status`, { status: newStatus })
  ElMessage.success(newStatus ? '已上架' : '已下架')
  fetchSpu()
}
onMounted(() => { fetchCategories(); fetchSpu() })
</script>

<template>
  <div>
    <div class="page-header"><h2>商品管理</h2><div><el-button @click="categoryDialog=true">新增类目</el-button><el-button type="primary" @click="dialogVisible = true">+ 新建商品</el-button></div></div>
    <div class="toolbar">校园服务模板
      <el-button v-for="item in templates" :key="item.name" @click="prepare(item)">{{ item.name }}</el-button>
    </div>
    <el-dialog v-model="campusDialog" :title="'上架' + campusForm.name" width="780px">
      <el-input v-model="campusForm.description" type="textarea" maxlength="300" placeholder="服务说明" />
      <el-table :data="campusForm.options">
        <el-table-column label="规格" width="200"><template #default="{row}"><el-input v-model="row.name" maxlength="40" /></template></el-table-column>
        <el-table-column label="价格（元）"><template #default="{row}"><el-input-number v-model="row.price" :min="0.01" :max="99999" :precision="2" :controls="false" /></template></el-table-column>
        <el-table-column label="库存"><template #default="{row}"><el-input-number v-model="row.stock" :min="1" :precision="0" /></template></el-table-column>
        <el-table-column label="时长（分钟）"><template #default="{row}"><el-input-number v-model="row.duration" :min="1" :max="1440" :precision="0" /></template></el-table-column>
      </el-table>
      <template #footer><el-button type="primary" :loading="publishing" @click="publish">确认上架</el-button></template>
    </el-dialog>
    <el-row :gutter="20">
      <el-col :span="6">
        <el-card header="服务类目">
          <div v-for="cat in categories" :key="cat.id" class="cat-item">
            <div class="cat-parent">{{ cat.icon || '📂' }} {{ cat.name }}</div>
            <div v-if="cat.children"><div v-for="sub in cat.children" :key="sub.id" class="cat-child">{{ sub.name }}</div></div>
          </div>
        </el-card>
      </el-col>
      <el-col :span="18">
        <el-card>
          <div class="toolbar"><el-input v-model="keyword" placeholder="搜索商品..." style="width:260px" clearable @change="fetchSpu" /></div>
          <el-table :data="spuList" v-loading="loading" style="margin-top:12px">
            <el-table-column prop="id" label="ID" width="80" />
            <el-table-column prop="name" label="名称" />
            <el-table-column prop="salesCount" label="销量" width="80" />
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{ row }"><el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '上架' : '下架' }}</el-tag></template>
            </el-table-column>
            <el-table-column label="操作" width="200">
              <template #default="{ row }">
                <el-button size="small" text @click="toggleStatus(row)">{{ row.status === 1 ? '下架' : '上架' }}</el-button>
                <el-button size="small" text @click="manageSkus(row)">规格与价格</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="dialogVisible" title="新建商品" width="480px">
      <el-form :model="form" label-width="80px">
        <el-form-item label="名称"><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="描述"><el-input v-model="form.description" type="textarea" /></el-form-item>
        <el-form-item label="类目">
          <el-select v-model="form.categoryId" placeholder="选择类目">
            <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="dialogVisible = false">取消</el-button><el-button type="primary" @click="saveSpu">保存</el-button></template>
    </el-dialog>
    <el-dialog v-model="categoryDialog" title="新增服务类目" width="420px"><el-input v-model="categoryName" placeholder="例如宿舍保洁" maxlength="50" /><template #footer><el-button @click="saveCategory">保存类目</el-button></template></el-dialog>
    <el-dialog v-model="skuDialog" :title="(activeProduct?.name || '') + ' · 规格与价格'" width="640px">
      <el-table :data="skus"><el-table-column prop="name" label="规格" /><el-table-column prop="price" label="价格（元）" /><el-table-column prop="stock" label="库存" /><el-table-column label="操作"><template #default="{row}"><el-button text @click="skuForm={...row}">编辑</el-button></template></el-table-column></el-table>
      <el-form label-width="110px" style="margin-top:20px"><el-form-item label="规格名称"><el-input v-model="skuForm.name" /></el-form-item><el-form-item label="价格（元）"><el-input-number v-model="skuForm.price" :min="0" :precision="2" /></el-form-item><el-form-item label="库存"><el-input-number v-model="skuForm.stock" :min="0" :precision="0" /></el-form-item><el-form-item label="时长（分钟）"><el-input-number v-model="skuForm.duration" :min="1" :precision="0" /></el-form-item></el-form>
      <template #footer><el-button @click="skuForm={name:'',price:0,stock:100,duration:60}">新增规格</el-button><el-button type="primary" :loading="saving" @click="saveSku">保存规格</el-button></template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; }
.page-header h2 { margin: 0; font-size: 20px; }
.cat-item { margin-bottom: 12px; }
.cat-parent { font-weight: 600; color: #333; font-size: 14px; }
.cat-child { font-size: 13px; color: #666; padding: 2px 0 2px 20px; cursor: pointer; }
.cat-child:hover { color: #409EFF; }
.toolbar { display: flex; gap: 12px; }
</style>
