<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchBasicInfo, fetchOperations } from '@/api/basic'
import { fetchDayData } from '@/api/daydata'
import { fetchStockData } from '@/api/stock'
import { fetchTodoList } from '@/api/todo'

interface Card {
  key: string
  label: string
  hint: string
  view: string
  metric?: string
  value: number
}

interface Section {
  key: string
  label: string
  cards: Card[]
}

const router = useRouter()
const loading = ref(false)
const loaded = ref(false)
const errorMessage = ref('')
const stockDate = ref('')
const dayDate = ref('')

const summary = reactive<Record<string, number>>({})

const sections = reactive<Section[]>([
  {
    key: 'basic',
    label: '基本信息',
    cards: [
      { key: 'senior_a_missing', label: 'A+未创作', hint: 'A+ 字段为“无”', view: '/basic-info', metric: 'senior_a_missing', value: 0 },
      { key: 'deal_active', label: '活动开启', hint: '活动状态为开启', view: '/basic-info', metric: 'deal_active', value: 0 },
      { key: 'title_unmodified', label: '标题未修改', hint: '标题状态为“未修改”', view: '/basic-info', metric: 'title_unmodified', value: 0 },
    ],
  },
  {
    key: 'todo',
    label: '待办事项',
    cards: [
      { key: 'todo_pending', label: '待办数', hint: '尚未完成的待办事项', view: '/todo-list', metric: 'pending', value: 0 },
    ],
  },
  {
    key: 'day',
    label: '日数据风险与关注',
    cards: [
      { key: 'risk_count', label: '风险项', hint: '价格变化或购物车无', view: '/day-data', metric: 'risk', value: 0 },
      { key: 'attention_count', label: '关注项', hint: '排名、星级、评论或数据缺失', view: '/day-data', metric: 'attention', value: 0 },
    ],
  },
  {
    key: 'stock',
    label: '库存跟进',
    cards: [
      { key: 'pending_order', label: '厚存建单数', hint: '厚街待建单数量 > 0', view: '/stock-data', metric: 'pending_order', value: 0 },
      { key: 'adjustment_amount', label: '调整数', hint: '调整量待备货数量 > 0', view: '/stock-data', metric: 'adjustment_amount', value: 0 },
      { key: 'overdue_reassignment', label: '超期改派数', hint: '货件超期关闭等待改派数量 > 0', view: '/stock-data', metric: 'overdue_reassignment', value: 0 },
      { key: 'stocking_method', label: '备货数', hint: '销售建议头程方式不为空', view: '/stock-data', metric: 'stocking_method', value: 0 },
    ],
  },
])

async function loadOverview() {
  loading.value = true
  errorMessage.value = ''
  try {
    const [basic, todo, day, stock] = await Promise.all([
      fetchBasicInfo({ page: 1, page_size: 1 }),
      fetchTodoList('pending'),
      fetchDayData({ page: 1, page_size: 1, metric: 'all' }),
      fetchStockData({ page: 1, page_size: 1 }),
    ])
    Object.assign(summary, basic.summary ?? {}, {
      todo_pending: todo.total ?? 0,
      ...(day.summary ?? {}),
      ...(stock.summary ?? {}),
    })
    dayDate.value = day.date || ''
    stockDate.value = stock.date || ''
    sections.forEach((section) =>
      section.cards.forEach((card) => {
        card.value = summary[card.key] ?? 0
      }),
    )
    loaded.value = true
  } catch (error) {
    errorMessage.value = (error as Error).message
    ElMessage.error(`数据概览加载失败：${(error as Error).message}`)
  } finally {
    loading.value = false
  }
}

async function openCard(card: Card) {
  if (loading.value) return
  if (card.metric) {
    await router.push({ path: card.view, query: { metric: card.metric } })
  } else {
    await router.push(card.view)
  }
}

onMounted(() => {
  loadOverview()
  // 预热运营下拉选项，避免进入基本信息页时再等待
  fetchOperations().catch(() => undefined)
})
</script>

<template>
  <div class="overview-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`数据概览加载失败：${errorMessage}`" type="error" show-icon :closable="false" class="error" />

    <div class="overview-toolbar">
      <span class="caption">点击卡片可跳转到对应列表并带上筛选条件</span>
      <el-button type="primary" plain size="small" @click="loadOverview">刷新数据概览</el-button>
    </div>

    <section v-for="section in sections" :key="section.key" class="section">
      <div class="section-heading">
        <h2>{{ section.label }}</h2>
        <span v-if="section.key === 'stock' && stockDate" class="section-meta">库存日期：{{ stockDate }}</span>
        <span v-if="section.key === 'day' && dayDate" class="section-meta">数据日期：{{ dayDate }}</span>
      </div>
      <div class="cards">
        <button
          v-for="card in section.cards"
          :key="card.key"
          type="button"
          class="overview-card"
          :class="`card-${section.key}`"
          :title="card.hint"
          @click="openCard(card)"
        >
          <span class="card-label">{{ card.label }}</span>
          <span class="card-value">{{ card.value }}</span>
          <span class="card-hint">{{ card.hint }}</span>
        </button>
      </div>
    </section>

    <div v-if="loaded && !loading" class="footnote">数据来自基本信息、待办事项与库存跟进接口的汇总字段。</div>
  </div>
</template>

<style scoped>
.overview-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error {
  margin-bottom: 4px;
}

.overview-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  color: #909399;
  font-size: 12px;
}

.caption {
  color: #909399;
}

.section {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
}

.section-heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 12px;
}

.section-heading h2 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.section-meta {
  font-size: 12px;
  color: #909399;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px;
}

.overview-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
  border: 1px solid #ebeef5;
  border-left-width: 4px;
  border-radius: 8px;
  background: #fafcff;
  cursor: pointer;
  text-align: left;
  transition: box-shadow 0.15s ease, transform 0.15s ease;
}

.overview-card:hover {
  box-shadow: 0 4px 14px rgba(31, 39, 51, 0.12);
  transform: translateY(-1px);
}

.card-basic {
  border-left-color: #2f6fed;
}

.card-todo {
  border-left-color: #d48806;
}

.card-day {
  border-left-color: #d03050;
}

.card-stock {
  border-left-color: #12a150;
}

.card-label {
  font-size: 13px;
  color: #606266;
}

.card-value {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.1;
  color: #1f2733;
}

.card-hint {
  font-size: 12px;
  color: #a8abb2;
}

.footnote {
  font-size: 12px;
  color: #a8abb2;
}
</style>