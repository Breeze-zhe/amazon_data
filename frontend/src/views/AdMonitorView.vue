<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchAdPushList, importAdPushFolder } from '@/api/adPush'
import { useAuthStore } from '@/stores/auth'
import type { AdPushRow, AdPushSummary } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<AdPushRow[]>([])
const summary = ref<AdPushSummary>({
  groupCount: 0,
  impressions: 0,
  clicks: 0,
  spend: 0,
  sales7d: 0,
  units7d: 0,
  cpc: 0,
})
const dateOptions = ref<string[]>([])
const countryOptions = ref<string[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const importing = ref(false)
const errorMessage = ref('')
const search = ref('')
const statDate = ref('')
const country = ref('')

const folderInput = ref<HTMLInputElement | null>(null)

const intFormatter = new Intl.NumberFormat('en-US')
const moneyFormatter = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

function toNumber(value: unknown): number {
  const num = Number(value)
  return Number.isFinite(num) ? num : 0
}

function formatInt(value: unknown): string {
  return intFormatter.format(Math.round(toNumber(value)))
}

function formatMoney(value: unknown): string {
  return moneyFormatter.format(toNumber(value))
}

function formatCpc(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  return moneyFormatter.format(toNumber(value))
}

/** 比率字段（库内存小数：0.0096 → 0.96%）；为空表示分母为 0 未计算 */
function formatPercent(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  return `${(toNumber(value) * 100).toFixed(2)}%`
}

const ctrText = computed(() => {
  const impressions = toNumber(summary.value.impressions)
  const clicks = toNumber(summary.value.clicks)
  if (!impressions) return '—'
  return `${((clicks / impressions) * 100).toFixed(2)}%`
})

const acosText = computed(() => {
  const sales = toNumber(summary.value.sales7d)
  const spend = toNumber(summary.value.spend)
  if (!sales) return '—'
  return `${((spend / sales) * 100).toFixed(2)}%`
})

const roasText = computed(() => {
  const sales = toNumber(summary.value.sales7d)
  const spend = toNumber(summary.value.spend)
  if (!spend) return '—'
  return (sales / spend).toFixed(2)
})

async function loadAds() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchAdPushList({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      stat_date: statDate.value,
      country: country.value,
    })
    rows.value = result.rows
    summary.value = result.summary ?? summary.value
    dateOptions.value = result.filters?.dates ?? []
    countryOptions.value = result.filters?.countries ?? []
    total.value = result.total
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  page.value = 1
  loadAds()
}

function handleFilterChange() {
  page.value = 1
  loadAds()
}

function handleReset() {
  search.value = ''
  statDate.value = ''
  country.value = ''
  handleQuery()
}

function triggerImport() {
  folderInput.value?.click()
}

async function onFolderChange(event: Event) {
  const target = event.target as HTMLInputElement
  const allFiles = Array.from(target.files ?? [])
  target.value = ''
  const files = allFiles.filter(
    (file) => /\.(xlsx|xls)$/i.test(file.name) && !file.name.startsWith('~$'),
  )
  if (!files.length) {
    ElMessage.warning('所选文件夹内没有可导入的表格文件（.xlsx / .xls）')
    return
  }
  importing.value = true
  try {
    const result = await importAdPushFolder(files)
    ElMessage.success(result.message)
    if (result.errors?.length) {
      const preview = result.errors.slice(0, 3).join('；')
      const more = result.errors.length > 3 ? ` 等 ${result.errors.length} 条` : ''
      ElMessage.warning(`导入提示：${preview}${more}`)
    }
    page.value = 1
    await loadAds()
  } catch (error) {
    ElMessage.error(`导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
  }
}

onMounted(loadAds)
</script>

<template>
  <div class="ad-monitor-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="page-head">
      <span class="page-hint">
        广告监控：选择每周「商品推广表」文件夹导入（如 0BC-20261027.xlsx），按「导入文件名日期 + 账号 + 广告组名称」分组，展示量 / 点击量 / 花费 / 7天总销售额 / 7天总销售量 求和，CPC 取组内有效平均值；ACOS = 花费 / 7天总销售额、CVR = 7天总销售量 / 点击量、CTR = 点击量 / 展示量（分组求和后计算）；重复导入同一天会覆盖当天数据
      </span>
      <div class="page-actions">
        <input
          ref="folderInput"
          type="file"
          webkitdirectory
          multiple
          hidden
          @change="onFolderChange"
        />
        <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">
          + 导入文件夹
        </el-button>
      </div>
    </div>

    <div class="summary-grid">
      <div class="summary-card">
        <div class="summary-label">广告组数</div>
        <div class="summary-value">{{ formatInt(summary.groupCount) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">展示量</div>
        <div class="summary-value">{{ formatInt(summary.impressions) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">点击量</div>
        <div class="summary-value">{{ formatInt(summary.clicks) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">点击率 (CTR)</div>
        <div class="summary-value">{{ ctrText }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">花费</div>
        <div class="summary-value">{{ formatMoney(summary.spend) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">单次点击成本 (CPC)</div>
        <div class="summary-value">{{ formatCpc(summary.cpc) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">7天总销售额</div>
        <div class="summary-value">{{ formatMoney(summary.sales7d) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">7天总销售量(#)</div>
        <div class="summary-value">{{ formatInt(summary.units7d) }}</div>
      </div>
      <div class="summary-card">
        <div class="summary-label">ACOS / ROAS</div>
        <div class="summary-value">{{ acosText }} / {{ roasText }}</div>
      </div>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索广告活动 / 广告组 / SKU / ASIN / 账号"
          clearable
          class="search-input"
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        />
        <el-select
          v-model="statDate"
          placeholder="全部日期"
          clearable
          class="filter-select"
          @change="handleFilterChange"
        >
          <el-option v-for="item in dateOptions" :key="item" :value="item" :label="item" />
        </el-select>
        <el-select
          v-model="country"
          placeholder="全部国家/地区"
          clearable
          class="filter-select"
          @change="handleFilterChange"
        >
          <el-option v-for="item in countryOptions" :key="item" :value="item" :label="item" />
        </el-select>
        <el-button @click="handleQuery">查询</el-button>
        <el-button v-if="search || statDate || country" link type="primary" @click="handleReset">
          重置
        </el-button>
      </div>
      <div class="toolbar-right">
        <span class="group-count">共 {{ formatInt(total) }} 个广告组</span>
      </div>
    </div>

    <el-table :data="rows" size="small" class="ad-table" header-cell-class-name="ad-th">
      <el-table-column prop="statDate" label="日期" width="100" fixed="left" />
      <el-table-column prop="accountShort" label="账号" width="80" fixed="left">
        <template #default="{ row }">
          <span v-if="row.accountShort">{{ row.accountShort }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="currency" label="货币" width="72">
        <template #default="{ row }">
          <span v-if="row.currency">{{ row.currency }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="campaignName" label="广告活动名称" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.campaignName">{{ row.campaignName }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="adGroupName" label="广告组名称" min-width="230" show-overflow-tooltip />
      <el-table-column prop="country" label="国家/地区" width="96">
        <template #default="{ row }">
          <span v-if="row.country">{{ row.country }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="adSku" label="广告SKU" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.adSku">{{ row.adSku }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="adAsin" label="广告ASIN" width="110" show-overflow-tooltip />
      <el-table-column prop="impressions" label="展示量" width="96" align="right">
        <template #default="{ row }">{{ formatInt(row.impressions) }}</template>
      </el-table-column>
      <el-table-column prop="clicks" label="点击量" width="84" align="right">
        <template #default="{ row }">{{ formatInt(row.clicks) }}</template>
      </el-table-column>
      <el-table-column prop="ctr" label="点击率 (CTR)" width="112" align="right">
        <template #default="{ row }">{{ formatPercent(row.ctr) }}</template>
      </el-table-column>
      <el-table-column prop="cpc" label="单次点击成本 (CPC)" width="132" align="right">
        <template #default="{ row }">{{ formatCpc(row.cpc) }}</template>
      </el-table-column>
      <el-table-column prop="spend" label="花费" width="100" align="right">
        <template #default="{ row }">{{ formatMoney(row.spend) }}</template>
      </el-table-column>
      <el-table-column prop="sales7d" label="7天总销售额" width="112" align="right">
        <template #default="{ row }">{{ formatMoney(row.sales7d) }}</template>
      </el-table-column>
      <el-table-column prop="acos" label="ACOS" width="90" align="right">
        <template #default="{ row }">{{ formatPercent(row.acos) }}</template>
      </el-table-column>
      <el-table-column prop="units7d" label="7天总销售量(#)" width="122" align="right">
        <template #default="{ row }">{{ formatInt(row.units7d) }}</template>
      </el-table-column>
      <el-table-column prop="cvr" label="CVR" width="90" align="right">
        <template #default="{ row }">{{ formatPercent(row.cvr) }}</template>
      </el-table-column>
      <el-table-column prop="tacos" label="TACOS" width="90" align="right">
        <template #default="{ row }">{{ formatPercent(row.tacos) }}</template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <span class="pager-total">共 {{ formatInt(total) }} 条记录</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="prev, pager, next, sizes, jumper"
        background
        @current-change="loadAds"
        @size-change="handleQuery"
      />
    </div>

    <div v-if="!loading && !rows.length" class="empty-hint">
      暂无广告推广数据。点击「导入文件夹」选择每周「商品推广表」文件夹，系统会读取文件夹内全部 Excel（需包含「广告组名称」列），按文件名日期 + 账号 + 广告组名称 聚合入库。
    </div>
  </div>
</template>

<style scoped>
.ad-monitor-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 18px 18px;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.page-hint {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
  max-width: 1080px;
}

.page-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 10px;
}

.summary-card {
  background: #f7f9fc;
  border: 1px solid #eef1f6;
  border-radius: 6px;
  padding: 10px 14px;
}

.summary-label {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.summary-value {
  margin-top: 4px;
  font-size: 18px;
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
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
  width: 300px;
}

.filter-select {
  width: 160px;
}

.group-count {
  font-size: 12px;
  color: #606266;
}

.ad-table :deep(.cell) {
  font-size: 13px;
}

.ad-table :deep(.ad-th) {
  background: #f7f8fa;
  color: #303133;
  font-weight: 600;
}

.cell-empty {
  color: #c8ccd4;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.pager-total {
  font-size: 12px;
  color: #909399;
}

.empty-hint {
  margin: 0;
  padding: 32px;
  text-align: center;
  font-size: 13px;
  color: #909399;
  background: #fafcff;
  border-radius: 6px;
}
</style>
