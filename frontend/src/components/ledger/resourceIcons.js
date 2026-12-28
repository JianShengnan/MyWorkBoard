import { defineComponent, h } from 'vue'
import {
  Apple,
  Award,
  Baby,
  BadgePercent,
  Banknote,
  Bed,
  Bike,
  BookOpen,
  Briefcase,
  Building2,
  Bus,
  CakeSlice,
  Camera,
  Car,
  Clapperboard,
  Coffee,
  Coins,
  CreditCard,
  Dog,
  Droplets,
  Dumbbell,
  FileText,
  Film,
  Flame,
  FolderOpen,
  Fuel,
  Gamepad2,
  Gem,
  Gift,
  GraduationCap,
  Hammer,
  Headphones,
  Heart,
  HeartHandshake,
  HeartPulse,
  Home,
  KeyRound,
  Landmark,
  Laptop,
  Lightbulb,
  Luggage,
  MapPin,
  MessageCircle,
  MoreHorizontal,
  Music,
  Package,
  Palette,
  PawPrint,
  Phone,
  PiggyBank,
  Pill,
  Plane,
  Receipt,
  Scissors,
  ShieldCheck,
  Shirt,
  ShoppingBag,
  ShoppingCart,
  Smartphone,
  Sofa,
  Sparkles,
  Stethoscope,
  Store,
  Tag,
  Ticket,
  TrainFront,
  TrendingUp,
  Trophy,
  Umbrella,
  User,
  Users,
  Utensils,
  Wallet,
  Watch,
  Wifi,
  Wine,
  Wrench,
  Zap
} from 'lucide-vue-next'

function bankMark(character, tone) {
  return defineComponent({
    name: `LedgerBank${character}`,
    render: () => h('span', {
      style: { color: tone, fontSize: '14px', fontWeight: '800', lineHeight: '1' },
      'aria-hidden': 'true'
    }, character)
  })
}

const accountIcons = [
  { value: 'wallet', label: '钱包', component: Wallet },
  { value: 'bank-card', label: '银行卡', component: CreditCard },
  { value: 'cash', label: '现金', component: Banknote },
  { value: 'coin', label: '资金', component: Coins },
  { value: 'piggy-bank', label: '储蓄', component: PiggyBank },
  { value: 'landmark', label: '银行', component: Landmark },
  { value: 'bank-boc', label: '中国银行', component: bankMark('中', '#a6212a') },
  { value: 'bank-abc', label: '农业银行', component: bankMark('农', '#168766') },
  { value: 'bank-icbc', label: '工商银行', component: bankMark('工', '#b52c32') },
  { value: 'bank-ccb', label: '建设银行', component: bankMark('建', '#246a9b') },
  { value: 'bank-cmb', label: '招商银行', component: bankMark('招', '#b32934') },
  { value: 'bank-bocom', label: '交通银行', component: bankMark('交', '#27698d') },
  { value: 'bank-psbc', label: '邮储银行', component: bankMark('邮', '#167c58') },
  { value: 'alipay', label: '支付宝', component: bankMark('支', '#2376bb') },
  { value: 'wechat-pay', label: '微信支付', component: bankMark('微', '#23875b') }
]

// 64 个精选分类图标（基于 lucide-vue-next），支持中文搜索与关键词匹配
const categoryIcons = [
  // 餐饮美食
  { value: 'food', label: '餐饮美食', group: '餐饮', keywords: '吃饭 外卖 食品 饭 餐 菜', component: Utensils },
  { value: 'coffee', label: '咖啡饮品', group: '餐饮', keywords: '奶茶 咖啡 饮品 下午茶', component: Coffee },
  { value: 'wine', label: '酒水聚餐', group: '餐饮', keywords: '酒 啤酒 红酒 烟酒 聚餐 酒吧', component: Wine },
  { value: 'apple', label: '水果生鲜', group: '餐饮', keywords: '水果 蔬菜 买菜 生鲜 零食', component: Apple },
  { value: 'cake', label: '甜品烘焙', group: '餐饮', keywords: '蛋糕 甜点 面包 零食 烘焙', component: CakeSlice },

  // 居家物业
  { value: 'home', label: '居家物业', group: '居家', keywords: '房租 房贷 物业 居住 住房 家', component: Home },
  { value: 'building', label: '房产写字楼', group: '居家', keywords: '公寓 小区 物业 房产', component: Building2 },
  { value: 'zap', label: '电费能源', group: '居家', keywords: '电费 充电 燃气 水电 能源', component: Zap },
  { value: 'droplets', label: '水费清洁', group: '居家', keywords: '水费 洗衣 家政 清洁', component: Droplets },
  { value: 'flame', label: '燃气暖气', group: '居家', keywords: '燃气 煤气 暖气 供暖', component: Flame },
  { value: 'sofa', label: '家具软装', group: '居家', keywords: '家具 沙发 家居 装饰 床上', component: Sofa },
  { value: 'bed', label: '住宿酒店', group: '居家', keywords: '酒店 民宿 住宿 旅馆', component: Bed },
  { value: 'wrench', label: '维修家政', group: '居家', keywords: '维修 保洁 家政 安装 装修', component: Wrench },
  { value: 'hammer', label: '装修建材', group: '居家', keywords: '装修 建材 五金 改造', component: Hammer },
  { value: 'key', label: '租金押金', group: '居家', keywords: '租金 押金 钥匙 租房', component: KeyRound },
  { value: 'lightbulb', label: '家用电器', group: '居家', keywords: '家电 电器 照明 灯泡', component: Lightbulb },

  // 交通出行
  { value: 'car', label: '行车交通', group: '出行', keywords: '汽车 打车 网约车 滴滴 停车 高速 保养', component: Car },
  { value: 'fuel', label: '加油充电', group: '出行', keywords: '加油 油费 充电 汽车', component: Fuel },
  { value: 'bus', label: '公交通勤', group: '出行', keywords: '公交 巴士 通勤 班车', component: Bus },
  { value: 'train', label: '地铁高铁', group: '出行', keywords: '地铁 高铁 火车 动车 铁路', component: TrainFront },
  { value: 'plane', label: '机票航空', group: '出行', keywords: '飞机 机票 航空 出差', component: Plane },
  { value: 'transport', label: '骑行单车', group: '出行', keywords: '单车 自行车 骑行 共享单车 交通', component: Bike },
  { value: 'location', label: '出行导航', group: '出行', keywords: '出行 定位 路线 停车', component: MapPin },
  { value: 'travel', label: '旅行度假', group: '出行', keywords: '旅游 度假 景点 行程 行李', component: Luggage },

  // 购物服饰
  { value: 'shopping', label: '购物消费', group: '购物', keywords: '购物 逛街 网购 淘宝 京东 拼多多', component: ShoppingBag },
  { value: 'cart', label: '超市百货', group: '购物', keywords: '超市 百货 日用 采购 囤货', component: ShoppingCart },
  { value: 'goods', label: '日用百货', group: '购物', keywords: '日用品 快递 包裹 生活用品', component: Package },
  { value: 'shirt', label: '衣服饰品', group: '购物', keywords: '衣服 服装 鞋帽 穿搭 裤子 外套', component: Shirt },
  { value: 'watch', label: '配饰腕表', group: '购物', keywords: '手表 饰品 眼镜 包包 配件', component: Watch },
  { value: 'gem', label: '珠宝轻奢', group: '购物', keywords: '珠宝 黄金 首饰 奢侈品', component: Gem },
  { value: 'sparkles', label: '美妆护肤', group: '购物', keywords: '化妆 护肤 美容 洗护 个人护理', component: Sparkles },
  { value: 'scissors', label: '理发造型', group: '购物', keywords: '理发 美发 剪发 造型 美甲', component: Scissors },

  // 人情往来
  { value: 'gift', label: '人情礼金', group: '社交', keywords: '人情 往来 礼物 红包 礼金 随礼 孝敬 送礼', component: Gift },
  { value: 'handshake', label: '人情社交', group: '社交', keywords: '社交 往来 朋友 请客 应酬 聚会', component: HeartHandshake },
  { value: 'heart', label: '恋爱纪念', group: '社交', keywords: '恋爱 约会 伴侣 家庭 爱心 慈善 公益', component: Heart },
  { value: 'users', label: '家庭亲友', group: '社交', keywords: '父母 亲友 家人 家庭', component: Users },

  // 学习进修
  { value: 'graduation', label: '学习进修', group: '学习', keywords: '学习 进修 培训 课程 考试 学费 考证', component: GraduationCap },
  { value: 'education', label: '书籍阅读', group: '学习', keywords: '书 书籍 买书 图书 阅读 文具 杂志', component: BookOpen },
  { value: 'palette', label: '兴趣才艺', group: '学习', keywords: '画画 艺术 手工 兴趣 设计', component: Palette },

  // 医疗健康
  { value: 'health', label: '医疗保健', group: '健康', keywords: '医疗 看病 医院 体检 挂号 牙科 保健', component: HeartPulse },
  { value: 'stethoscope', label: '门诊诊疗', group: '健康', keywords: '医生 门诊 诊疗 住院 治疗', component: Stethoscope },
  { value: 'pill', label: '药品保健', group: '健康', keywords: '买药 药店 药品 保健品 维生素', component: Pill },
  { value: 'dumbbell', label: '运动健身', group: '健康', keywords: '健身 运动 瑜伽 游泳 球类 跑步', component: Dumbbell },

  // 休闲娱乐
  { value: 'gamepad', label: '游戏娱乐', group: '娱乐', keywords: '游戏 电竞 充值 娱乐 Steam', component: Gamepad2 },
  { value: 'entertainment', label: '影视演出', group: '娱乐', keywords: '电影 影视 演出 追剧 影院', component: Film },
  { value: 'clapperboard', label: '文化演出', group: '娱乐', keywords: '演唱会 话剧 展览 门票', component: Clapperboard },
  { value: 'music', label: '音乐会员', group: '娱乐', keywords: '音乐 KTV 歌 会员 播客', component: Music },
  { value: 'camera', label: '摄影器材', group: '娱乐', keywords: '摄影 相机 拍照 冲洗', component: Camera },
  { value: 'ticket', label: '票券卡券', group: '娱乐', keywords: '门票 票券 优惠券 景点', component: Ticket },

  // 数码通讯
  { value: 'smartphone', label: '交流通讯', group: '数码', keywords: '手机 话费 通讯 充值 流量 交流', component: Smartphone },
  { value: 'wifi', label: '宽带网络', group: '数码', keywords: '宽带 网络 云盘 VPN 服务器 流量', component: Wifi },
  { value: 'laptop', label: '数码软件', group: '数码', keywords: '电脑 笔记本 数码 软件 订阅 会员 AI', component: Laptop },
  { value: 'headphones', label: '影音外设', group: '数码', keywords: '耳机 音箱 键盘 鼠标 外设', component: Headphones },
  { value: 'phone', label: '座机通话', group: '数码', keywords: '电话 通话 客服', component: Phone },

  // 宠物母婴
  { value: 'pet', label: '宠物开销', group: '生活', keywords: '宠物 猫 狗 猫粮 狗粮 驱虫 宠物医院 猫窝', component: PawPrint },
  { value: 'dog', label: '萌宠用品', group: '生活', keywords: '狗狗 遛狗 宠物用品', component: Dog },
  { value: 'baby', label: '母婴育儿', group: '生活', keywords: '宝宝 育儿 孩子 奶粉 尿布 玩具 幼儿园', component: Baby },

  // 金融与收入
  { value: 'work', label: '职业收入', group: '金融', keywords: '工资 薪资 职业 工作 薪水 发薪 兼职 副业', component: Briefcase },
  { value: 'banknote', label: '现金进账', group: '金融', keywords: '收入 现金 报销 补贴 退款 退税 稿费', component: Banknote },
  { value: 'trophy', label: '奖金绩效', group: '金融', keywords: '奖金 年终奖 绩效 提成 奖励 中奖', component: Trophy },
  { value: 'award', label: '津贴荣誉', group: '金融', keywords: '津贴 补贴 奖学金 返现', component: Award },
  { value: 'trending', label: '理财投资', group: '金融', keywords: '理财 投资 基金 股票 利息 分红 收益', component: TrendingUp },
  { value: 'shield', label: '金融保险', group: '金融', keywords: '保险 社保 公积金 金融 税费 手续费', component: ShieldCheck },
  { value: 'percent', label: '折扣税费', group: '金融', keywords: '利息 利率 折扣 税费 手续费 分期', component: BadgePercent },
  { value: 'bills', label: '账单票据', group: '金融', keywords: '账单 发票 报销 还款 杂项', component: FileText },
  { value: 'receipt', label: '消费小票', group: '金融', keywords: '小票 账单 消费 明细', component: Receipt },
  { value: 'service', label: '生活服务', group: '生活', keywords: '服务 代理 中介 咨询 快递', component: Umbrella },
  { value: 'tag', label: '其他分类', group: '其他', keywords: '其他 杂项 分类 未分类', component: Tag }
]

const memberIcons = [
  { value: 'user', label: '成员', component: User },
  { value: 'chat', label: '联系人', component: MessageCircle },
  { value: 'work', label: '工作伙伴', component: Briefcase },
  { value: 'home', label: '家庭成员', component: Home },
  { value: 'users', label: '家庭组', component: Users }
]

const otherIcons = [
  { value: 'shop', label: '商家', component: Store },
  { value: 'folder', label: '项目', component: FolderOpen },
  { value: 'other', label: '其他', component: MoreHorizontal },
  { value: 'shopping', label: '购物', component: ShoppingBag },
  { value: 'work', label: '工作', component: Briefcase }
]

export const ledgerIconOptions = [...accountIcons, ...categoryIcons, ...memberIcons, ...otherIcons]
export function ledgerIconOptionsFor(type) {
  return ({
    account: accountIcons,
    category: categoryIcons,
    member: memberIcons,
    merchant: otherIcons,
    project: otherIcons
  })[type] || otherIcons
}

const iconComponents = new Map(ledgerIconOptions.map(item => [item.value, item.component]))
const iconComponentsByType = new Map([
  ['account', new Map(accountIcons.map(item => [item.value, item.component]))],
  ['category', new Map(categoryIcons.map(item => [item.value, item.component]))],
  ['member', new Map(memberIcons.map(item => [item.value, item.component]))],
  ['merchant', new Map(otherIcons.map(item => [item.value, item.component]))],
  ['project', new Map(otherIcons.map(item => [item.value, item.component]))]
])

// 按中文分类名自动匹配贴切图标（仅当用户未手动选过图标，即 icon 为空或默认 'tag' 时启用）
const CATEGORY_NAME_RULES = [
  [/猫|狗|宠|猫粮|猫砂|猫窝|驱虫/, 'pet'],
  [/母婴|育儿|宝宝|孩子|奶粉|尿布|亲子/, 'baby'],
  [/咖啡|奶茶|饮品|茶饮|下午茶|星巴克|瑞幸/, 'coffee'],
  [/酒|烟酒|啤酒|红酒|酒吧|聚餐/, 'wine'],
  [/水果|生鲜|蔬菜|买菜/, 'apple'],
  [/蛋糕|甜品|烘焙|面包|零食/, 'cake'],
  [/食品|餐饮|早午晚|外卖|吃饭|食堂|夜宵|餐费|美食/, 'food'],
  [/电费|充电/, 'zap'],
  [/水费|家政|洗衣|清洁/, 'droplets'],
  [/燃气|煤气|暖气/, 'flame'],
  [/装修|建材|五金/, 'hammer'],
  [/维修|安装/, 'wrench'],
  [/家具|家居|软装|床品/, 'sofa'],
  [/酒店|民宿|住宿/, 'bed'],
  [/家电|电器/, 'lightbulb'],
  [/居家|物业|房租|房贷|住房|租房|居住/, 'home'],
  [/加油|油费/, 'fuel'],
  [/机票|航空|飞机/, 'plane'],
  [/高铁|火车|动车|地铁|轨道/, 'train'],
  [/公交|巴士|班车/, 'bus'],
  [/单车|骑行|自行车/, 'transport'],
  [/行车|交通|打车|网约车|滴滴|停车|高速|车险|汽车|保养/, 'car'],
  [/旅行|旅游|度假|景点/, 'travel'],
  [/衣服|服饰|鞋帽|服装|饰品|穿搭/, 'shirt'],
  [/珠宝|黄金|首饰/, 'gem'],
  [/美妆|护肤|化妆|美容|洗护/, 'sparkles'],
  [/理发|美发|造型|剪发/, 'scissors'],
  [/超市|百货/, 'cart'],
  [/日用|生活用品|快递/, 'goods'],
  [/购物|网购|淘宝|京东|消费/, 'shopping'],
  [/人情|往来|礼金|随礼|红包|礼物|送礼|孝敬/, 'gift'],
  [/请客|应酬|社交|聚会/, 'handshake'],
  [/恋爱|约会|纪念|慈善|公益|捐赠/, 'heart'],
  [/书籍|图书|阅读|买书|文具/, 'education'],
  [/学习|进修|教育|培训|课程|学费|考试|考证/, 'graduation'],
  [/买药|药品|药店|保健品/, 'pill'],
  [/医疗|保健|看病|医院|体检|挂号|门诊|牙科/, 'health'],
  [/运动|健身|瑜伽|游泳|跑步|球类/, 'dumbbell'],
  [/游戏|电竞|娱乐|Steam/, 'gamepad'],
  [/电影|影视|影院|演出|休闲/, 'entertainment'],
  [/音乐|KTV|会员/, 'music'],
  [/摄影|相机/, 'camera'],
  [/门票|票券/, 'ticket'],
  [/宽带|网络|服务器|云/, 'wifi'],
  [/数码|电脑|笔记本|软件|订阅|电子/, 'laptop'],
  [/耳机|音箱|外设/, 'headphones'],
  [/交流|通讯|话费|手机|流量/, 'smartphone'],
  [/工资|薪资|薪水|职业|兼职|副业|劳务/, 'work'],
  [/奖金|年终|绩效|提成|中奖/, 'trophy'],
  [/理财|投资|基金|股票|收益|分红|利息/, 'trending'],
  [/金融|保险|社保|公积金|税费/, 'shield'],
  [/报销|补贴|退税|退款|返现/, 'banknote'],
  [/账单|还款|手续费/, 'bills']
]

export function inferCategoryIcon(name, fallback = 'tag') {
  const text = String(name || '').trim()
  if (!text) return fallback
  for (const [pattern, iconKey] of CATEGORY_NAME_RULES) {
    if (pattern.test(text)) return iconKey
  }
  return fallback
}

export function ledgerIconComponent(value, fallback = 'other', type = 'other', name = '') {
  const raw = String(value || '').trim().toLowerCase()
  const effective = (type === 'category' && (!raw || raw === 'tag') && name)
    ? inferCategoryIcon(name, raw || fallback)
    : raw
  const typed = iconComponentsByType.get(type)
  return typed?.get(effective) || typed?.get(fallback) || iconComponents.get(effective) || iconComponents.get(fallback) || MoreHorizontal
}

export function ledgerIconFallback(type) {
  return ({
    account: 'wallet',
    category: 'tag',
    merchant: 'shop',
    member: 'user',
    project: 'folder'
  })[type] || 'other'
}
