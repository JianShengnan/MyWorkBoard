<template>
      <div v-if="activeWorkspaceView === 'KANBAN'" class="clone-inline-board" aria-label="任务看板">
        <section v-for="group in groups" :key="group.key" class="clone-inline-board-column">
          <header class="clone-inline-board-column-head"><div><strong>{{ group.label }}</strong><small>{{ group.tasks.length }}</small></div><button type="button" :aria-label="`在${group.label}添加任务`" :title="`在${group.label}添加任务`" @click="openBoardQuickAdd(group)"><Plus :size="17" /></button></header>
          <form v-if="boardQuickAddOpen && boardQuickAddGroup?.key === group.key" class="clone-board-quick-inline" @submit.prevent="saveBoardQuickAdd" @keydown.esc.stop.prevent="closeBoardQuickAdd">
            <div class="clone-board-quick-entry" :class="{ 'has-error': boardQuickAddError }">
              <input :ref="el => { if (el) boardQuickAddInput = el }" v-model.trim="boardQuickAddTitle" autofocus maxlength="500" placeholder="准备做什么？" aria-label="看板任务标题" />
              <div class="clone-board-quick-actions">
                <button type="button" class="clone-board-quick-action clone-board-quick-date-action" :class="{ active: quickEntry.dateSelected && Boolean(quickEntry.dueAt) }" aria-label="设置日期" title="设置日期" :aria-expanded="quickAction === 'date'" @click="toggleQuickAction('date', $event.currentTarget)"><CalendarDays :size="16" /></button>
                <button type="button" class="clone-board-quick-action clone-board-quick-priority-action" :class="{ active: quickEntry.priority !== 'NONE' }" :data-priority="quickEntry.priority" aria-label="设置优先级" title="设置优先级" :aria-expanded="quickAction === 'priority'" @click="toggleQuickAction('priority', $event.currentTarget)"><Flag :size="16" /></button>
                <button type="button" class="clone-board-quick-action clone-board-quick-list-action" :class="{ active: quickEntry.listSelected && Boolean(quickEntry.listId) }" aria-label="选择清单" title="选择清单" :aria-expanded="quickAction === 'list'" @click="toggleQuickAction('list', $event.currentTarget)"><TaskOrganizationIcon v-if="quickSelectedList?.icon" :value="quickSelectedList.icon" :size="16" /><ListTodo v-else :size="16" /></button>
                <button type="button" class="clone-board-quick-icon-action" aria-label="更多任务属性" title="更多任务属性" :aria-expanded="quickAction === 'more' || quickAction === 'tags'" @click="toggleQuickAction('more', $event.currentTarget)"><Ellipsis :size="16" /></button>
                <button type="submit" class="clone-board-quick-submit" aria-label="添加任务" title="添加任务" :disabled="!boardQuickAddTitle || boardQuickAddSaving"><ArrowRight :size="18" /></button>
              </div>
              <input :ref="el => { if (el) boardQuickAttachmentInput = el }" class="clone-quick-file-input" type="file" multiple aria-label="选择看板新增附件" @change="selectBoardQuickAttachments" />
              <div v-if="boardQuickAddAttachments.length" class="clone-board-quick-attachments" aria-label="已选择看板附件"><span v-for="item in boardQuickAddAttachments" :key="item.id"><Paperclip :size="12" /><span>{{ item.name }}</span><button type="button" :aria-label="`移除附件 ${item.name}`" @click="boardQuickAddAttachments = boardQuickAddAttachments.filter(value => value.id !== item.id)"><X :size="12" /></button></span></div>
              <p v-if="boardQuickAddError" class="clone-board-quick-error" role="alert">{{ boardQuickAddError }}</p>
            </div>
          </form>
          <article v-for="task in group.tasks" :key="task.publicId" class="clone-inline-board-card" :class="{ selected: selectedTask?.publicId === task.publicId, checked: task.status === 'COMPLETED', 'is-note': isNoteTask(task) }" :data-priority="task.priority" tabindex="0" @click="openTaskRow(task, $event)" @keydown.enter.prevent="openTaskRow(task, $event)">
            <div class="clone-inline-board-card-title">
              <button v-if="!isNoteTask(task)" type="button" class="clone-inline-board-check" :class="{ completed: task.status === 'COMPLETED' }" :aria-label="`${task.status === 'COMPLETED' ? '重新打开' : '完成'}${task.title}`" @click.stop="toggleComplete(task)"><Check v-if="task.status === 'COMPLETED'" :size="12" /></button>
              <FileText v-else class="clone-inline-board-note-icon" :size="15" aria-hidden="true" />
              <strong>{{ task.title }}</strong>
            </div>
            <div v-if="showTags && task.tagIds?.length" class="clone-inline-board-tags" :aria-label="taskTagSummary(task)">
              <span v-for="tagId in visibleTaskTagIds(task)" :key="tagId" class="clone-inline-board-tag" :style="taskTagStyle(tagId)">{{ tagName(tagId) }}</span>
              <span v-if="task.tagIds.length > visibleTaskTagIds(task).length" class="clone-inline-board-tag-more" tabindex="0" :aria-label="taskTagSummary(task)" @mouseenter="showTagFlyout(task, $event)" @mouseleave="hideTagFlyoutSoon" @focus="showTagFlyout(task, $event)" @blur="hideTagFlyoutSoon">+{{ task.tagIds.length - visibleTaskTagIds(task).length }}</span>
            </div>
            <div class="clone-inline-board-meta">
              <button v-if="task.dueAt" type="button" class="clone-inline-board-date" :class="{ overdue: isTaskOverdue(task), today: isTaskDueToday(task) }" data-row-date-trigger @click.stop="openRowDateEditor(task, $event.currentTarget)"><CalendarClock :size="13" />{{ taskDateLabel(task) }}</button>
              <span v-if="task.rrule" class="clone-inline-board-indicator" :title="recurrenceLabel(task.rrule)"><Repeat2 :size="13" /></span>
              <span v-if="task.checklist?.length" class="clone-inline-board-indicator clone-inline-board-checklist" :title="`检查项 ${task.checklist.filter(item => item.completed).length}/${task.checklist.length}`"><span class="clone-inline-board-checklist-ring" :style="{ '--check-progress': `${task.checklist.filter(item => item.completed).length / task.checklist.length * 100}%` }"></span>{{ task.checklist.filter(item => item.completed).length }}/{{ task.checklist.length }}</span>
              <span v-if="task.description" class="clone-inline-board-indicator" title="有详细内容"><FileText :size="13" /></span>
              <span v-if="task.attachmentCount || task.attachments?.length" class="clone-inline-board-indicator" :title="`附件 ${task.attachmentCount || task.attachments.length} 个`"><Paperclip :size="13" />{{ task.attachmentCount || task.attachments.length }}</span>
              <span v-if="showListLink" class="clone-inline-board-list" @click.stop="navigateToTaskList(task)"><span class="clone-inline-board-list-dot" :style="{ backgroundColor: taskListColor(task) }"></span>{{ listName(task.listId) }}</span>
            </div>
          </article>
          <p v-if="!group.tasks.length" class="clone-inline-board-empty">无任务</p>
        </section>
      </div>
</template>

<script setup>
import { inject } from "vue";
import TaskOrganizationIcon from "../TaskOrganizationIcon.vue";
import {
  ArrowRight,
  CalendarClock,
  CalendarDays,
  Check,
  Ellipsis,
  FileText,
  Flag,
  ListTodo,
  Paperclip,
  Plus,
  Repeat2,
  X,
} from "lucide-vue-next";
import { TASK_WORKSPACE_KEY } from "../../../composables/tasks/taskWorkspaceContext.js";

const {
  activeWorkspaceView,
  boardQuickAddAttachments,
  boardQuickAddError,
  boardQuickAddGroup,
  boardQuickAddInput,
  boardQuickAddOpen,
  boardQuickAddSaving,
  boardQuickAddTitle,
  boardQuickAttachmentInput,
  closeBoardQuickAdd,
  groups,
  hideTagFlyoutSoon,
  isNoteTask,
  isTaskDueToday,
  isTaskOverdue,
  listName,
  navigateToTaskList,
  openBoardQuickAdd,
  openRowDateEditor,
  openTaskRow,
  quickAction,
  quickEntry,
  quickSelectedList,
  recurrenceLabel,
  saveBoardQuickAdd,
  selectBoardQuickAttachments,
  selectedTask,
  showListLink,
  showTagFlyout,
  showTags,
  tagName,
  taskDateLabel,
  taskListColor,
  taskTagStyle,
  taskTagSummary,
  toggleComplete,
  toggleQuickAction,
  visibleTaskTagIds,
} = inject(TASK_WORKSPACE_KEY);
</script>
