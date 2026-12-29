<template>
  <div class="hke-wrap" @click.stop>
    <CalendarTaskCard
      inline
      :task="task"
      :lists="lists"
      :tags="tags"
      :focus-minutes="focusMinutes"
      @close="emit('close')"
      @complete="completeTask"
      @reopen="reopenTask"
      @update="updateTask"
      @delete="deleteTask"
      @focus="startFocus"
      @open-detail="openInWorkspace"
    />
    <p v-if="error" class="hke-error" role="alert">{{ error }}</p>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import CalendarTaskCard from '../../views/calendar/CalendarTaskCard.vue'
import { useTasksStore } from '../../stores/tasks.js'
import { message } from '../../services/message.js'

/**
 * 首页任务就地编辑：直接复用任务域完整编辑卡片（CalendarTaskCard inline 模式），
 * 支持标题、描述、检查项勾选、日期/时间段/提醒/重复、优先级、标签、清单切换、开始专注与删除。
 */
const props = defineProps({
  task: { type: Object, required: true }
})
const emit = defineEmits(['close', 'saved'])

const tasksStore = useTasksStore()
const router = useRouter()
const error = ref('')

const lists = computed(() => (tasksStore.lists || []).filter(item => !item.deleted && !item.archived))
const tags = computed(() => (tasksStore.tags || []).filter(item => !item.deleted))
const focusMinutes = computed(() => Number(props.task.focusMinutes || 0))

async function updateTask(patch) {
  try {
    await tasksStore.update(props.task, patch)
    error.value = ''
    emit('saved')
  } catch (exception) {
    error.value = exception?.response?.data?.detail || exception?.message || '任务保存失败'
  }
}

async function completeTask() {
  try {
    await tasksStore.complete(props.task)
    error.value = ''
    emit('saved')
  } catch (exception) {
    error.value = exception?.response?.data?.detail || exception?.message || '完成任务失败'
  }
}

async function reopenTask() {
  try {
    await tasksStore.reopen(props.task)
    error.value = ''
    emit('saved')
  } catch (exception) {
    error.value = exception?.response?.data?.detail || exception?.message || '重开任务失败'
  }
}

async function deleteTask() {
  if (!window.confirm(`删除任务「${props.task.title}」？`)) return
  try {
    await tasksStore.remove(props.task)
    error.value = ''
    message.success('任务已移至垃圾桶')
    emit('close')
    emit('saved')
  } catch (exception) {
    error.value = exception?.response?.data?.detail || exception?.message || '删除任务失败'
  }
}

function startFocus() {
  router.push({ path: '/tasks/focus', query: { task: props.task.publicId } })
}

function openInWorkspace() {
  router.push({ path: '/tasks/today', query: { task: props.task.publicId } })
}
</script>

<style scoped>
.hke-wrap {
  margin: 4px 0 8px;
}
.hke-error {
  margin: 6px 4px 0;
  color: var(--down);
  font-size: 11px;
}
</style>
