<template>
  <section class="clone-list-activity-pane" aria-label="清单动态时间线">
    <header class="clone-list-activity-header">
      <strong>{{ title }}动态</strong>
      <button type="button" aria-label="关闭清单动态" @click="emit('close')">
        <X :size="17" />
      </button>
    </header>
    <div class="clone-list-activity-scroll" aria-live="polite">
      <p v-if="loading && !items.length" class="clone-muted">正在加载清单动态…</p>
      <p v-else-if="error" class="clone-error" role="alert">
        {{ error }}
        <button type="button" @click="emit('load-more', true)">重试</button>
      </p>
      <p v-else-if="!items.length" class="clone-muted">暂无清单动态</p>
      <section v-for="group in groups" :key="group.key" class="clone-list-activity-group">
        <h3>{{ group.label }}</h3>
        <ol>
          <li v-for="item in group.items" :key="item.publicId">
            <span class="clone-list-activity-icon" :class="activityTone(item)">
              <component :is="activityIcon(item)" :size="16" />
            </span>
            <div class="clone-list-activity-copy">
              <p>
                <strong>{{ item.actorName || '当前用户' }}</strong>
                {{ item.summary }}
                <button type="button" class="clone-list-activity-task" @click="emit('open-task', item)">
                  {{ item.taskTitle || '未知任务' }}
                </button>
                <RouterLink
                  v-for="tag in activityTags(item)"
                  :key="tag.publicId"
                  :to="`/tasks/tag/${tag.publicId}`"
                  class="clone-list-activity-tag"
                  :style="{ '--activity-tag-color': tag.color || 'var(--accent)' }"
                >
                  {{ tag.name }}
                </RouterLink>
              </p>
              <time>{{ formatListActivityTime(item.createdAt) }}</time>
            </div>
          </li>
        </ol>
      </section>
      <button
        v-if="items.length < total"
        type="button"
        class="clone-list-activity-more"
        :disabled="loading"
        @click="emit('load-more', false)"
      >
        {{ loading ? '加载中…' : '加载更多' }}
      </button>
    </div>
  </section>
</template>

<script setup>
import { RouterLink } from "vue-router";
import { X } from "lucide-vue-next";

defineProps({
  title: { type: String, default: "" },
  loading: { type: Boolean, default: false },
  error: { type: String, default: "" },
  items: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  groups: { type: Array, default: () => [] },
  activityTone: { type: Function, required: true },
  activityIcon: { type: Function, required: true },
  activityTags: { type: Function, required: true },
  formatListActivityTime: { type: Function, required: true },
});

const emit = defineEmits(["close", "load-more", "open-task"]);
</script>
