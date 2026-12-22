<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Bell, Close, Management, Position } from '@element-plus/icons-vue'
import { deleteNoticeApi, publishNoticeApi, setNoticeStatusApi } from '@/api/portal'
import { useAuthStore } from '@/stores/auth'
import { useNoticeStore } from '@/stores/notice'
import type { NoticeItem } from '@/types'

/** 顶栏铃铛：通知中心；管理员还可以发布公告、撤下或删除已发布的公告 */
const auth = useAuthStore()
const notice = useNoticeStore()

const KIND: Record<string, string> = { notice: '公告', quota: '费用', app: '应用' }
const LEVELS: Record<string, string> = { info: '通知', success: '好消息', warning: '提醒', danger: '紧急' }

// ---------- 发布 ----------
const publishVisible = ref(false)
const publishing = ref(false)
const form = reactive({ title: '', content: '', level: 'info', link: '' })

async function publish() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写公告标题')
    return
  }
  publishing.value = true
  try {
    await publishNoticeApi({
      title: form.title.trim(),
      content: form.content.trim(),
      level: form.level,
      link: form.link.trim(),
    })
    ElMessage.success('公告已发布，所有人都会在铃铛里收到提醒')
    publishVisible.value = false
    await notice.refresh()
  } catch {
    /* 请求层已提示错误 */
  } finally {
    publishing.value = false
  }
}

// ---------- 管理 ----------
const manageVisible = ref(false)

async function openManage() {
  manageVisible.value = true
  await notice.loadManaged()
}

async function toggleStatus(n: NoticeItem) {
  const withdraw = n.status === 1
  if (withdraw) {
    try {
      await ElMessageBox.confirm('撤下后通知中心不再显示这条公告，确定撤下？', '撤下公告', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    await setNoticeStatusApi(n.id, withdraw ? 0 : 1)
    await Promise.all([notice.loadManaged(), notice.refresh()])
  } catch {
    /* 请求层已提示错误 */
  }
}

async function remove(n: NoticeItem) {
  try {
    await ElMessageBox.confirm(`确定删除公告「${n.title}」？删除后不可恢复。`, '删除公告', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteNoticeApi(n.id)
    await Promise.all([notice.loadManaged(), notice.refresh()])
  } catch {
    /* 请求层已提示错误 */
  }
}

/** 关掉一条提醒：公告同时记为已读 */
function dismiss(key: string, i: { kind: string; refId: number | null; read: boolean }) {
  if (i.kind === 'notice' && !i.read && i.refId != null) notice.markRead([i.refId])
  notice.dismiss(key)
}

/** 后端返回的时间形如 2026-12-23T01:01:17，这里显示为 12-23 01:01 */
const time = (t: string) => (t ? t.replace('T', ' ').slice(5, 16) : '')
</script>

<template>
  <el-popover placement="bottom-end" width="380" trigger="click">
    <template #reference>
      <el-badge :value="notice.unread" :max="9" :hidden="notice.unread === 0" class="bell-badge">
        <el-button text :icon="Bell" title="通知" />
      </el-badge>
    </template>

    <div class="head">
      <span class="title">通知</span>
      <span v-if="notice.unread" class="count">{{ notice.unread }} 条未读</span>
      <span class="spacer" />
      <el-button v-if="notice.items.length" link type="primary" size="small" @click="notice.markAllRead">全部已读</el-button>
    </div>

    <div v-if="notice.items.length" class="list">
      <div v-for="i in notice.items" :key="i.key" class="item" :class="{ unread: !i.read }" @click="notice.open(i)">
        <i class="dot" :class="'l-' + i.level" />
        <div class="body">
          <div class="row">
            <span class="name">{{ i.title }}</span>
            <span class="tag" :class="'l-' + i.level">{{ KIND[i.kind] ?? i.kind }}</span>
          </div>
          <div v-if="i.content" class="text">{{ i.content }}</div>
          <div class="meta">{{ time(i.time) }}</div>
        </div>
        <el-tooltip content="不再显示" placement="top">
          <el-button class="close" text size="small" :icon="Close" @click.stop="dismiss(i.key, i)" />
        </el-tooltip>
      </div>
    </div>
    <div v-else class="empty">暂无通知</div>

    <div v-if="auth.isAdmin" class="foot">
      <el-button link type="primary" size="small" :icon="Position" @click="publishVisible = true">发布公告</el-button>
      <el-button link size="small" :icon="Management" @click="openManage">管理公告</el-button>
    </div>
  </el-popover>

  <el-dialog v-model="publishVisible" title="发布公告" width="520px">
    <el-form label-width="56px" label-position="left">
      <el-form-item label="标题">
        <el-input v-model="form.title" maxlength="100" show-word-limit placeholder="例如：周报助手上线" />
      </el-form-item>
      <el-form-item label="类型">
        <el-radio-group v-model="form.level">
          <el-radio-button v-for="(label, value) in LEVELS" :key="value" :value="value">{{ label }}</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="内容">
        <el-input
          v-model="form.content"
          type="textarea"
          :rows="4"
          maxlength="2000"
          show-word-limit
          placeholder="所有人都会在顶栏铃铛里看到这条公告"
        />
      </el-form-item>
      <el-form-item label="跳转">
        <el-input v-model="form.link" maxlength="255" placeholder="可选：点击公告后打开的门户路径（如 /report）或网址" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="publishVisible = false">取消</el-button>
      <el-button type="primary" :loading="publishing" @click="publish">发布</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="manageVisible" title="管理公告" width="760px">
    <el-table :data="notice.managed" max-height="420" size="small">
      <el-table-column label="标题" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">
          <el-tag size="small" :type="row.level === 'danger' ? 'danger' : row.level === 'warning' ? 'warning' : row.level === 'success' ? 'success' : 'info'">
            {{ LEVELS[row.level] ?? row.level }}
          </el-tag>
          <span class="n-title">{{ row.title }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84">
        <template #default="{ row }">
          <el-tag v-if="row.status === 1" size="small" type="success">发布中</el-tag>
          <el-tag v-else size="small" type="info">已撤下</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="发布人" width="100" show-overflow-tooltip>
        <template #default="{ row }">{{ row.createByName ?? '-' }}</template>
      </el-table-column>
      <el-table-column label="发布时间" width="136">
        <template #default="{ row }">{{ time(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="toggleStatus(row)">{{ row.status === 1 ? '撤下' : '重新发布' }}</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="manage-tip">发布中的公告会显示在所有人的通知中心；撤下后保留内容，可以随时重新发布。</div>
  </el-dialog>
</template>

<style scoped>
.bell-badge {
  margin-right: 6px;
}
.head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--sp-border);
}
.title {
  font-weight: 600;
  font-size: 14px;
}
.count {
  font-size: 12px;
  color: var(--sp-text-2);
}
.spacer {
  flex: 1;
}
.list {
  max-height: 420px;
  overflow: auto;
  margin: 4px -12px 0;
}
.item {
  display: flex;
  gap: 10px;
  padding: 8px 12px;
  cursor: pointer;
  align-items: flex-start;
}
.item:hover {
  background: var(--sp-hover);
}
.item .close {
  opacity: 0;
  flex-shrink: 0;
}
.item:hover .close {
  opacity: 1;
}
.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-top: 6px;
  flex-shrink: 0;
  background: currentColor;
}
.item.unread .dot {
  box-shadow: 0 0 0 3px color-mix(in srgb, currentColor 22%, transparent);
}
.body {
  flex: 1;
  min-width: 0;
}
.row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.name {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.item.unread .name {
  font-weight: 600;
}
.tag {
  flex-shrink: 0;
  font-size: 11px;
  padding: 0 5px;
  border-radius: 3px;
  line-height: 18px;
  background: color-mix(in srgb, currentColor 14%, transparent);
}
.text {
  font-size: 12px;
  color: var(--sp-text-2);
  margin-top: 2px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.meta {
  font-size: 11px;
  color: var(--sp-text-3);
  margin-top: 2px;
}
.empty {
  text-align: center;
  color: var(--sp-text-2);
  font-size: 13px;
  padding: 24px 0;
}
.foot {
  display: flex;
  justify-content: flex-end;
  padding-top: 8px;
  margin-top: 4px;
  border-top: 1px solid var(--sp-border);
}
.n-title {
  margin-left: 8px;
}
.manage-tip {
  font-size: 12px;
  color: var(--sp-text-2);
  margin-top: 10px;
}

/* 级别配色：沿用 Element Plus 的语义色，深浅色主题都适用 */
.l-info {
  color: var(--el-color-info);
}
.l-success {
  color: var(--el-color-success);
}
.l-warning {
  color: var(--el-color-warning);
}
.l-danger {
  color: var(--el-color-danger);
}
</style>
