const catalog = [
  { name:'宿舍保洁', products:[
    { name:'宿舍基础保洁', description:'清洁宿舍地面、桌面及可触及公共区域，按房间面积选择。个人物品请提前收好。', skus:[
      ['单人床位区域 · 约 8㎡',19,30],['四人间整屋 · 20㎡以内',39,60],['六人间整屋 · 30㎡以内',59,90],
    ] },
    { name:'宿舍深度保洁', description:'地面、桌柜外表、门窗内侧及卫生死角清洁，含基础整理。贵重物品与危险作业由同学提前确认。', skus:[
      ['小寝室深度清洁 · 20㎡以内',79,120],['大寝室深度清洁 · 30㎡以内',109,150],['毕业空寝清洁 · 30㎡以内',139,180],
    ] },
    { name:'卫生间与阳台清洁', description:'清洁宿舍独立卫生间或阳台，包含台盆、地面和常见水垢处理。', skus:[
      ['独立卫生间 · 5㎡以内',35,45],['阳台清洁 · 5㎡以内',25,30],['卫生间与阳台组合',55,75],
    ] },
  ] },
  { name:'洗衣服务', products:[
    { name:'日常衣物清洗', description:'普通可水洗衣物分类清洗、烘干与折叠，预约时间为上门收衣时间。贴身衣物与特殊面料请单独处理。', skus:[
      ['日常衣物 · 3kg以内',18,30],['日常衣物 · 5kg以内',28,30],['日常衣物 · 8kg以内',42,45],
    ] },
    { name:'床品清洗护理', description:'被套、床单、枕套常规水洗烘干，预约上门收取，收取时确认洗标与交付时间。', skus:[
      ['单人床三件套 · 1套',25,30],['双人床四件套 · 1套',35,30],['单人床三件套 · 2套',45,45],
    ] },
    { name:'鞋靴清洗', description:'帆布鞋、运动鞋与短靴分材质清洁。皮革、掉色和开胶情况在收取时确认。', skus:[
      ['帆布鞋 · 1双',19,30],['运动鞋 · 1双',29,30],['短靴清洁 · 1双',39,45],
    ] },
  ] },
  { name:'家电维修', products:[
    { name:'家电上门检测', description:'对指定家电进行故障排查并给出处理建议，价格为检测服务费。涉及配件或额外维修时先确认费用。', skus:[
      ['小家电检测 · 1台',29,45],['洗衣机检测 · 1台',39,60],['冰箱检测 · 1台',49,60],
    ] },
    { name:'空调清洗养护', description:'对可安全触及的室内机滤网与面板进行清洁。高空作业及室外机处理需由学校确认。', skus:[
      ['挂机滤网与面板清洁 · 1台',49,60],['挂机深度清洗 · 1台',89,90],['柜机清洗 · 1台',119,120],
    ] },
    { name:'小家电清洁保养', description:'按所选家电进行外部、可拆部件和常用接触面的清洁保养，开始服务前确认设备状况。', skus:[
      ['电风扇清洁 · 1台',25,45],['饮水机清洁 · 1台',39,60],['洗衣机内筒清洁 · 1台',59,90],
    ] },
  ] },
  { name:'电脑维护', products:[
    { name:'电脑系统维护', description:'系统故障诊断、驱动与常用软件配置。同学提前备份数据并准备正版软件授权，操作过程现场确认。', skus:[
      ['系统与网络诊断 · 1台',29,45],['驱动及软件配置 · 1台',49,60],['系统安装与基础配置 · 1台',79,120],
    ] },
    { name:'电脑清灰散热', description:'清理电脑积尘并检查散热，拆机前确认设备型号、保修状态与风险。', skus:[
      ['台式机清灰 · 1台',49,60],['笔记本外部与风道清洁 · 1台',59,60],['笔记本拆机清灰及硅脂维护 · 1台',99,120],
    ] },
    { name:'电脑配件安装', description:'协助安装同学自备且兼容的配件，包含安装前检查及安装后基础测试。', skus:[
      ['内存安装 · 1台',29,30],['固态硬盘安装 · 1台',49,60],['外设与显示器调试 · 1套',29,45],
    ] },
  ] },
  { name:'自行车维修', products:[
    { name:'自行车轮胎维护', description:'普通自行车轮胎检查与维护。补胎材料包含在补胎规格内，更换内胎由同学自备兼容配件。', skus:[
      ['轮胎检查与充气 · 1辆',9,15],['补胎 · 1处',19,30],['自备内胎更换 · 1轮',25,30],
    ] },
    { name:'自行车刹车与变速调校', description:'检查普通自行车刹车和变速机构，调整松紧与定位。需更换零件时提前确认。', skus:[
      ['前后刹车调校 · 1辆',25,30],['变速系统调校 · 1辆',29,45],['刹车与变速组合调校 · 1辆',45,60],
    ] },
    { name:'自行车清洁保养', description:'车架与传动部件清洁、链条润滑和基础紧固检查。', skus:[
      ['车架基础清洁 · 1辆',19,30],['链条清洁润滑 · 1辆',29,45],['整车基础保养 · 1辆',49,60],
    ] },
  ] },
  { name:'宿舍搬运', products:[
    { name:'宿舍行李搬运', description:'在校内约定起终点搬运行李，单件限 15kg。楼梯超过三层、大件或特殊物品请先与师傅确认。', skus:[
      ['同楼搬运 · 3件以内',25,30],['同校区搬运 · 5件以内',49,60],['同校区搬运 · 8件以内',79,90],
    ] },
    { name:'毕业打包整理', description:'协助分类、装箱与封箱。纸箱由同学自备，贵重物品本人保管。', skus:[
      ['个人床位打包 · 1小时',39,60],['个人行李整理 · 2小时',69,120],['双人协助整理 · 2小时',129,120],
    ] },
    { name:'校内物品取送', description:'同校区内按预约时间取送学习生活物品，单件限 10kg。交接时核对物品与收件联系方式。', skus:[
      ['小件取送 · 1件3kg以内',9,30],['中件取送 · 1件10kg以内',15,45],['多件取送 · 3件合计15kg以内',25,60],
    ] },
  ] },
  { name:'生活安装', products:[
    { name:'宿舍收纳组装', description:'组装同学自备的简易收纳家具，安装前核对配件与学校宿舍管理要求。', skus:[
      ['桌面收纳架 · 1件',19,30],['鞋架或小书架 · 1件',29,45],['简易衣柜 · 1件',49,90],
    ] },
    { name:'宿舍床品安装', description:'协助安装同学自备的床帘、蚊帐及床铺用品，使用安全固定方式。', skus:[
      ['蚊帐安装 · 1床',19,30],['床帘与支架安装 · 1床',29,45],['床帘蚊帐组合安装 · 1床',39,60],
    ] },
    { name:'生活用品安装调试', description:'协助安装和调试同学自备的普通生活用品，开始前核对使用环境与校方要求。', skus:[
      ['台灯或桌面支架安装 · 1件',15,30],['免打孔置物架安装 · 1件',25,45],['路由器安装及联网调试 · 1台',39,60],
    ] },
  ] },
]

const legacyNames = new Map([
  ['宿舍基础保洁','宿舍基础保洁（演示）'],
  ['日常衣物清洗','标准衣物清洗（演示）'],
  ['家电上门检测','家电上门检测（演示）'],
])

async function seedCatalog({baseUrl,phone,password}) {
  if (!phone || !password) throw new Error('请设置 CAMPUS_ADMIN_PHONE 和 CAMPUS_ADMIN_PASSWORD')
  let accessToken
  async function request(path, method = 'GET', body) {
    const response = await fetch(baseUrl.replace(/\/$/, '') + '/api/v1' + path, {
      method, headers:{'Content-Type':'application/json',...(accessToken ? {Authorization:'Bearer ' + accessToken} : {})},
      body:body === undefined ? undefined : JSON.stringify(body), signal:AbortSignal.timeout(30000),
    })
    const result = await response.json()
    if (!response.ok || result.code !== 200) throw new Error(`${method} ${path} ${result.message || response.status}`)
    return result.data
  }
  const session = await request('/auth/login','POST',{phone,password})
  if (session.userType !== 'ADMIN') throw new Error('服务目录需使用本校管理员账号初始化')
  accessToken = session.accessToken
  const categories = await request('/product/categories/tree')
  const products = await request('/product/spu/list')
  let createdProducts = 0
  let createdSkus = 0
  for (const [index, group] of catalog.entries()) {
    let category = categories.find(row => row.name === group.name)
    if (!category) {
      category = await request('/product/admin/categories','POST',{name:group.name,sortOrder:index + 1})
      categories.push(category)
    }
    for (const entry of group.products) {
      let product = products.find(row => String(row.categoryId) === String(category.id) && row.name === entry.name)
      if (!product && legacyNames.has(entry.name)) {
        const legacyName = legacyNames.get(entry.name)
        product = products.find(row => String(row.categoryId) === String(category.id) && row.name === legacyName)
        if (product) {
          await request('/product/admin/spu/' + product.id,'PUT',{
            name:entry.name,categoryId:category.id,description:entry.description,
            mainImage:product.mainImage,status:product.status,salesCount:product.salesCount,
          })
          product.name = entry.name
          product.description = entry.description
        }
      }
      if (!product) {
        await request('/product/admin/spu','POST',{name:entry.name,categoryId:category.id,description:entry.description,status:1,salesCount:0})
        product = (await request('/product/spu/list')).find(row => String(row.categoryId) === String(category.id) && row.name === entry.name)
        if (!product) throw new Error('服务创建结果缺失，请检查后台目录')
        products.push(product)
        createdProducts++
      }
      const detail = await request('/product/spu/' + product.id)
      const firstSku = entry.skus[0]
      const legacySku = detail.skus.find(row => row.name === '标准服务')
      if (legacySku) {
        await request('/product/admin/sku/' + legacySku.id,'PUT',{
          id:legacySku.id,spuId:product.id,name:firstSku[0],price:firstSku[1],
          originalPrice:firstSku[1],stock:legacySku.stock,duration:firstSku[2],
        })
        legacySku.name = firstSku[0]
      }
      for (const [name,price,duration] of entry.skus) {
        if (detail.skus.some(row => row.name === name)) continue
        await request('/product/admin/sku','POST',{spuId:product.id,name,price,originalPrice:price,stock:100,duration})
        createdSkus++
      }
    }
  }
  return {categories:catalog.length,products:catalog.reduce((total,group) => total + group.products.length,0),createdProducts,createdSkus}
}

module.exports = {catalog,seedCatalog}
if (require.main === module) seedCatalog({
  baseUrl:process.env.CAMPUS_API_URL || 'http://127.0.0.1:8080',
  phone:process.env.CAMPUS_ADMIN_PHONE,password:process.env.CAMPUS_ADMIN_PASSWORD,
}).then(result => console.log(JSON.stringify(result))).catch(error => {console.error(error.message);process.exitCode = 1})
