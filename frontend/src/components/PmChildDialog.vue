<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  addPmApprovalApi,
  addPmBlockerApi,
  addPmLogApi,
  addPmMilestoneApi,
  addPmResourceApi,
  date,
  text,
  updatePmApprovalApi,
  updatePmBlockerApi,
  updatePmLogApi,
  updatePmMilestoneApi,
  updatePmResourceApi,
} from '@/api/pm'
import type { PmApproval, PmBlocker, PmChildKind, PmLog, PmMilestone, PmResource } from '@/types'

/**
 * 项目明细的新增 / 修改对话框：进展、节点、卡点、所需资源、审批共用，
 * 按类别显示各自的字段
 */
const props = defineProps<{
  modelValue: boolean
  kind: PmChildKind
  /** 修改时的原记录，新增时为空 */
  record: PmLog | PmMilestone | PmBlocker | PmResource | PmApproval | null
  projectId: number
  /** 项目的默认审批领导，用于审批事项的输入提示 */
  leader: string | null
}>()
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void; (e: 'saved'): void }>()

type AnyRecord = PmLog | PmMilestone | PmBlocker | PmResource | PmApproval

const META: Record<PmChildKind, { title: string; name: string }> = {
  logs: { title: '记录进展', name: '进展内容' },
  milestones: { title: '添加节点', name: '节点名称' },
  blockers: { title: '记录卡点', name: '卡点' },
  resources: { title: '添加资源', name: '资源名称' },
  approvals: { title: '添加审批事项', name: '审批事项' },
}

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})
const isEdit = computed(() => props.record !== null)
const dialogTitle = computed(() => (isEdit.value ? '修改' : META[props.kind].title))
const nameField = computed(() => META[props.kind].name)

const today = () => {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

const form = reactive({
  // 进展
  workDate: today(),
  content: '',
  progress: null as number | null,
  // 节点
  title: '',
  dueDate: null as string | null,
  milestoneStatus: 'pending',
  doneDate: null as string | null,
  // 卡点
  detail: '',
  owner: '',
  raisedDate: today(),
  blockerStatus: 'open',
  resolvedDate: null as string | null,
  resolution: '',
  // 资源
  name: '',
  amount: '',
  resourceStatus: 'pending',
  note: '',
  // 审批
  approver: '',
  submitDate: today(),
  approvalStatus: 'pending',
  resultDate: null as string | null,
  remark: '',
})

/** 打开对话框时按原记录回填 */
function reset(record: AnyRecord | null) {
  Object.assign(form, {
    workDate: today(),
    content: '',
    progress: null,
    title: '',
    dueDate: null,
    milestoneStatus: 'pending',
    doneDate: null,
    detail: '',
    owner: '',
    raisedDate: today(),
    blockerStatus: 'open',
    resolvedDate: null,
    resolution: '',
    name: '',
    amount: '',
    resourceStatus: 'pending',
    note: '',
    approver: '',
    submitDate: today(),
    approvalStatus: 'pending',
    resultDate: null,
    remark: '',
  })
  if (!record) return
  if ('workDate' in record) {
    form.workDate = record.workDate
    form.content = record.content
    form.progress = record.progress
  } else if ('doneDate' in record) {
    form.title = record.title
    form.dueDate = record.dueDate
    form.milestoneStatus = record.status
    form.doneDate = record.doneDate
  } else if ('resolution' in record) {
    form.title = record.title
    form.detail = record.detail ?? ''
    form.owner = record.owner ?? ''
    form.raisedDate = record.raisedDate
    form.blockerStatus = record.status
    form.resolvedDate = record.resolvedDate
    form.resolution = record.resolution ?? ''
  } else if ('amount' in record) {
    form.name = record.name
    form.amount = record.amount ?? ''
    form.resourceStatus = record.status
    form.note = record.note ?? ''
  } else {
    form.title = record.title
    form.approver = record.approver ?? ''
    form.submitDate = record.submitDate
    form.approvalStatus = record.status
    form.resultDate = record.resultDate
    form.remark = record.remark ?? ''
  }
}

watch(
  () => [props.modelValue, props.record, props.kind] as const,
  ([open, record]) => {
    if (open) reset(record)
  },
)

const formRef = ref<FormInstance>()
const saving = ref(false)
const rules = computed<FormRules>(() => {
  const name = props.kind === 'logs' ? 'content' : props.kind === 'resources' ? 'name' : 'title'
  return { [name]: [{ required: true, message: `请填写${nameField.value}`, trigger: 'blur' }] }
})

async function save() {
  if (!(await formRef.value?.validate().catch(() => false))) return
  const id = props.projectId
  const editing = isEdit.value
  const cid = props.record ? props.record.id : 0
  saving.value = true
  try {
    switch (props.kind) {
      case 'logs': {
        const data = { workDate: form.workDate, content: form.content.trim(), progress: form.progress }
        if (editing) await updatePmLogApi(id, cid, data)
        else await addPmLogApi(id, data)
        break
      }
      case 'milestones': {
        const data = {
          title: form.title.trim(),
          dueDate: date(form.dueDate),
          status: form.milestoneStatus,
          doneDate: form.milestoneStatus === 'done' ? date(form.doneDate) : null,
        }
        if (editing) await updatePmMilestoneApi(id, cid, data)
        else await addPmMilestoneApi(id, data)
        break
      }
      case 'blockers': {
        const done = form.blockerStatus === 'resolved'
        const data = {
          title: form.title.trim(),
          detail: text(form.detail),
          owner: text(form.owner),
          raisedDate: form.raisedDate,
          status: form.blockerStatus,
          resolvedDate: done ? date(form.resolvedDate) : null,
          resolution: done ? text(form.resolution) : null,
        }
        if (editing) await updatePmBlockerApi(id, cid, data)
        else await addPmBlockerApi(id, data)
        break
      }
      case 'resources': {
        const data = { name: form.name.trim(), amount: text(form.amount), status: form.resourceStatus, note: text(form.note) }
        if (editing) await updatePmResourceApi(id, cid, data)
        else await addPmResourceApi(id, data)
        break
      }
      case 'approvals': {
        const data = {
          title: form.title.trim(),
          approver: text(form.approver),
          submitDate: form.submitDate,
          status: form.approvalStatus,
          resultDate: form.approvalStatus === 'pending' ? null : date(form.resultDate),
          remark: text(form.remark),
        }
        if (editing) await updatePmApprovalApi(id, cid, data)
        else await addPmApprovalApi(id, data)
        break
      }
    }
    ElMessage.success(editing ? '已修改' : '已添加')
    visible.value = false
    emit('saved')
  } catch {
    /* 请求层已提示错误 */
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="dialogTitle" width="560px" append-to-body destroy-on-close>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
      <template v-if="kind === 'logs'">
        <el-form-item label="日期" prop="workDate">
          <el-date-picker v-model="form.workDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="nameField" prop="content">
          <el-input v-model="form.content" type="textarea" :rows="3" maxlength="2000" show-word-limit placeholder="这段时间做了什么、推进到哪一步" />
        </el-form-item>
        <el-form-item label="项目进度">
          <el-input-number v-model="form.progress" :min="0" :max="100" :value-on-clear="null" controls-position="right" />
          <span class="unit">%</span>
          <div class="hint">填写后会把项目进度更新为这个值；不填则不改变</div>
        </el-form-item>
      </template>

      <template v-else-if="kind === 'milestones'">
        <el-form-item :label="nameField" prop="title">
          <el-input v-model="form.title" maxlength="200" placeholder="如：需求评审、上线、验收" />
        </el-form-item>
        <el-form-item label="计划日期">
          <el-date-picker v-model="form.dueDate" type="date" value-format="YYYY-MM-DD" clearable style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.milestoneStatus">
            <el-radio value="pending">未完成</el-radio>
            <el-radio value="done">已完成</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.milestoneStatus === 'done'" label="完成日期">
          <el-date-picker v-model="form.doneDate" type="date" value-format="YYYY-MM-DD" clearable style="width: 100%" />
        </el-form-item>
      </template>

      <template v-else-if="kind === 'blockers'">
        <el-form-item :label="nameField" prop="title">
          <el-input v-model="form.title" maxlength="200" placeholder="遇到了什么阻碍" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.detail" type="textarea" :rows="2" maxlength="2000" show-word-limit placeholder="具体情况、影响范围" />
        </el-form-item>
        <el-form-item label="协调人">
          <el-input v-model="form.owner" maxlength="100" placeholder="谁来协调解决" />
        </el-form-item>
        <el-form-item label="提出日期">
          <el-date-picker v-model="form.raisedDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.blockerStatus">
            <el-radio value="open">未解决</el-radio>
            <el-radio value="resolved">已解决</el-radio>
          </el-radio-group>
        </el-form-item>
        <template v-if="form.blockerStatus === 'resolved'">
          <el-form-item label="解决日期">
            <el-date-picker v-model="form.resolvedDate" type="date" value-format="YYYY-MM-DD" clearable style="width: 100%" />
          </el-form-item>
          <el-form-item label="解决办法">
            <el-input v-model="form.resolution" type="textarea" :rows="2" maxlength="2000" show-word-limit />
          </el-form-item>
        </template>
      </template>

      <template v-else-if="kind === 'resources'">
        <el-form-item :label="nameField" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="如：后端开发、测试环境、预算" />
        </el-form-item>
        <el-form-item label="数量">
          <el-input v-model="form.amount" maxlength="100" placeholder="如：2 人、1 套环境（选填）" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.resourceStatus">
            <el-radio value="pending">未到位</el-radio>
            <el-radio value="ready">已到位</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" maxlength="500" placeholder="来源、到位时间等（选填）" />
        </el-form-item>
      </template>

      <template v-else>
        <el-form-item :label="nameField" prop="title">
          <el-input v-model="form.title" maxlength="200" placeholder="如：立项审批、合同用印、采购申请" />
        </el-form-item>
        <el-form-item label="审批领导">
          <el-input v-model="form.approver" maxlength="100" :placeholder="leader ? `默认为 ${leader}` : '审批领导的姓名'" />
        </el-form-item>
        <el-form-item label="提交日期">
          <el-date-picker v-model="form.submitDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.approvalStatus">
            <el-radio value="pending">审批中</el-radio>
            <el-radio value="approved">已通过</el-radio>
            <el-radio value="rejected">已驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.approvalStatus !== 'pending'" label="结果日期">
          <el-date-picker v-model="form.resultDate" type="date" value-format="YYYY-MM-DD" clearable style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="1000" placeholder="审批意见等（选填）" />
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.unit {
  margin-left: 6px;
  color: var(--sp-text-2);
}
.hint {
  width: 100%;
  font-size: 12px;
  color: var(--sp-text-2);
  line-height: 1.4;
}
</style>
