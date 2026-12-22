<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close, CollectionTag, Star, StarFilled } from '@element-plus/icons-vue'

const emit = defineEmits<{ select: [text: string] }>()

const STORAGE_KEY = 'sp_quick_prompts'

const BUILTIN = [
  { name: '总结要点', text: '请把下面的内容总结成要点，每条不超过 30 字：\n\n' },
  { name: '润色文字', text: '请润色下面这段文字，使其更通顺、专业，保留原意：\n\n' },
  { name: '解释代码', text: '请逐行解释下面这段代码的作用，并指出可能的问题：\n\n' },
  { name: '制定计划', text: '请帮我制定一个关于「」的执行计划，按周拆解，列出里程碑。' },
  { name: '头脑风暴', text: '请围绕「」给出 10 个有创意的点子，每个用一句话说明。' },
  { name: '翻译成英文', text: '请把下面的中文翻译成地道、专业的英文：\n\n' },
]

const custom = ref<string[]>(JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]'))
const visible = ref(false)

async function saveCurrent() {
  const { value } = await ElMessageBox.prompt('保存一条快捷指令（下次可直接使用）', '新建快捷指令', {
    inputPlaceholder: '例如：请把以下内容改写成周报格式：',
  })
  const text = value.trim()
  if (!text) return
  custom.value = [...custom.value, text].slice(-20)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(custom.value))
  ElMessage.success('已保存')
}

function remove(i: number) {
  custom.value.splice(i, 1)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(custom.value))
}

const hasCustom = computed(() => custom.value.length > 0)
</script>

<template>
  <el-popover v-model:visible="visible" width="380" trigger="click" placement="top-start">
    <template #reference>
      <el-button text :icon="CollectionTag">快捷指令</el-button>
    </template>
    <div class="lib">
      <div class="lib-head">
        <span>点击填入输入框</span>
        <el-button text size="small" :icon="Star" @click="saveCurrent">新建</el-button>
      </div>
      <div class="group">内置</div>
      <div v-for="p in BUILTIN" :key="p.name" class="item" @click="emit('select', p.text); visible = false">
        <el-icon><StarFilled /></el-icon><span>{{ p.name }}</span>
      </div>
      <template v-if="hasCustom">
        <div class="group">我的</div>
        <div v-for="(t, i) in custom" :key="i" class="item" @click="emit('select', t); visible = false">
          <el-icon><Star /></el-icon><span class="ellipsis">{{ t }}</span>
          <el-icon class="del" @click.stop="remove(i)"><Close /></el-icon>
        </div>
      </template>
    </div>
  </el-popover>
</template>

<style scoped>
.lib-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--sp-text-2);
  margin-bottom: 4px;
}
.group {
  font-size: 12px;
  color: var(--sp-text-2);
  margin: 8px 0 2px;
}
.item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 6px;
  cursor: pointer;
}
.item:hover {
  background: var(--sp-active);
}
.ellipsis {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.del {
  opacity: 0;
}
.item:hover .del {
  opacity: 0.7;
}
</style>
