<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchInventoryAnalysis, setInventoryIgnore } from '@/api/inventory'
import { useAuthStore } from '@/stores/auth'
import type { InventoryAnalysis, InventoryAnalysisRow } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<InventoryAnalysisRow[]>([])
const categories = ref<InventoryAnalysis['categories']>([])
const summary = ref<InventoryAnalysis['summary']>({
  total_inventory: 0,
  sku_count: 0,
  sellable_inventory: 0,
  in_transit_inventory: 0,
})
const ignoredCount = ref(0)
const today = ref('')
const nextWednesday = ref('')
const category = ref('正在断货')
const search = ref('')
const ignoredView = ref(false)
const loading = ref(false)
const errorMessage = ref('')
const forecastVisible = ref(false)
const forecastRow = ref<InventoryAnalysisRow | null>(null)

const cards = computed(() => [
  { label: '总库存', value: summary.value.total_inventory, hint: '最近一次导入的总库存合计' },
  { label: 'SKU 数量', value: summary.value.sku_count, hint: '在跟进链接数（seller_sku + 站点简称）' },
  { label: '可售库存', value: summary.value.sellable_inventory, hint: '在库合计（在售为 0 即判定断货）' },
  { label: '在途库存', value: summary.value.in_transit_inventory, hint: '在途合计' },
])

const ruleText = computed(() => {
  const next = nextWednesday.value ? `下一个下单周三为 ${nextWednesday.value}` : ''
  return `备货仅每周三可下单、下单后 8 天发出。${next ? `${next}，` : ''}备货时间窗 = 从下一个周三到「最后一个还赶得上断货日」的周三：在此区间下单，货到前不会断货；越接近最晚日下单越不冗余。断货判定：在售（在库）为 0；日均销 = 订单近 30 天销售量 ÷ 30；在途天数 = 交期均值 + 对应头程到货天数 + 快递到货天数。六个分类：正在断货／未来不可避免断货窗（本周下单也来不及，需空运调拨）／本周必须备货／下周三前备货／下下周三前备货／第4周前备货。同一 SKU 可同时出现在多个分类（不去重）：已断货或不可避免时，若本周不备会在下周三前出现新窗口，也会同时归入「本周必须备货」。建议发货量 = 不出现库龄 90+ 的最大量。`
})

function urgencyTagType(value: string): 'danger' | 'warning' | 'primary' | 'info' | 'success' {
  if (value === '已断货') return 'danger'
  if (value === '不可避免断货') return 'danger'
  if (value === '本周必须备货') return 'warning'
  if (value === '下周三前备货') return 'primary'
  if (value === '下下周三前备货' || value === '第4周前备货') return 'info'
  return 'success'
}

async function loadAnalysis() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchInventoryAnalysis({
      category: category.value,
      search: search.value,
      ignored: ignoredView.value,
    })
    rows.value = result.rows
    categories.value = result.categories
    summary.value = result.summary
    ignoredCount.value = result.ignored_count
    today.value = result.today
    nextWednesday.value = result.next_wednesday
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function selectCategory(key: string) {
  category.value = key
  loadAnalysis()
}

function toggleIgnoredView() {
  ignoredView.value = !ignoredView.value
  loadAnalysis()
}

function handleSearch() {
  loadAnalysis()
}

function handleRefresh() {
  loadAnalysis()
}

async function handleIgnore(row: InventoryAnalysisRow, ignored: boolean) {
  try {
    await setInventoryIgnore(row.sellerSkuSite, ignored)
    ElMessage.success(ignored ? '已忽略该 SKU' : '已恢复该 SKU')
    await loadAnalysis()
    if (forecastVisible.value) forecastVisible.value = false
  } catch (error) {
    ElMessage.error(`操作失败：${(error as Error).message}`)
  }
}

function openForecast(row: InventoryAnalysisRow) {
  forecastRow.value = row
  forecastVisible.value = true
}

/** 未来 90 天预测库存：每天按日均销递减，在途货在第 leadDays 天到货 */
const forecastPoints = computed(() => {
  const row = forecastRow.value
  if (!row) return []
  const lead = row.inTransitDays
  const checkpoints = [0, 7, 14, 30, 60, 90]
  const result = checkpoints.map((offset) => {
    const arrived = lead !== null && offset >= lead ? row.inTransit : 0
    const stock = row.inStock - row.dailySales * offset + arrived
    const base = new Date(`${today.value}T00:00:00`)
    base.setDate(base.getDate() + offset)
    const date = `${base.getFullYear()}-${String(base.getMonth() + 1).padStart(2, '0')}-${String(base.getDate()).padStart(2, '0')}`
    let note = ''
    if (stock <= 0) note = '已断货'
    else if (row.dailySales > 0 && offset + Math.floor(stock / row.dailySales) <= 7) note = '接近断货'
    if (lead !== null && offset >= lead && offset - 7 < lead) note = '在途到货'
    return {
      offset,
      date,
      label: `第 ${offset} 天`,
      stock: Math.max(0, Math.floor(stock)),
      arrived,
      note,
    }
  })
  return result
})

onMounted(loadAnalysis)
</script>

<template>
  <div class="analysis-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="hero-card">
      <div class="card-grid">
        <div v-for="card in cards" :key="card.label" class="metric-card">
          <div class="metric-label">{{ card.label }}</div>
          <div class="metric-value">{{ card.value }}</div>
          <div class="metric-hint">{{ card.hint }}</div>
        </div>
      </div>
      <p class="rule-text">{{ ruleText }}</p>
    </div>

    <div class="category-grid">
      <button
        v-for="item in categories"
        :key="item.key"
        type="button"
        class="category-card"
        :class="{ active: category === item.key && !ignoredView }"
        @click="selectCategory(item.key)"
      >
        <span class="category-label">{{ item.label }} ({{ item.count }})</span>
      </button>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索产品名称 / SellerSKU / ASIN / 账号"
          clearable
          class="search-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-button @click="handleSearch">查询</el-button>
        <el-button :type="!ignoredView ? 'primary' : 'default'" :plain="ignoredView" @click="ignoredView && toggleIgnoredView()">
          忽略
        </el-button>
        <el-button :type="ignoredView ? 'primary' : 'default'" :plain="!ignoredView" @click="!ignoredView && toggleIgnoredView()">
          已忽略 ({{ ignoredCount }})
        </el-button>
      </div>
      <div class="toolbar-right">
        <el-button @click="handleRefresh">刷新</el-button>
      </div>
    </div>

    <el-table :data="rows" size="small" border class="analysis-table" header-cell-class-name="analysis-th">
      <el-table-column label="紧急度" width="170" fixed="left">
        <template #default="{ row }">
          <div class="urgency-cell">
            <el-tag size="small" :type="urgencyTagType(row.urgency)" effect="light">{{ row.urgency }}</el-tag>
            <span v-if="row.extraTag" class="extra-tag">{{ row.extraTag }}</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column prop="productName" label="产品名称" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.productName">{{ row.productName }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="sellerSku" label="SellerSKU" min-width="220" show-overflow-tooltip />
      <el-table-column prop="asin" label="ASIN" width="112" />
      <el-table-column prop="siteCode" label="账号" width="76" />

      <el-table-column prop="inStock" label="在库" width="76" align="right">
        <template #default="{ row }">
          <span :class="{ 'stockout-num': row.inStock === 0 }">{{ row.inStock }}</span>
        </template>
      </el-table-column>

      <el-table-column prop="inTransit" label="在途" width="76" align="right" />

      <el-table-column prop="dailySales" label="日均销" width="84" align="right">
        <template #default="{ row }">{{ Number(row.dailySales).toFixed(2) }}</template>
      </el-table-column>

      <el-table-column prop="stockoutDate" label="预计断货日" width="112">
        <template #default="{ row }">
          <span v-if="row.stockoutDate">{{ row.stockoutDate }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="stockoutCountdown" label="断货倒计时" width="92" align="right">
        <template #default="{ row }">
          <span v-if="row.stockoutCountdown !== null">
            {{ row.stockoutCountdown }}<span class="unit">天</span>
          </span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="inTransitDays" label="在途天数" width="86" align="right">
        <template #default="{ row }">
          <span v-if="row.inTransitDays !== null">{{ row.inTransitDays }}<span class="unit">天</span></span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="windowText" label="备货时间窗" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="{ 'late-text': row.windowText?.includes('来不及') }">{{ row.windowText }}</span>
        </template>
      </el-table-column>

      <el-table-column prop="daysToLatest" label="距最迟备货" width="100" align="right">
        <template #default="{ row }">
          <span v-if="row.daysToLatest !== null" :class="{ 'late-text': row.daysToLatest < 0 }">
            {{ row.daysToLatest > 0 ? `+${row.daysToLatest}` : row.daysToLatest }}
          </span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="安全垫" width="90" align="right">
        <template #default="{ row }">
          <span v-if="Number(row.dailySales) > 0">≤{{ row.safetyCap }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="不可避免窗口" min-width="160">
        <template #default="{ row }">
          <div v-if="row.shortageDays !== null" class="window-cell">
            <div>{{ row.stockoutDate }}起共{{ row.shortageDays }}天</div>
            <el-tag size="small" :type="row.avoidable === false ? 'danger' : 'success'" effect="plain">
              {{ row.avoidable === false ? '无法避免' : '可避免' }}
            </el-tag>
          </div>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="建议发货量" width="98" align="right">
        <template #default="{ row }">
          <span v-if="Number(row.dailySales) > 0" class="suggest-qty">{{ row.suggestShipQty }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <div class="op-links">
            <el-button link type="primary" size="small" @click="openForecast(row)">查看预测</el-button>
            <el-button
              v-if="canWrite"
              link
              :type="ignoredView ? 'success' : 'info'"
              size="small"
              @click="handleIgnore(row, !ignoredView)"
            >
              {{ ignoredView ? '恢复' : '忽略' }}
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !rows.length" class="empty-hint">
      {{ ignoredView ? '暂无已忽略的 SKU' : '当前分类下暂无数据，请切换分类或先在「库存列表」导入库存数据' }}
    </div>

    <el-dialog v-model="forecastVisible" title="库存预测" width="720px">
      <template v-if="forecastRow">
        <el-descriptions :column="2" size="small" border class="forecast-desc">
          <el-descriptions-item label="产品名称">{{ forecastRow.productName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="SellerSKU">{{ forecastRow.sellerSku }}</el-descriptions-item>
          <el-descriptions-item label="ASIN">{{ forecastRow.asin }}</el-descriptions-item>
          <el-descriptions-item label="账号 / 站点">{{ forecastRow.siteCode }} / {{ forecastRow.site || '—' }}</el-descriptions-item>
          <el-descriptions-item label="在库 / 在途">{{ forecastRow.inStock }} / {{ forecastRow.inTransit }}</el-descriptions-item>
          <el-descriptions-item label="日均销（近30天订单）">{{ Number(forecastRow.dailySales).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="在途天数">{{ forecastRow.inTransitDays !== null ? `${forecastRow.inTransitDays} 天` : '—' }}</el-descriptions-item>
          <el-descriptions-item label="预计断货日 / 倒计时">
            {{ forecastRow.stockoutDate || '—' }} / {{ forecastRow.stockoutCountdown !== null ? `${forecastRow.stockoutCountdown} 天` : '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="备货时间窗">{{ forecastRow.windowText }}</el-descriptions-item>
          <el-descriptions-item label="安全垫 / 建议发货量">
            {{ Number(forecastRow.dailySales) > 0 ? `≤${forecastRow.safetyCap}` : '—' }} / {{ forecastRow.suggestShipQty }}
          </el-descriptions-item>
          <el-descriptions-item label="分类" :span="2">
            <el-tag v-for="tag in forecastRow.tags" :key="tag" size="small" effect="plain" class="tag-item">{{ tag }}</el-tag>
            <span v-if="!forecastRow.tags.length">—</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="forecast-title">未来库存预测（按当前日均销递减，在途货第 {{ forecastRow.inTransitDays ?? '—' }} 天到货）</div>
        <el-table :data="forecastPoints" size="small" border>
          <el-table-column prop="label" label="节点" width="90" />
          <el-table-column prop="date" label="日期" width="120" />
          <el-table-column prop="stock" label="预计在库" width="100" align="right" />
          <el-table-column prop="arrived" label="在途到货" width="100" align="right" />
          <el-table-column prop="note" label="说明" />
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.analysis-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border-radius: 8px;
  padding: 16px;
}

.hero-card {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fafbfc;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}

.metric-card {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-label {
  font-size: 13px;
  color: #606266;
}

.metric-value {
  font-size: 22px;
  font-weight: 700;
  color: #1f2733;
}

.metric-hint {
  font-size: 12px;
  color: #a8abb2;
}

.rule-text {
  margin: 0;
  font-size: 12px;
  line-height: 1.8;
  color: #606266;
}

.category-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.category-card {
  text-align: left;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #fff;
  padding: 12px 14px;
  cursor: pointer;
  transition: all 0.15s;
  font-size: 14px;
  color: #303133;
}

.category-card:hover {
  border-color: #2f6fed;
  color: #2f6fed;
}

.category-card.active {
  border-color: #2f6fed;
  background: #f0f5ff;
  color: #2f6fed;
  font-weight: 600;
}

.category-label {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.search-input {
  width: 280px;
}

.urgency-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.extra-tag {
  font-size: 12px;
  color: #e6a23c;
}

.cell-empty {
  color: #c0c4cc;
}

.unit {
  margin-left: 2px;
  font-size: 11px;
  color: #909399;
}

.stockout-num {
  color: #f56c6c;
  font-weight: 600;
}

.late-text {
  color: #f56c6c;
}

.suggest-qty {
  font-weight: 600;
  color: #2f6fed;
}

.window-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  line-height: 1.4;
}

.op-links {
  display: flex;
  gap: 8px;
}

.empty-hint {
  text-align: center;
  font-size: 13px;
  color: #909399;
  padding: 16px 0;
}

.forecast-desc {
  margin-bottom: 14px;
}

.forecast-title {
  font-size: 13px;
  font-weight: 500;
  color: #303133;
  margin: 0 0 8px;
}

.tag-item {
  margin-right: 6px;
}
</style>
