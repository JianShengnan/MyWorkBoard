<template>
  <section class="clone-batch-panel" aria-label="批量操作面板">
    <header class="clone-batch-panel-head">
      <div><strong>已选择 <b>{{ selectedCount }}</b> 项</strong></div>
      <button type="button" class="clone-batch-cancel" @click="emit('clear')">取消</button>
    </header>
    <div class="clone-batch-fields">
      <label class="clone-batch-field">
        <CalendarClock :size="17" />
        <input
          :value="dueAt"
          type="datetime-local"
          aria-label="批量设置日期"
          @input="onDueAtInput($event.target.value)"
        />
        <button
          v-if="dueAt"
          type="button"
          aria-label="选择清除日期"
          title="选择清除日期"
          @click="emit('update:dueAt', ''); emit('update:dueClear', true)"
        >
          <X :size="14" />
        </button>
        <button
          type="button"
          class="clone-batch-apply"
          :disabled="!dueAt && !dueClear"
          @click="emit('apply', 'RESCHEDULE', { dueAt: dueClear ? '' : new Date(dueAt).toISOString() })"
        >
          {{ dueClear ? '清除' : '应用' }}
        </button>
      </label>
      <label class="clone-batch-field">
        <Flag :size="17" />
        <select
          :value="priority"
          aria-label="批量设置优先级"
          @change="emit('update:priority', $event.target.value)"
        >
          <option v-for="option in priorityOptions" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <button
          type="button"
          class="clone-batch-apply"
          @click="emit('apply', 'PRIORITY', { priority })"
        >
          应用
        </button>
      </label>
      <label class="clone-batch-field">
        <ListTodo :size="17" />
        <select
          :value="listId"
          aria-label="批量移动到清单"
          @change="emit('update:listId', $event.target.value)"
        >
          <option value="">选择清单</option>
          <option v-for="list in activeLists" :key="list.publicId" :value="list.publicId">
            {{ list.name }}
          </option>
        </select>
        <button
          type="button"
          class="clone-batch-apply"
          :disabled="!listId"
          @click="emit('apply', 'MOVE', { listId })"
        >
          应用
        </button>
      </label>
      <details class="clone-batch-tags">
        <summary><Tag :size="17" /><span>选择标签</span><small>{{ tagIds.length || '' }}</small></summary>
        <div>
          <label v-for="tag in sortedTags" :key="tag.publicId">
            <input
              type="checkbox"
              :value="tag.publicId"
              :checked="tagIds.includes(tag.publicId)"
              @change="toggleTag(tag.publicId, $event.target.checked)"
            />{{ tag.name }}
          </label>
          <button
            type="button"
            class="clone-batch-apply"
            :disabled="!tagIds.length"
            @click="emit('apply', 'TAGS', { tagIds })"
          >
            应用标签
          </button>
        </div>
      </details>
    </div>
    <div class="clone-batch-actions">
      <button type="button" class="batch-action-complete" @click="emit('apply', 'COMPLETE')">
        <CheckSquare :size="22" /><span>完成</span>
      </button>
      <button type="button" class="batch-action-pin" @click="emit('pin')">
        <Pin :size="22" /><span>置顶</span>
      </button>
      <button
        type="button"
        class="batch-action-parent"
        :disabled="!canSetParent"
        @click="emit('open-parent-picker')"
      >
        <ListTree :size="22" /><span>关联主任务</span>
      </button>
      <button type="button" class="batch-action-merge" disabled title="当前任务 API 没有安全合并任务的契约">
        <Merge :size="22" /><span>合并</span>
      </button>
      <button type="button" class="batch-action-duplicate" @click="emit('duplicate')">
        <CopyPlus :size="22" /><span>创建副本</span>
      </button>
      <button type="button" class="batch-action-note" disabled title="不能在多选模式下转换为笔记">
        <StickyNote :size="22" /><span>转换为笔记</span>
      </button>
      <button type="button" class="batch-action-sticky" @click="emit('open-sticky-note')">
        <StickyNote :size="22" /><span>打开便签</span>
      </button>
      <button type="button" class="batch-action-copy" @click="emit('copy-text')">
        <Copy :size="22" /><span>复制文本</span>
      </button>
      <button type="button" class="batch-action-delete danger" @click="emit('delete')">
        <Trash2 :size="22" /><span>删除</span>
      </button>
    </div>
  </section>
</template>

<script setup>
import {
  CalendarClock,
  CheckSquare,
  Copy,
  CopyPlus,
  Flag,
  ListTodo,
  ListTree,
  Merge,
  Pin,
  StickyNote,
  Tag,
  Trash2,
  X,
} from "lucide-vue-next";

const props = defineProps({
  selectedCount: { type: Number, required: true },
  dueAt: { type: String, default: "" },
  dueClear: { type: Boolean, default: false },
  priority: { type: String, default: "NONE" },
  listId: { type: String, default: "" },
  tagIds: { type: Array, default: () => [] },
  priorityOptions: { type: Array, default: () => [] },
  activeLists: { type: Array, default: () => [] },
  sortedTags: { type: Array, default: () => [] },
  canSetParent: { type: Boolean, default: false },
});

const emit = defineEmits([
  "update:dueAt",
  "update:dueClear",
  "update:priority",
  "update:listId",
  "update:tagIds",
  "clear",
  "apply",
  "pin",
  "open-parent-picker",
  "duplicate",
  "open-sticky-note",
  "copy-text",
  "delete",
]);

function onDueAtInput(value) {
  emit("update:dueAt", value);
  emit("update:dueClear", false);
}

function toggleTag(id, checked) {
  const next = checked
    ? [...new Set([...props.tagIds, id])]
    : props.tagIds.filter((item) => item !== id);
  emit("update:tagIds", next);
}
</script>
