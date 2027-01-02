<template>
      <header v-if="selectedTask || editorOpen" class="clone-detail-toolbar" @click.stop>
        <button v-if="isMobileSidebar" type="button" class="clone-detail-back" aria-label="关闭任务详情，返回列表" @click="closeDetail"><ArrowLeft :size="19" /></button>
        <div class="clone-detail-toolbar-main">
          <button v-if="!editorOpen && !isNoteSelected" type="button" class="clone-detail-status-tool" :class="{ completed: selectedTask?.status === 'COMPLETED', abandoned: selectedTask?.status === 'ABANDONED' }" :aria-label="selectedTask?.status === 'COMPLETED' ? '重新打开任务' : '标记任务完成'" @click="toggleComplete(selectedTask)"><Check v-if="selectedTask?.status === 'COMPLETED'" :size="14" /></button>
          <button v-else-if="editorOpen && !isNoteSelected" type="button" class="clone-detail-status-tool" :class="{ completed: draft.status === 'COMPLETED', abandoned: draft.status === 'ABANDONED' }" aria-label="任务完成状态" @click="draft.status = draft.status === 'COMPLETED' ? 'OPEN' : 'COMPLETED'"><Check v-if="draft.status === 'COMPLETED'" :size="14" /></button>
          <button :ref="el => { datePopoverAnchor = el }" type="button" class="clone-detail-tool" :class="{ overdue: detailDateOverdue }" aria-label="设置日期" :aria-expanded="datePopoverOpen" @click.stop="toggleDatePopover">
            <CalendarClock :size="15" /><span>{{ dateToolbarLabel }}</span>
          </button>
          <span v-if="editorOpen ? (draft.rrule === 'CUSTOM' ? draft.customRrule : draft.rrule) : selectedTask?.rrule" class="clone-detail-repeat-indicator" role="img" aria-label="重复任务" title="重复任务">
            <Repeat2 :size="15" />
          </span>
          <Teleport to="body"><div v-if="datePopoverOpen" class="clone-date-popover-shell" :style="detailDatePopoverStyle" @click.stop>
            <TaskDatePanel
              :due-at="detailPanelDueAt"
              :start-at="detailPanelStartAt"
              :all-day="detailPanelAllDay"
              :rrule="detailPanelRrule"
              :recurrence-anchor="detailPanelAnchor"
              :reminder="detailPanelReminder"
              :initial-menu="detailDateMenu"
              @apply="applyDetailDatePanel"
              @clear="clearDetailDatePanel"
            />
          </div></Teleport>
        </div>
        <div v-if="!isNoteSelected" class="clone-detail-toolbar-actions">
          <button :ref="el => { priorityPopoverAnchor = el }" type="button" class="clone-detail-priority-tool" :data-priority="editorOpen ? draft.priority : selectedTask?.priority" aria-label="设置优先级" :aria-expanded="priorityPopoverOpen" @click.stop="togglePriorityPopover"><Flag :size="17" /></button>
          <Teleport to="body"><div v-if="priorityPopoverOpen" class="clone-toolbar-popover clone-priority-toolbar-popover" :style="attributePopoverStyle('priority')" @click.stop>
            <strong>优先级</strong>
            <button v-for="option in priorityOptions" :key="option.value" type="button" class="clone-priority-option" :class="[`priority-${option.value.toLowerCase()}`, { active: (editorOpen ? draft.priority : selectedTask?.priority) === option.value }]" @click="editorOpen ? (draft.priority = option.value) : setTaskPriority(option.value); priorityPopoverOpen = false"><i aria-hidden="true"></i><span>{{ option.label }}</span></button>
          </div></Teleport>
        </div>
        <div v-if="selectedTask?.checklist?.length" class="clone-detail-header-progress" aria-hidden="true"><span :style="{ transform: `scaleX(${selectedTask.checklist.filter((item) => item.completed).length / selectedTask.checklist.length})` }"></span></div>
      </header>
      <div v-if="!selectedTask && !editorOpen" class="clone-detail-empty">
        <span class="clone-detail-empty-icon">✦</span>
        <strong>{{ isNoteListView ? '选择一篇笔记' : '选择一个任务' }}</strong>
        <p>{{ isNoteListView ? '笔记内容、标签和活动记录会显示在这里' : '任务详情、检查项和活动记录会显示在这里' }}</p>
      </div>
      <form
        v-else-if="editorOpen"
        class="clone-detail-form"
        @submit.prevent="saveDetail"
      >
        <label>标题<input v-model="draft.title" required autofocus /></label
        ><label
          >描述<TaskMilkdownEditor
            v-model="draft.description"
            label="任务描述"
            placeholder="补充任务描述"
            :toolbar-visible="true"
        /></label>
          <div class="clone-form-grid clone-detail-section">
          <label
            >清单<select v-model="draft.listId">
              <option
                v-for="list in store.lists.filter((item) => !item.archived)"
                :key="list.publicId"
                :value="list.publicId"
              >
                {{ list.name }}
              </option>
            </select></label
          ><label
            >父任务<select v-model="draft.parentId" aria-label="父任务">
              <option value="">无</option>
              <option
                v-for="task in parentOptions"
                :key="task.publicId"
                :value="task.publicId"
              >
                {{ task.title }}
              </option>
            </select></label
          >
        </div>
          <div class="clone-form-grid clone-detail-section">
          <label
            >优先级<select v-model="draft.priority">
              <option value="NONE">无优先级</option>
              <option value="LOW">低</option>
              <option value="MEDIUM">中</option>
              <option value="HIGH">高</option>
            </select></label
          ><label
            >持续分钟数<input
              v-model.number="draft.durationMinutes"
              type="number"
              min="0"
              step="5"
          /></label>
        </div>
        <div class="clone-form-grid">
          <label class="clone-popover-field"
            >开始时间<input
              v-model="draft.startAt"
              type="datetime-local" /></label
          ><label class="clone-popover-field"
            >截止时间
            <button type="button" class="clone-field-trigger" @click.stop="datePopoverOpen = !datePopoverOpen">
              <CalendarClock :size="15" /><span>{{ draft.dueAt ? formatDate(draft.dueAt) : '设置日期和时间' }}</span>
            </button>
            <div v-if="datePopoverOpen" class="clone-field-popover" @click.stop>
              <strong>日期和时间</strong>
              <input v-model="draft.dueAt" type="datetime-local" aria-label="截止日期时间" />
              <div class="clone-popover-actions">
                <button type="button" @click="draft.dueAt = toLocal(new Date()); datePopoverOpen = false">今天</button>
                <button type="button" @click="draft.dueAt = toLocal(addDays(new Date(), 1)); datePopoverOpen = false">明天</button>
                <button type="button" @click="draft.dueAt = ''; datePopoverOpen = false">清除</button>
              </div>
            </div>
          </label>
        </div>
        <label class="clone-inline-check"
          ><input v-model="draft.allDay" type="checkbox" />全天任务</label
        >
        <div class="clone-form-grid">
          <label class="clone-popover-field"
            >重复
            <button type="button" class="clone-field-trigger" @click.stop="repeatPopoverOpen = !repeatPopoverOpen">
              <span>{{ recurrenceLabel(draft.rrule) }}</span><ChevronDown :size="14" />
            </button>
            <div v-if="repeatPopoverOpen" class="clone-field-popover clone-repeat-popover" @click.stop>
              <strong>重复</strong>
              <button v-for="option in recurrenceOptions" :key="option.value" type="button" :class="{ active: draft.rrule === option.value }" @click="draft.rrule = option.value; repeatPopoverOpen = false">{{ option.label }}</button>
            </div>
          </label><label v-if="draft.rrule"
            >循环基准<select v-model="draft.recurrenceAnchor">
              <option value="DUE_DATE">按到期日期</option>
              <option value="COMPLETION_DATE">按完成日期</option>
            </select></label
          >
        </div>
        <label v-if="draft.rrule === 'CUSTOM'" class="clone-detail-section"
          >RRULE<input
            v-model="draft.customRrule"
            placeholder="FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR"
        /></label>
        <fieldset class="clone-reminder-editor clone-detail-section">
          <legend>提醒</legend>
          <label class="clone-inline-check"
            ><input
              v-model="draft.reminderEnabled"
              type="checkbox"
            />启用站内提醒</label
          >
          <div v-if="draft.reminderEnabled" class="clone-form-grid">
            <label
              >方式<select v-model="draft.reminderKind">
                <option value="RELATIVE">相对截止时间</option>
                <option value="ABSOLUTE">指定时间</option>
              </select></label
            ><label v-if="draft.reminderKind === 'RELATIVE'"
              >提前<select v-model.number="draft.reminderOffset">
                <option :value="0">准时</option>
                <option :value="5">5 分钟</option>
                <option :value="15">15 分钟</option>
                <option :value="30">30 分钟</option>
                <option :value="60">1 小时</option>
                <option :value="1440">1 天</option>
              </select></label
            ><label v-else
              >提醒时间<input v-model="draft.remindLocal" type="datetime-local"
            /></label>
          </div>
        </fieldset>
        <fieldset v-if="store.tags.length" class="clone-tags">
          <legend>标签</legend>
          <label v-for="tag in store.tags" :key="tag.publicId"
            ><input
              v-model="draft.tagIds"
              type="checkbox"
              :value="tag.publicId"
            />{{ tag.name }}</label
          >
        </fieldset>
        <section class="clone-checklist-editor" aria-label="检查项">
          <header><strong>检查项</strong><button type="button" aria-label="添加检查项" @click="addChecklistItem"><Plus :size="15" /></button></header>
          <div v-for="(item, index) in draft.checklistItems" :key="item.id || index" class="clone-checklist-row" :class="{ 'drop-target': checklistDropTarget === index }" @dragover.prevent="checklistDropTarget = index" @dragleave="leaveEditChecklistRow" @drop.prevent="dropChecklistItem(index)">
            <button type="button" class="clone-checklist-grip" draggable="true" :aria-label="`拖动检查项 ${index + 1}`" @dragstart="dragChecklistItem(index, $event)" @dragend="checklistDropTarget = null"><GripVertical :size="14" /></button>
            <input v-model="item.completed" type="checkbox" :aria-label="`完成检查项 ${index + 1}`" />
            <input v-model="item.title" :class="{ completed: item.completed }" :aria-label="`检查项 ${index + 1}`" placeholder="添加检查项" />
            <button type="button" :aria-label="`上移检查项 ${index + 1}`" :disabled="index === 0" @click="moveChecklistItem(index, -1)">↑</button>
            <button type="button" :aria-label="`下移检查项 ${index + 1}`" :disabled="index === draft.checklistItems.length - 1" @click="moveChecklistItem(index, 1)">↓</button>
            <button type="button" aria-label="删除检查项" @click="removeChecklistItem(index)"><Trash2 :size="14" /></button>
          </div>
          <button v-if="!draft.checklistItems.length" type="button" class="clone-checklist-add" @click="addChecklistItem"><Plus :size="14" />添加检查项</button>
        </section>
        <section v-if="editing" class="clone-collaboration-section">
          <header class="clone-section-heading">
            <h3>评论 <span>{{ comments.length }}</span></h3>
          </header>
          <p v-if="commentError" class="clone-error" role="alert">{{ commentError }}</p>
          <p v-if="!store.online && !commentError" class="clone-muted">离线时无法加载评论，联网后可发表评论</p>
          <article v-for="comment in comments" :key="comment.publicId" class="clone-comment">
            <header>
              <strong>{{ comment.authorName || '当前用户' }}</strong>
              <time>{{ formatDate(comment.createdAt) }}</time>
            </header>
            <TaskMarkdownPreview
              v-if="editingCommentId !== comment.publicId"
              :value="comment.bodyMarkdown || ''"
            />
            <textarea v-else v-model="commentEditDraft" aria-label="编辑评论" placeholder="编辑评论内容" />
            <div class="clone-comment-actions">
              <button v-if="editingCommentId !== comment.publicId" type="button" @click="startCommentEdit(comment)">编辑</button>
              <button v-if="editingCommentId !== comment.publicId" type="button" @click="removeComment(comment)">删除</button>
              <button v-if="editingCommentId === comment.publicId" type="button" @click="saveComment(comment)">保存</button>
              <button v-if="editingCommentId === comment.publicId" type="button" @click="cancelCommentEdit">取消</button>
            </div>
          </article>
          <div class="clone-comment-compose">
            <TaskMilkdownEditor v-model="commentDraft" label="添加评论" placeholder="写下评论，支持 Markdown" />
            <button type="button" class="clone-primary-button" :disabled="!commentDraft.trim() || !store.online" @click="addComment">发表评论</button>
          </div>
        </section>
        <section v-if="editing" class="clone-collaboration-section">
          <header class="clone-section-heading">
            <h3>附件 <span>{{ attachments.length }}</span></h3>
            <label class="clone-attachment-upload">
              <Paperclip :size="14" />上传附件
              <input type="file" hidden @change="uploadAttachment" />
            </label>
          </header>
          <progress v-if="attachmentProgress" max="100" :value="attachmentProgress" />
          <p v-if="attachmentError" class="clone-error" role="alert">{{ attachmentError }}</p>
          <p v-if="!store.online && !attachmentError" class="clone-muted">离线时无法加载附件，联网后可上传或下载</p>
          <button v-if="pendingAttachment && !store.online" type="button" class="clone-retry" @click="retryAttachment">联网后重试：{{ pendingAttachment.name }}</button>
          <p v-if="!attachments.length" class="clone-muted">暂无附件</p>
          <ul v-else class="clone-attachment-list">
            <li v-for="file in attachments" :key="file.publicId">
              <Paperclip :size="14" />
              <span>{{ file.fileName }} <small>{{ formatBytes(file.sizeBytes) }}</small></span>
              <button type="button" :aria-label="`下载附件${file.fileName}`" @click="downloadAttachment(file)"><Download :size="14" /></button>
              <button type="button" :aria-label="`删除附件${file.fileName}`" @click="removeAttachment(file)"><Trash2 :size="14" /></button>
            </li>
          </ul>
        </section>
        <section v-if="editing" class="clone-activity-section">
          <h3>活动记录</h3>
          <p v-if="activityLoading" class="clone-muted">加载中…</p>
          <p v-else-if="!activities.length" class="clone-muted">{{ store.online ? "暂无活动记录" : "离线时无法加载活动记录" }}</p>
          <ol v-else>
            <li v-for="item in activities" :key="item.publicId">
              <strong>{{ item.summary }}</strong><time>{{ formatDate(item.createdAt) }}</time>
            </li>
          </ol>
        </section>
        <div class="clone-detail-actions">
          <button
            type="button"
            class="danger"
            @click="deleteTask(editing || selectedTask)"
          >
            <Trash2 :size="15" />删除</button
          ><button type="submit" class="clone-primary-button">保存</button>
        </div>
      </form>
      <div v-else class="clone-detail-read">
        <div class="clone-detail-title">
          <h2 v-if="!inlineTitleEditing"><button type="button" aria-label="编辑任务标题" @click="beginInlineTitleEdit">{{ selectedTask.title }}</button></h2>
          <input v-else v-model="inlineTitleDraft" class="clone-inline-title-input" aria-label="任务标题" maxlength="500" autofocus @keydown.enter.prevent="$event.target.blur()" @keydown.esc.prevent="cancelInlineTitleEdit" @blur="saveInlineTitle" />
          <button v-if="!isNoteSelected" type="button" class="clone-detail-content-toggle" aria-label="在描述和检查事项之间转换" :title="selectedTask.checklist?.length ? '转换为描述' : '转换为检查事项'" @click="toggleDescriptionChecklist(selectedTask)"><ListTodo v-if="selectedTask.checklist?.length" :size="16" /><AlignLeft v-else :size="16" /></button>
        </div>
        <div class="clone-detail-description-block" :class="{ 'toolbar-open': detailRichToolbarOpen }">
          <div class="clone-detail-block-add">
            <button type="button" class="clone-detail-block-add-trigger" aria-label="插入内容" :aria-expanded="detailBlockMenuOpen" @click.stop="toggleDetailBlockMenu"><Plus :size="16" /></button>
            <div v-if="detailBlockMenuOpen" class="clone-detail-block-menu" role="menu" aria-label="插入内容" @click.stop>
              <button role="menuitem" type="button" @click="insertDetailBlock('heading1')"><Heading1 :size="16" />一级标题</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('heading2')"><Heading2 :size="16" />二级标题</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('heading3')"><Heading3 :size="16" />三级标题</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('list')"><List :size="16" />无序列表</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('ordered')"><ListOrdered :size="16" />有序列表</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('check')"><CheckSquare :size="16" />检查项</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('quote')"><Quote :size="16" />引用</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('divider')"><Minus :size="16" />水平分割线</button>
              <div class="clone-detail-more-separator" aria-hidden="true"></div>
              <button role="menuitem" type="button" @click="insertDetailBlock('attachment')"><Paperclip :size="16" />附件</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('subtask')"><ListPlus :size="16" />子任务</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('tag')"><Tag :size="16" />标签</button>
              <button role="menuitem" type="button" @click="insertDetailBlock('linkTask')"><Link :size="16" />关联任务/笔记</button>
            </div>
            <div v-if="detailLinkPickerOpen" class="clone-detail-link-picker" role="dialog" aria-label="关联任务或笔记" @click.stop>
              <input v-model="detailLinkQuery" type="text" aria-label="搜索任务或笔记" placeholder="搜索" />
              <div class="clone-detail-link-options">
                <button v-for="task in detailLinkOptions" :key="task.publicId" type="button" @click="chooseDetailLinkTask(task)"><span>{{ task.title }}</span><small>{{ listName(task.listId) }}</small></button>
                <span v-if="!detailLinkOptions.length">没有匹配的任务</span>
              </div>
              <div class="clone-popover-actions"><button type="button" @click="detailLinkPickerOpen = false">取消</button></div>
            </div>
          </div>
          <TaskMilkdownEditor :ref="el => { detailDescriptionEditor = el }" v-model="inlineDescriptionDraft" :toolbar-visible="detailRichToolbarOpen" label="任务描述" placeholder="输入内容…" @update:model-value="scheduleInlineDescriptionSave" @focus="holdInlineDescriptionSync" @blur="releaseInlineDescriptionSync" />
          <small v-if="inlineDescriptionError" class="clone-inline-save-status error" role="alert">{{ inlineDescriptionError }}</small>
        </div>
        <section v-if="selectedTask.focusMinutes" class="clone-detail-focus-summary" aria-label="专注记录">
          <Timer :size="14" /><span>累计专注</span><strong>{{ selectedTask.focusMinutes }} 分钟</strong>
        </section>
        <section v-if="!isNoteSelected" class="clone-checklist-read" :class="{ 'is-empty': !selectedTask.checklist?.length }" aria-label="检查项">
          <div v-if="selectedTask.checklist?.length" class="clone-detail-checklist-progress" role="progressbar" :aria-valuenow="selectedTask.checklist.filter((item) => item.completed).length" :aria-valuemin="0" :aria-valuemax="selectedTask.checklist.length"><span :style="{ width: `${selectedTask.checklist.filter((item) => item.completed).length / selectedTask.checklist.length * 100}%` }"></span></div>
          <div
            v-for="(item, index) in selectedTask.checklist"
            :key="item.publicId || `${index}:${item.title}`"
            class="clone-checklist-row"
            :class="{ completed: item.completed, 'drop-target': detailChecklistDropTarget === index }"
            :data-checklist-index="index"
            @dragover.prevent="detailChecklistDropTarget = index"
            @dragleave="leaveDetailChecklistRow($event, index)"
            @drop.prevent="dropDetailChecklist(index)"
            @dragend="detailChecklistDragIndex = null; detailChecklistDropTarget = null"
          >
            <button type="button" class="clone-checklist-grip" draggable="true" :aria-label="`拖动排序检查项 ${index + 1}，可用上下方向键移动`" tabindex="0" @dragstart="startDetailChecklistDrag(index, $event)" @keydown.up.prevent="moveDetailChecklistItem(index, -1)" @keydown.down.prevent="moveDetailChecklistItem(index, 1)"><GripVertical :size="14" /></button>
            <label class="clone-checklist-hit"><input type="checkbox" :checked="item.completed" :aria-label="`完成检查项${item.title || index + 1}`" @change="toggleChecklistItem(selectedTask, item)" /></label>
            <input v-if="detailChecklistEditingIndex === index" v-model="detailChecklistDraft" type="text" class="clone-detail-checklist-title-input" :aria-label="`编辑检查项 ${index + 1}`" @keydown.enter.prevent="saveDetailChecklistTitleAndNext(selectedTask, index)" @keydown.esc.prevent="cancelDetailChecklistEdit(item)" @blur="saveDetailChecklistTitle(selectedTask, index)" />
            <span v-else :class="{ completed: item.completed }" @click.stop.prevent="beginDetailChecklistEdit(item, index)">{{ item.title || '无标题' }}</span>
            <button type="button" class="clone-checklist-move" :aria-label="`上移检查项${item.title || index + 1}`" :disabled="index === 0" @click.stop="moveDetailChecklistItem(index, -1)"><ChevronUp :size="14" /></button>
            <button type="button" class="clone-checklist-move" :aria-label="`下移检查项${item.title || index + 1}`" :disabled="index === selectedTask.checklist.length - 1" @click.stop="moveDetailChecklistItem(index, 1)"><ChevronDown :size="14" /></button>
            <button type="button" class="clone-checklist-remind" :class="{ active: item.remindAt }" :aria-label="item.remindAt ? `检查项提醒 ${formatChecklistReminder(item.remindAt)}` : '设置检查项提醒'" :title="item.remindAt ? `提醒：${formatChecklistReminder(item.remindAt)}` : '设置提醒'" @click.stop="openChecklistReminder(item, index)"><Bell :size="14" /></button>
            <button type="button" class="clone-checklist-remove" :aria-label="`删除检查项${item.title || index + 1}`" @click.stop="removeDetailChecklistItem(selectedTask, index)"><Trash2 :size="14" /></button>
            <div v-if="checklistReminderIndex === index" class="clone-checklist-reminder-popover" @click.stop>
              <strong>提醒</strong>
              <div class="clone-checklist-reminder-quick"><button type="button" @click="setChecklistReminderOffset(0)">今天稍后</button><button type="button" @click="setChecklistReminderOffset(1)">明天 9:00</button></div>
              <label>时间<input v-model="checklistReminderDraft" type="datetime-local" aria-label="检查项提醒时间" /></label>
              <p v-if="item.remindAt" class="clone-muted">当前：{{ formatChecklistReminder(item.remindAt) }}</p>
              <div class="clone-popover-actions"><button type="button" @click="clearChecklistReminder(item, index)">清除</button><button type="button" class="clone-popover-save" :disabled="checklistReminderSaving" @click="saveChecklistReminder(item, index)">{{ checklistReminderSaving ? '保存中…' : '确定' }}</button></div>
            </div>
          </div>
          <form v-if="detailChecklistDraftOpen" class="clone-checklist-draft" @submit.prevent="submitDetailChecklistDraft">
            <span class="clone-checklist-grip is-placeholder" aria-hidden="true"><GripVertical :size="14" /></span>
            <input :ref="el => { detailChecklistDraftInput = el }" v-model="detailChecklistNewDraft" type="text" aria-label="新增检查项" placeholder="输入检查项，回车创建下一条" @keydown.esc.prevent="cancelDetailChecklistDraft" />
          </form>
          <button v-else type="button" class="clone-checklist-add" @click="startDetailChecklistDraft"><Plus :size="15" />添加检查项</button>
        </section>
        <div class="clone-detail-tags-row" v-if="selectedTask && selectedTask.tagIds?.length">
          <span v-for="tagId in selectedTask.tagIds" :key="tagId" class="clone-detail-tag" :style="taskTagStyle(tagId)">
            <button type="button" class="clone-detail-tag-name" :aria-label="`查看标签${tagName(tagId)}`" @click.stop="router.push(`/tasks/tag/${tagId}`)">{{ tagName(tagId) }}</button>
            <button type="button" class="clone-detail-tag-remove" :aria-label="`移除标签${tagName(tagId)}`" @click.stop="removeDetailTag(tagId)"><X :size="9" /></button>
          </span>
        </div>
        <section v-if="selectedTask && !isNoteSelected" class="clone-detail-subtasks" aria-label="子任务">
          <header><strong>子任务</strong><span>{{ detailSubtasks.length }}</span><button type="button" aria-label="添加子任务" title="添加子任务" @click="createSubtask(selectedTask)"><Plus :size="15" /></button></header>
          <article
            v-for="(child, childIndex) in detailSubtasks"
            :key="child.publicId"
            class="clone-detail-subtask-row"
            :class="{ completed: child.status === 'COMPLETED', 'drop-target': detailSubtaskDropTarget === childIndex }"
            draggable="true"
            @dragstart="startDetailSubtaskDrag(childIndex, $event)"
            @dragover.prevent="detailSubtaskDropTarget = childIndex"
            @drop.prevent="dropDetailSubtask(childIndex)"
            @dragend="detailSubtaskDragIndex = null; detailSubtaskDropTarget = null"
            @contextmenu.prevent="openContext(child, $event)"
          >
            <span class="clone-detail-subtask-grip" aria-hidden="true"><GripVertical :size="14" /></span>
            <button type="button" class="clone-detail-subtask-check" :aria-label="`${child.status === 'COMPLETED' ? '重新打开' : '完成'}${child.title}`" @click.stop="toggleComplete(child)"><Check v-if="child.status === 'COMPLETED'" :size="12" /></button>
            <input v-if="inlineSubtaskTitleId === child.publicId" v-model="inlineSubtaskTitleDraft" class="clone-detail-subtask-title-input" :aria-label="`编辑子任务 ${child.title}`" @keydown.enter.prevent="$event.target.blur()" @keydown.esc.prevent="cancelInlineSubtaskTitle" @blur="saveInlineSubtaskTitle(child)" />
            <button v-else type="button" class="clone-detail-subtask-title" :aria-label="`打开子任务${child.title}`" @click.stop="openDetail(child)" @dblclick.stop.prevent="beginInlineSubtaskTitleEdit(child)">{{ child.title || '无标题' }}</button>
            <span v-if="child.priority && child.priority !== 'NONE'" class="clone-detail-subtask-priority" :data-priority="child.priority" :title="`优先级${priorityLabel(child.priority)}`"><Flag :size="12" /></span>
            <button type="button" class="clone-detail-subtask-date" data-row-date-trigger :aria-label="`调整${child.title}日期`" @click.stop="openRowDateEditor(child, $event.currentTarget)">{{ child.dueAt ? taskDateLabel(child) : '日期' }}</button>
            <button type="button" class="clone-detail-subtask-more" :aria-label="`子任务更多操作：${child.title}`" @pointerdown.stop @click.stop="openContext(child, $event)"><Ellipsis :size="14" /></button>
          </article>
          <form v-if="detailSubtaskDraftOpen" class="clone-detail-subtask-draft" aria-label="添加子任务" @submit.prevent="saveDetailSubtask">
            <span class="clone-detail-subtask-check draft-check" aria-hidden="true"></span><input :ref="el => { detailSubtaskInput = el }" v-model="detailSubtaskDraft" aria-label="子任务名称" placeholder="输入内容或使用 / 快速插入" @keydown.esc.prevent="cancelDetailSubtask" />
            <button type="submit" :disabled="!detailSubtaskDraft.trim() || detailSubtaskSaving" aria-label="保存子任务"><Check :size="15" /></button>
          </form>
          <button v-else type="button" class="clone-detail-subtask-add" @click="createSubtask(selectedTask)"><Plus :size="16" />添加子任务</button>
        </section>
        <section v-if="detailFieldsOpen" class="clone-detail-secondary" aria-label="更多任务字段">
          <section class="clone-detail-properties" aria-label="任务属性编辑">
            <label>清单<TactileSelect v-model="detailFieldsDraft.listId" :options="detailFieldListOptions" size="sm" aria-label="清单" /></label>
            <label>父任务<TactileSelect v-model="detailFieldsDraft.parentId" :options="detailParentSelectOptions" size="sm" aria-label="父任务" /></label>
            <label>开始时间<input v-model="detailFieldsDraft.startAt" type="datetime-local" /></label>
            <label>持续分钟数<input v-model.number="detailFieldsDraft.durationMinutes" type="number" min="0" step="5" /></label>
            <label class="clone-inline-check"><input v-model="detailFieldsDraft.allDay" type="checkbox" />全天任务</label>
            <div class="clone-detail-property"><span>创建时间</span><strong>{{ formatCreatedAt(selectedTask.createdAt) }}</strong></div>
            <div class="clone-detail-field-actions"><button type="button" @click="detailFieldsOpen = false">取消</button><button type="button" class="clone-primary-button" :disabled="detailFieldsSaving" @click="saveDetailFields">{{ detailFieldsSaving ? '保存中…' : '保存字段' }}</button></div>
          </section>
        </section>
        <section v-if="detailSecondaryOpen" class="clone-detail-secondary" aria-label="任务附加信息">
        <section class="clone-collaboration-section">
          <header class="clone-section-heading">
            <h3>评论 <span>{{ comments.length }}</span></h3>
          </header>
          <p v-if="commentError" class="clone-error" role="alert">{{ commentError }}</p>
          <p v-if="!store.online && !commentError" class="clone-muted">离线时无法加载评论，联网后可发表评论</p>
          <article v-for="comment in comments" :key="comment.publicId" class="clone-comment">
            <header>
              <strong>{{ comment.authorName || "当前用户" }}</strong>
              <time>{{ formatDate(comment.createdAt) }}</time>
            </header>
            <TaskMarkdownPreview :value="comment.bodyMarkdown || ''" />
          </article>
          <p v-if="!comments.length && !commentError" class="clone-muted">暂无评论</p>
        </section>
        <section class="clone-collaboration-section" aria-label="附件">
          <span class="clone-detail-section-anchor" aria-hidden="true"></span>
          <header class="clone-section-heading">
            <h3>附件 <span>{{ attachments.length }}</span></h3>
          </header>
          <p v-if="attachmentError" class="clone-error" role="alert">{{ attachmentError }}</p>
          <p v-if="!store.online && !attachmentError" class="clone-muted">离线时无法加载附件，联网后可上传或下载</p>
          <p v-if="!attachments.length && !attachmentError" class="clone-muted">暂无附件</p>
          <ul v-else class="clone-attachment-list">
            <li v-for="file in attachments" :key="file.publicId">
              <Paperclip :size="14" />
              <span>{{ file.fileName }} <small>{{ formatBytes(file.sizeBytes) }}</small></span>
              <button type="button" :aria-label="`下载附件${file.fileName}`" @click="downloadAttachment(file)"><Download :size="14" /></button>
            </li>
          </ul>
        </section>
        <section class="clone-detail-properties" aria-label="任务属性">
          <button type="button" @click="openEdit(selectedTask)"><span>开始时间</span><strong>{{ selectedTask.startAt ? formatDate(selectedTask.startAt) : '未设置' }}</strong></button>
          <button type="button" @click="openEdit(selectedTask)"><span>持续时间</span><strong>{{ selectedTask.durationMinutes ? `${selectedTask.durationMinutes} 分钟` : '未设置' }}</strong></button>
          <button type="button" @click="openEdit(selectedTask)"><span>父任务</span><strong>{{ selectedTask.parentId ? taskName(selectedTask.parentId) : '无' }}</strong></button>
          <button type="button" @click="openEdit(selectedTask)"><span>全天</span><strong>{{ selectedTask.allDay ? '是' : '否' }}</strong></button>
          <div class="clone-detail-property"><span>创建时间</span><strong>{{ formatCreatedAt(selectedTask.createdAt) }}</strong></div>
        </section>
        <button type="button" class="clone-detail-edit-fields" :aria-expanded="detailFieldsOpen" @click="toggleDetailFields"><Pencil :size="14" />{{ detailFieldsOpen ? '收起更多字段' : '编辑更多字段' }}</button>
        </section>
      </div>
      <form v-if="commentComposerOpen && !editorOpen" class="clone-detail-comment-composer" aria-label="添加评论" @submit.prevent="addComment">
        <textarea v-model="commentDraft" rows="1" aria-label="添加评论" placeholder="添加评论" :disabled="!store.online" @keydown.enter.exact.prevent="addComment" />
        <button v-if="commentDraft.trim()" type="submit" :disabled="!store.online" aria-label="发表评论"><ArrowUp :size="16" /></button>
        <p v-if="commentError" class="clone-error" role="alert">{{ commentError }}</p>
      </form>
      <footer v-if="selectedTask && !editorOpen" class="clone-detail-footer" aria-label="详情工具">
          <button type="button" class="clone-detail-footer-list" aria-label="任务清单" :aria-expanded="detailListPickerOpen" @click.stop="toggleDetailListPicker"><ListTodo :size="17" /><span>{{ listName(selectedTask.listId) }}</span></button>
          <div v-if="detailListPickerOpen" class="clone-detail-list-picker" role="listbox" aria-label="移动到清单" @click.stop>
            <input v-model="detailListQuery" type="text" aria-label="搜索清单" placeholder="搜索" />
            <button v-for="list in detailListOptions" :key="list.publicId" type="button" role="option" :aria-selected="list.publicId === selectedTask.listId" @click="moveDetailTaskToList(list)"><span class="clone-detail-list-dot" :style="{ backgroundColor: list.color || 'transparent' }"></span>{{ list.name }}</button>
            <span v-if="!detailListOptions.length">没有匹配的清单</span>
          </div>
          <div class="clone-detail-footer-actions">
            <button type="button" aria-label="文本样式" :aria-pressed="detailRichToolbarOpen" @click="detailRichToolbarOpen = !detailRichToolbarOpen; if (detailRichToolbarOpen) commentComposerOpen = false"><AlignLeft :size="17" /></button>
            <button type="button" aria-label="打开评论" :aria-pressed="commentComposerOpen" @click="commentComposerOpen = !commentComposerOpen; if (commentComposerOpen) detailRichToolbarOpen = false; commentError = ''"><MessageCircle :size="17" /><small v-if="comments.length">{{ comments.length }}</small></button>
            <button type="button" aria-label="更多详情操作" aria-haspopup="menu" :aria-expanded="detailMoreOpen" @click.stop="detailMoreOpen = !detailMoreOpen; detailMoreSection = ''"><Ellipsis :size="17" /></button>
          </div>
          <div v-if="detailMoreOpen" class="clone-detail-more-menu" role="menu" aria-label="任务详情更多操作" @pointerdown.stop @click.stop>
            <button v-if="!isNoteSelected" role="menuitem" type="button" @click="detailMoreOpen = false; createSubtask(selectedTask)"><ListPlus :size="17" />添加子任务</button>
            <button v-if="!isNoteSelected" role="menuitem" type="button" @click="associateTaskParent"><ListTree :size="17" />关联主任务</button>
            <button role="menuitem" type="button" @click="pinDetailTask"><Pin :size="17" />置顶</button>
            <button v-if="!isNoteSelected" role="menuitem" type="button" @click="abandonDetailTask"><CircleX :size="17" />放弃</button>
            <button role="menuitem" type="button" :aria-expanded="detailMoreSection === 'move'" @click="detailMoreSection = detailMoreSection === 'move' ? '' : 'move'"><FolderInput :size="17" />移动到<ChevronRight :size="15" /></button>
            <div v-if="detailMoreSection === 'move'" class="clone-detail-more-submenu" role="group" aria-label="移动到清单">
              <button v-for="list in activeLists" :key="list.publicId" type="button" :disabled="list.publicId === selectedTask.listId" @click="moveDetailTaskFromMenu(list)">{{ list.name }}</button>
            </div>
            <button role="menuitem" type="button" :aria-expanded="detailMoreSection === 'tags'" @click="detailMoreSection = detailMoreSection === 'tags' ? '' : 'tags'"><Tag :size="17" />标签<ChevronRight :size="15" /></button>
            <div v-if="detailMoreSection === 'tags'" class="clone-detail-more-submenu" role="group" aria-label="任务标签">
              <label v-for="tag in sortedTags" :key="tag.publicId"><input type="checkbox" :checked="selectedTask.tagIds?.includes(tag.publicId)" @change="toggleDetailTaskTag(tag)" />{{ tag.name }}</label>
              <span v-if="!sortedTags.length">暂无标签</span>
            </div>
            <button role="menuitem" type="button" @click="chooseDetailAttachment"><Paperclip :size="17" />上传附件</button>
            <button v-if="!isNoteSelected" role="menuitem" type="button" :aria-expanded="detailMoreSection === 'focus'" @click="detailMoreSection = detailMoreSection === 'focus' ? '' : 'focus'"><CircleDot :size="17" />开始专注<ChevronRight :size="15" /></button>
            <div v-if="detailMoreSection === 'focus'" class="clone-detail-more-submenu" role="group" aria-label="专注方式">
              <button type="button" @click="startDetailFocus('POMODORO')">开始番茄专注</button>
              <button type="button" @click="startEstimatedFocus">预计番茄时长…</button>
              <button type="button" @click="startDetailFocus('COUNT_UP')">开始正计时</button>
            </div>
            <div class="clone-detail-more-separator" aria-hidden="true"></div>
            <button role="menuitem" type="button" @click="openActivityPanel"><SlidersHorizontal :size="17" />{{ isNoteSelected ? '笔记动态' : '任务动态' }}</button>
            <button v-if="!isNoteSelected" role="menuitem" type="button" @click="openTaskTemplateDialog"><FileText :size="17" />保存为模板</button>
            <button role="menuitem" type="button" @click="duplicateDetailTask"><CopyPlus :size="17" />创建副本</button>
            <button role="menuitem" type="button" @click="copyDetailTaskLink"><Link :size="17" />复制链接</button>
            <button v-if="!isNoteSelected" role="menuitem" type="button" @click="convertDetailTaskToNoteNow"><StickyNote :size="17" />转换为笔记</button>
            <button v-else role="menuitem" type="button" @click="convertDetailNoteToTask"><FileText :size="17" />转换为任务</button>
            <button role="menuitem" type="button" @click="openExportDialog"><Download :size="17" />导出<ChevronRight :size="15" /></button>
            <button role="menuitem" type="button" @click="printDetailTask"><Printer :size="17" />打印</button>
            <button role="menuitem" type="button" @click="openDetailTaskNote"><StickyNote :size="17" />打开便签</button>
            <button role="menuitem" type="button" class="danger" @click="deleteDetailTask"><Trash2 :size="17" />删除</button>
          </div>
          <input :ref="el => { detailAttachmentInput = el }" class="clone-detail-attachment-input" type="file" aria-label="选择任务附件" @change="uploadAttachment" />
      </footer>
      <section v-if="activityPanelOpen" class="clone-detail-activity-panel" role="dialog" :aria-label="isNoteTask(activityPanelTask) ? '笔记动态' : '任务动态'" @click.stop>
        <header>
          <strong>{{ isNoteTask(activityPanelTask) ? '笔记动态' : '任务动态' }}</strong>
          <button type="button" aria-label="关闭动态" @click="activityPanelOpen = false"><X :size="16" /></button>
        </header>
        <div class="clone-detail-activity-panel-body">
          <p v-if="activityLoading" class="clone-muted">加载中…</p>
          <p v-else-if="!activities.length" class="clone-muted">{{ store.online ? '暂无动态' : '离线时无法加载动态' }}</p>
          <ol v-else>
            <li v-for="item in activities" :key="item.publicId">
              <span class="clone-detail-activity-dot" aria-hidden="true"></span>
              <div>
                <p>{{ item.summary }}</p>
                <time>{{ formatListActivityTime(item.createdAt) }}</time>
              </div>
            </li>
          </ol>
        </div>
      </section>
</template>

<script setup>
import { inject } from "vue";
import TactileSelect from "../../ui/TactileSelect.vue";
import TaskDatePanel from "../TaskDatePanel.vue";
import TaskMarkdownPreview from "../TaskMarkdownPreview.vue";
import { defineAsyncComponent } from "vue";
const TaskMilkdownEditor = defineAsyncComponent(() => import("../TaskMilkdownEditor.vue"));
import {
  AlignLeft,
  ArrowLeft,
  ArrowUp,
  Bell,
  CalendarClock,
  Check,
  CheckSquare,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  CircleDot,
  CircleX,
  CopyPlus,
  Download,
  Ellipsis,
  FileText,
  Flag,
  FolderInput,
  GripVertical,
  Heading1,
  Heading2,
  Heading3,
  Link,
  List,
  ListOrdered,
  ListPlus,
  ListTodo,
  ListTree,
  MessageCircle,
  Minus,
  Paperclip,
  Pencil,
  Pin,
  Plus,
  Printer,
  Quote,
  Repeat2,
  SlidersHorizontal,
  StickyNote,
  Tag,
  Timer,
  Trash2,
  X,
} from "lucide-vue-next";
import { TASK_WORKSPACE_KEY } from "../../../composables/tasks/taskWorkspaceContext.js";

const {
  abandonDetailTask,
  activeLists,
  activities,
  activityLoading,
  activityPanelOpen,
  activityPanelTask,
  addChecklistItem,
  addComment,
  addDays,
  applyDetailDatePanel,
  associateTaskParent,
  attachmentError,
  attachmentProgress,
  attachments,
  attributePopoverStyle,
  beginDetailChecklistEdit,
  beginInlineSubtaskTitleEdit,
  beginInlineTitleEdit,
  cancelCommentEdit,
  cancelDetailChecklistDraft,
  cancelDetailChecklistEdit,
  cancelDetailSubtask,
  cancelInlineSubtaskTitle,
  cancelInlineTitleEdit,
  checklistDropTarget,
  checklistReminderDraft,
  checklistReminderIndex,
  checklistReminderSaving,
  chooseDetailAttachment,
  chooseDetailLinkTask,
  clearChecklistReminder,
  clearDetailDatePanel,
  closeDetail,
  commentComposerOpen,
  commentDraft,
  commentEditDraft,
  commentError,
  comments,
  convertDetailNoteToTask,
  convertDetailTaskToNoteNow,
  copyDetailTaskLink,
  createSubtask,
  datePopoverAnchor,
  datePopoverOpen,
  dateToolbarLabel,
  deleteDetailTask,
  deleteTask,
  detailAttachmentInput,
  detailBlockMenuOpen,
  detailChecklistDraft,
  detailChecklistDraftInput,
  detailChecklistDraftOpen,
  detailChecklistDragIndex,
  detailChecklistDropTarget,
  detailChecklistEditingIndex,
  detailChecklistNewDraft,
  detailDateMenu,
  detailDateOverdue,
  detailDatePopoverStyle,
  detailDescriptionEditor,
  detailFieldListOptions,
  detailFieldsDraft,
  detailFieldsOpen,
  detailFieldsSaving,
  detailLinkOptions,
  detailLinkPickerOpen,
  detailLinkQuery,
  detailListOptions,
  detailListPickerOpen,
  detailListQuery,
  detailMoreOpen,
  detailMoreSection,
  detailPanelAllDay,
  detailPanelAnchor,
  detailPanelDueAt,
  detailPanelReminder,
  detailPanelRrule,
  detailPanelStartAt,
  detailParentSelectOptions,
  detailRichToolbarOpen,
  detailSecondaryOpen,
  detailSubtaskDraft,
  detailSubtaskDraftOpen,
  detailSubtaskDragIndex,
  detailSubtaskDropTarget,
  detailSubtaskInput,
  detailSubtaskSaving,
  detailSubtasks,
  downloadAttachment,
  draft,
  dragChecklistItem,
  dropChecklistItem,
  dropDetailChecklist,
  dropDetailSubtask,
  duplicateDetailTask,
  editing,
  editingCommentId,
  editorOpen,
  formatBytes,
  formatChecklistReminder,
  formatCreatedAt,
  formatDate,
  formatListActivityTime,
  holdInlineDescriptionSync,
  inlineDescriptionDraft,
  inlineDescriptionError,
  inlineSubtaskTitleDraft,
  inlineSubtaskTitleId,
  inlineTitleDraft,
  inlineTitleEditing,
  insertDetailBlock,
  isMobileSidebar,
  isNoteListView,
  isNoteSelected,
  isNoteTask,
  leaveDetailChecklistRow,
  leaveEditChecklistRow,
  listName,
  moveChecklistItem,
  moveDetailChecklistItem,
  moveDetailTaskFromMenu,
  moveDetailTaskToList,
  openActivityPanel,
  openChecklistReminder,
  openContext,
  openDetail,
  openDetailTaskNote,
  openEdit,
  openExportDialog,
  openRowDateEditor,
  openTaskTemplateDialog,
  parentOptions,
  pendingAttachment,
  pinDetailTask,
  printDetailTask,
  priorityLabel,
  priorityOptions,
  priorityPopoverAnchor,
  priorityPopoverOpen,
  recurrenceLabel,
  recurrenceOptions,
  releaseInlineDescriptionSync,
  removeAttachment,
  removeChecklistItem,
  removeComment,
  removeDetailChecklistItem,
  removeDetailTag,
  repeatPopoverOpen,
  retryAttachment,
  router,
  saveChecklistReminder,
  saveComment,
  saveDetail,
  saveDetailChecklistTitle,
  saveDetailChecklistTitleAndNext,
  saveDetailFields,
  saveDetailSubtask,
  saveInlineSubtaskTitle,
  saveInlineTitle,
  scheduleInlineDescriptionSave,
  selectedTask,
  setChecklistReminderOffset,
  setTaskPriority,
  sortedTags,
  startCommentEdit,
  startDetailChecklistDraft,
  startDetailChecklistDrag,
  startDetailFocus,
  startDetailSubtaskDrag,
  startEstimatedFocus,
  store,
  submitDetailChecklistDraft,
  tagName,
  taskDateLabel,
  taskName,
  taskTagStyle,
  toLocal,
  toggleChecklistItem,
  toggleComplete,
  toggleDatePopover,
  toggleDescriptionChecklist,
  toggleDetailBlockMenu,
  toggleDetailFields,
  toggleDetailListPicker,
  toggleDetailTaskTag,
  togglePriorityPopover,
  uploadAttachment,
} = inject(TASK_WORKSPACE_KEY);
</script>
