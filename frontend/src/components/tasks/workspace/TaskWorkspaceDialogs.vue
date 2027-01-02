<template>
  <div>
    <div v-if="context.open" class="clone-context-menu clone-task-row-menu" :style="{ left: `${context.x}px`, top: `${context.y}px` }" role="menu" @pointerdown.stop @click.stop>
      <strong>{{ context.task?.title }}</strong>
      <button type="button" @click="openDetail(context.task); closeContext()"><Pencil :size="14" />打开详情</button>
      <button type="button" @click="toggleComplete(context.task); closeContext()"><CheckCircle2 :size="14" />{{ context.task?.status === "COMPLETED" ? "重新打开" : "标记完成" }}</button>
      <button v-if="context.task?.status === 'ABANDONED'" type="button" @click="restoreAbandoned(context.task); closeContext()"><RotateCcw :size="14" />恢复任务</button>
      <button v-else type="button" @click="store.abandon(context.task); closeContext()"><X :size="14" />放弃任务</button>
      <button type="button" @click="setContextDue(0)"><CalendarClock :size="14" />安排今天</button>
      <button type="button" @click="setContextDue(1)"><CalendarClock :size="14" />安排明天</button>
      <button type="button" @click="setContextDue(null)"><X :size="14" />清除日期</button>
      <button type="button" @click="contextSubmenu = contextSubmenu === 'priority' ? '' : 'priority'"><Flag :size="14" />设置优先级<ChevronDown :size="13" /></button>
      <div v-if="contextSubmenu === 'priority'" class="clone-context-submenu"><button v-for="option in priorityOptions" :key="option.value" type="button" @click="setContextPriority(option.value)">{{ option.label }}</button></div>
      <button type="button" @click="contextSubmenu = contextSubmenu === 'list' ? '' : 'list'"><ListTodo :size="14" />移至清单<ChevronDown :size="13" /></button>
      <div v-if="contextSubmenu === 'list'" class="clone-context-submenu"><button v-for="list in activeLists" :key="list.publicId" type="button" :disabled="list.publicId === context.task?.listId" @click="moveContextTask(list)">{{ list.name }}</button></div>
      <button type="button" @click="contextSubmenu = contextSubmenu === 'tags' ? '' : 'tags'"><Tag :size="14" />设置标签<ChevronDown :size="13" /></button>
      <div v-if="contextSubmenu === 'tags'" class="clone-context-submenu"><label v-for="tag in sortedTags" :key="tag.publicId"><input type="checkbox" :checked="context.task?.tagIds?.includes(tag.publicId)" @change="toggleContextTag(tag)" />{{ tag.name }}</label><span v-if="!sortedTags.length">暂无标签</span></div>
      <button type="button" @click="createSubtask(context.task, { openDetail: true }); closeContext()"><Plus :size="14" />添加子任务</button>
      <button type="button" @click="startContextFocus"><Timer :size="14" />开始专注</button>
      <button type="button" @click="copyContextTaskLink"><Copy :size="14" />复制任务链接</button>
      <button type="button" @click="contextActivityTask = context.task; closeContext(); openActivityPanel()"><SlidersHorizontal :size="14" />{{ isNoteTask(context.task) ? '笔记动态' : '任务动态' }}</button>
      <div class="clone-context-divider" aria-hidden="true"></div>
      <button type="button" @click="duplicateTask(context.task); closeContext()"><Copy :size="14" />创建副本</button>
      <button type="button" class="danger" @click="deleteTask(context.task); closeContext()"><Trash2 :size="14" />删除任务</button>
    </div>
    <HabitContextMenu
      :open="habitContext.open"
      :habit="habitContext.habit"
      :done="habitContext.habit ? habitDone(habitContext.habit) : false"
      :x="habitContext.x"
      :y="habitContext.y"
      @close="closeHabitContext"
      @open-detail="openHabitPane"
      @toggle-done="toggleHabitFromContext"
      @skip="skipHabitFromContext"
      @mark-missed="markHabitMissedFromContext"
      @open-log="openHabitLogForContext"
      @delete="deleteHabitFromContext"
    />
    <div v-if="organizationMenuOpen" class="clone-context-menu clone-organization-menu" role="menu" :style="{ left: `${organizationMenu.x}px`, top: `${organizationMenu.y}px` }" @pointerdown.stop @click.stop>
      <template v-if="organizationMenu.kind === 'system' && organizationMenu.item.key === 'inbox'"><button type="button" @click="editInboxFromSystemMenu"><Pencil :size="14" />编辑</button></template>
      <template v-else-if="organizationMenu.kind === 'system'"><button type="button" @click="togglePinnedObject('system', organizationMenu.item)"><Pin :size="14" />{{ isPinnedObject('system', organizationMenu.item) ? '取消置顶' : '置顶' }}</button><button type="button" @click="organizationMenu.submenu = organizationMenu.submenu === 'display' ? '' : 'display'"><Eye :size="14" />显示选项<ChevronDown :size="13" /></button><div v-if="organizationMenu.submenu === 'display'" class="clone-context-submenu"><button v-for="option in displayOptionsFor('system', organizationMenu.item)" :key="option.value" type="button" @click="setDisplayOption('system', organizationMenu.item, option.value)">{{ option.label }}<Check v-if="getDisplayOption('system', organizationMenu.item) === option.value" :size="14" /></button></div></template>
      <template v-else-if="organizationMenu.kind === 'list'">
        <button v-if="isInboxColorList(organizationMenu.item)" type="button" @click="editOrganization('list')"><Pencil :size="14" />编辑</button>
        <template v-else><button type="button" @click="editOrganization('list')"><Pencil :size="14" />编辑</button><button type="button" @click="togglePinnedObject('list', organizationMenu.item)"><Pin :size="14" />{{ isPinnedObject('list', organizationMenu.item) ? '取消置顶' : '置顶' }}</button><button type="button" @click="openListCopy"><Copy :size="14" />复制</button><button type="button" @click="shareOrganization('list')"><Copy :size="14" />共享</button><button type="button" @click="requestArchiveList"><Archive :size="14" />{{ organizationMenu.item.archived ? '取消归档' : '归档' }}</button><button type="button" class="danger" @click="requestDeleteOrganization('list')"><Trash2 :size="14" />删除</button></template>
      </template>
      <template v-else-if="organizationMenu.kind === 'tag'"><button type="button" @click="editOrganization('tag')"><Pencil :size="14" />编辑</button><button type="button" @click="togglePinnedObject('tag', organizationMenu.item)"><Pin :size="14" />{{ isPinnedObject('tag', organizationMenu.item) ? '取消置顶' : '置顶' }}</button><button type="button" @click="createChildTag"><Plus :size="14" />添加子标签</button><button type="button" @click="openTagMerge"><Merge :size="14" />合并标签到…</button><button type="button" class="danger" @click="deleteOrganization('tag')"><Trash2 :size="14" />删除</button></template>
      <template v-else-if="organizationMenu.kind === 'filter'"><button type="button" @click="editOrganization('filter')"><Pencil :size="14" />编辑</button><button type="button" @click="toggleFilterPinned"><Pin :size="14" />{{ isPinnedObject('filter', organizationMenu.item) ? '取消置顶' : '置顶' }}</button><button type="button" @click="duplicateFilter"><Copy :size="14" />复制</button><button type="button" class="danger" @click="deleteOrganization('filter')"><Trash2 :size="14" />删除</button></template>
      <template v-else><button type="button" @click="createList(organizationMenu.item.publicId)"><Plus :size="14" />添加清单</button><button type="button" @click="editListGroup"><Pencil :size="14" />编辑</button><button type="button" @click="togglePinnedObject('group', organizationMenu.item)"><Pin :size="14" />{{ organizationMenu.item.pinned ? '取消置顶' : '置顶' }}</button><button type="button" class="danger" @click="requestDissolveListGroup"><Ungroup :size="14" />解散</button></template>
    </div>
    <Dialog v-model:open="organizationDialogOpen" :title="organizationDialogTitle" :content-class="organizationDialog.kind === 'filter' ? 'task-filter-dialog' : organizationDialog.kind === 'list' && !isInboxColorEditor ? 'task-list-dialog' : ''">
      <form class="clone-organization-form" :class="{ 'clone-inbox-color-form': isInboxColorEditor, 'clone-list-form': organizationDialog.kind === 'list' && !isInboxColorEditor, 'clone-tag-form': organizationDialog.kind === 'tag', 'clone-filter-form': organizationDialog.kind === 'filter' }" @submit.prevent="saveOrganization">
        <div v-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-name-row">
          <button type="button" class="clone-list-icon-button" aria-label="选择清单图标" @click="openOrganizationIconPicker('list')"><TaskOrganizationIcon v-if="organizationDialog.icon" :value="organizationDialog.icon" :size="18" /><ListTodo v-else :size="16" /></button>
          <input v-model.trim="organizationDialog.name" aria-label="清单名称" placeholder="名称" required maxlength="120" autofocus />
        </div>
        <label v-else-if="!isInboxColorEditor && !['tag','filter','group'].includes(organizationDialog.kind)">名称<input v-model.trim="organizationDialog.name" required maxlength="120" autofocus /></label>
        <div v-if="isInboxColorEditor" class="clone-inbox-color-row"><span>颜色</span><TaskColorPicker v-model="organizationDialog.color" inline /></div>
        <div v-else-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-setting-row clone-list-color-row"><span>颜色</span><TaskColorPicker v-model="organizationDialog.color" inline /></div>
        <div v-if="organizationDialog.kind === 'tag'" class="clone-list-name-row clone-tag-name-row"><button type="button" class="clone-list-icon-button" aria-label="选择标签图标" @click="openOrganizationIconPicker('tag')"><TaskOrganizationIcon v-if="organizationDialog.icon" :value="organizationDialog.icon" :size="18" /><Tag v-else :size="18" /></button><input v-model.trim="organizationDialog.name" aria-label="标签名称" placeholder="名称" required maxlength="30" autofocus /></div>
        <div v-if="organizationDialog.kind === 'tag'" class="clone-list-setting-row clone-list-color-row"><span>颜色</span><TaskColorPicker v-model="organizationDialog.color" inline /></div>
        <div v-if="organizationDialog.kind === 'group' && !isInboxColorEditor" class="clone-list-name-row"><button type="button" class="clone-list-icon-button" aria-label="选择文件夹图标" @click="openOrganizationIconPicker('group')"><TaskOrganizationIcon v-if="organizationDialog.icon" :value="organizationDialog.icon" :size="18" /><Folder v-else :size="18" /></button><input v-model.trim="organizationDialog.name" aria-label="文件夹名称" placeholder="名称" required maxlength="100" /></div>
        <div v-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-setting-row"><span>视图</span><div class="clone-list-view-picker" role="group" aria-label="默认视图"><button v-for="view in listViewOptions" :key="view.value" type="button" :aria-pressed="organizationDialog.viewType === view.value" :aria-label="view.label" :title="view.label" @click="organizationDialog.viewType = view.value"><component :is="view.icon" :size="17" /><span>{{ view.label }}</span></button></div></div>
        <label v-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-setting-row"><span>文件夹</span><TactileSelect :model-value="organizationDialog.groupId" :options="listFolderOptions" aria-label="文件夹" @update:model-value="handleListFolderChange" /></label>
        <label v-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-setting-row"><span>类型</span><TactileSelect v-model="organizationDialog.objectType" :options="listObjectTypeOptions" aria-label="清单类型" /></label>
        <label v-if="organizationDialog.kind === 'list' && !isInboxColorEditor" class="clone-list-setting-row"><span>在智能清单中显示</span><TactileSelect v-model="organizationDialog.showInSmartLists" :options="listSmartViewOptions" aria-label="在智能清单中显示" /></label>
        <label v-if="organizationDialog.kind === 'tag'">父标签<TactileSelect v-model="organizationDialog.parentId" :options="tagParentOptions" aria-label="父标签" /></label>
        <template v-if="organizationDialog.kind === 'filter'">
          <template v-if="organizationDialog.filter.previewed">
            <section class="clone-filter-preview-screen" aria-label="筛选器预览结果">
              <strong>预览 · {{ filterPreview.length }} 项</strong>
              <section v-for="group in filterPreviewGroups" :key="group.key" class="clone-filter-preview-group">
                <strong><Folder v-if="group.isFolder" :size="13" /><ListTodo v-else :size="13" />{{ group.name }} <small>{{ group.items.length }}</small></strong>
                <div v-for="list in group.lists" :key="list.key" class="clone-filter-preview-list">
                  <strong v-if="group.isFolder"><ListTodo :size="12" />{{ list.name }} <small>{{ list.items.length }}</small></strong>
                  <span v-for="task in list.items" :key="task.publicId"><span class="clone-filter-preview-check" aria-hidden="true"></span>{{ task.title }}<small>{{ task.dueAt ? formatDate(task.dueAt) : '' }}</small></span>
                </div>
              </section>
              <span v-if="!filterPreview.length">当前没有匹配任务</span>
            </section>
          </template>
          <template v-else>
            <div class="clone-filter-name-row"><button type="button" class="clone-list-icon-button" aria-label="选择筛选器图标" @click="openOrganizationIconPicker('filter')"><TaskOrganizationIcon v-if="organizationDialog.icon" :value="organizationDialog.icon" :size="18" /><SlidersHorizontal v-else :size="18" /></button><input v-model.trim="organizationDialog.name" aria-label="筛选器名称" placeholder="名称" required maxlength="120" autofocus /><button v-if="organizationDialog.icon" type="button" class="clone-icon-clear" @click="organizationDialog.icon = ''">使用默认</button></div>
            <div class="clone-filter-mode" role="tablist" aria-label="筛选器模式"><button type="button" role="tab" :aria-selected="organizationDialog.filter.mode === 'BASIC'" @click="organizationDialog.filter.mode = 'BASIC'">普通</button><button type="button" role="tab" :aria-selected="organizationDialog.filter.mode === 'ADVANCED'" @click="organizationDialog.filter.mode = 'ADVANCED'">高级</button></div>
            <template v-if="organizationDialog.filter.mode === 'BASIC'">
              <div class="clone-filter-field"><span>清单</span><details class="clone-filter-select"><summary @click="closeOtherFilterSelect('list')">{{ filterListSummary }}<ChevronDown :size="14" /></summary><div class="clone-filter-select-menu" role="group" aria-label="清单范围" @click.stop><label><input type="checkbox" :checked="filterListAllSelected" @change="organizationDialog.filter.listIds = []" />所有清单</label><hr /><label v-for="group in sortedListGroups" :key="group.publicId"><input type="checkbox" :checked="groupListSelected(group.publicId)" @change="toggleFilterGroup(group.publicId, $event.target.checked)" />{{ group.name }}（文件夹）</label><label v-for="list in activeLists" :key="list.publicId" :class="{ 'is-child-list': list.groupId }"><input type="checkbox" :checked="filterListAllSelected || organizationDialog.filter.listIds.includes(list.publicId)" @change="toggleFilterList(list.publicId, $event.target.checked)" />{{ list.name }}</label></div></details></div>
              <div class="clone-filter-field"><span>标签</span><details class="clone-filter-select"><summary @click="closeOtherFilterSelect('tag')">{{ filterTagSummary }}<ChevronDown :size="14" /></summary><div class="clone-filter-select-menu" role="group" aria-label="标签范围" @click.stop><label><input type="radio" v-model="organizationDialog.filter.tagMode" value="ALL" @change="organizationDialog.filter.tagIds = []" />所有</label><hr /><label><input type="radio" v-model="organizationDialog.filter.tagMode" value="HAS_TAGS" @change="organizationDialog.filter.tagIds = []" />有标签</label><label><input type="radio" v-model="organizationDialog.filter.tagMode" value="NO_TAGS" @change="organizationDialog.filter.tagIds = []" />无标签</label><hr /><label v-for="tag in sortedTags" :key="tag.publicId" class="clone-filter-tag-option"><input type="checkbox" :checked="organizationDialog.filter.tagMode === 'SELECTED' && organizationDialog.filter.tagIds.includes(tag.publicId)" @change="toggleFilterTag(tag.publicId, $event.target.checked)" />{{ tag.name }}</label></div></details></div>
              <label class="clone-filter-field"><span>日期</span><TactileSelect v-model="organizationDialog.filter.dueRange" :options="filterDueRangeOptions" aria-label="日期" @change="setFilterDueRange" /></label>
              <div v-if="organizationDialog.filter.dueRange === 'CUSTOM'" class="clone-filter-date-range"><label><span><CalendarClock :size="14" />时间段</span><TactileSelect aria-label="开始日期" :model-value="organizationDialog.filter.dueStart" :options="filterStartDateOptions" size="sm" @update:model-value="setFilterDateEndpoint('start', $event)" /></label><label class="clone-filter-date-separator">~</label><label><TactileSelect aria-label="结束日期" :model-value="organizationDialog.filter.dueEnd" :options="filterEndDateOptions" size="sm" @update:model-value="setFilterDateEndpoint('end', $event)" /></label></div>
              <fieldset class="clone-filter-priorities"><legend>优先级</legend><label><input type="radio" name="filter-priority-all" :checked="organizationDialog.filter.priorities.length === 0" @change="organizationDialog.filter.priorities = []" />所有</label><label v-for="option in filterPriorityOptions" :key="option.value"><input v-model="organizationDialog.filter.priorities" type="checkbox" :value="option.value" />{{ option.label }}</label></fieldset>
              <label class="clone-filter-field"><span>内容包含</span><input v-model.trim="organizationDialog.filter.keyword" maxlength="200" placeholder="输入任务关键词" /></label>
              <fieldset class="clone-filter-task-types"><legend>任务类型</legend><label><input type="radio" name="filter-task-type-all" :checked="organizationDialog.filter.taskTypes.length === 0" @change="organizationDialog.filter.taskTypes = []" />所有</label><label><input v-model="organizationDialog.filter.taskTypes" type="checkbox" value="TASK" />任务</label><label><input v-model="organizationDialog.filter.taskTypes" type="checkbox" value="NOTE" />笔记</label></fieldset>
            </template>
            <TaskFilterRuleEditor v-if="organizationDialog.filter.mode === 'ADVANCED'" v-model="organizationDialog.filter.advanced" :lists="activeLists" :groups="sortedListGroups" :tags="sortedTags" />
          </template>
        </template>
        <footer :class="{ 'clone-inbox-color-actions': isInboxColorEditor, 'clone-filter-preview-actions': organizationDialog.kind === 'filter' && organizationDialog.filter.previewed }"><template v-if="isInboxColorEditor"><button type="submit" class="clone-primary-button">保存</button><button type="button" @click="organizationDialogOpen = false">取消</button></template><template v-else-if="organizationDialog.kind === 'filter' && organizationDialog.filter.previewed"><button type="button" @click="organizationDialog.filter.previewed = false">取消</button><button type="submit" class="clone-primary-button" :disabled="!filterDraftValid"><Save :size="14" />保存</button></template><template v-else-if="organizationDialog.kind === 'filter'"><button type="button" class="clone-filter-preview-button" :disabled="!filterDraftValid" @click="previewFilterDraft"><Eye :size="14" />预览</button><button type="button" @click="organizationDialogOpen = false">取消</button><button type="submit" class="clone-primary-button" :disabled="!filterDraftValid"><Save :size="14" />保存</button></template><template v-else><button type="button" @click="organizationDialogOpen = false">取消</button><button type="submit" class="clone-primary-button">保存</button></template></footer>
      </form>
    </Dialog>
    <Dialog v-model:open="folderDialogOpen" title="添加文件夹" content-class="task-folder-dialog">
      <form class="clone-folder-form" @submit.prevent="stageNewListGroup">
        <div class="clone-list-name-row"><button type="button" class="clone-list-icon-button" aria-label="选择文件夹图标" @click="openOrganizationIconPicker('new-group')"><TaskOrganizationIcon :value="organizationDialog.newGroupIcon" :size="18" /></button><input v-model.trim="organizationDialog.newGroupName" aria-label="文件夹名称" placeholder="名称" required maxlength="100" autofocus /></div>
        <footer><button type="button" @click="cancelNewListGroup">取消</button><button type="submit" class="clone-primary-button">保存</button></footer>
      </form>
    </Dialog>
    <Dialog v-model:open="organizationIconPickerOpen" title="选择图标" content-class="task-icon-dialog">
      <div class="clone-icon-picker"><input v-model.trim="organizationIconSearch" aria-label="搜索图标" placeholder="搜索中文名称或图标名" /><div class="clone-icon-categories" role="tablist" aria-label="图标分类"><button v-for="category in organizationIconCategories" :key="category.value" type="button" role="tab" :aria-selected="organizationIconCategory === category.value" @click="organizationIconCategory = category.value">{{ category.label }}</button></div><div class="clone-icon-grid" role="listbox" aria-label="可选图标"><button v-for="icon in filteredOrganizationIcons" :key="icon.value" type="button" role="option" :aria-selected="currentOrganizationIcon === icon.value" :aria-label="icon.label" :title="`${icon.label} · ${icon.value}`" @click="selectOrganizationIcon(icon.value)"><component :is="icon.component" v-if="icon.component" :size="19" :stroke-width="2" aria-hidden="true" /><span v-else>{{ icon.value }}</span></button><p v-if="!filteredOrganizationIcons.length" class="clone-icon-empty">没有匹配的图标</p></div><small class="clone-icon-count">{{ filteredOrganizationIcons.length }} 个可选图标</small></div>
    </Dialog>
    <Dialog v-model:open="trashClearOpen" title="清空垃圾桶"><div class="clone-confirmation"><p>将永久删除垃圾桶中的 {{ trashedTaskCount }} 项任务，且无法恢复。</p><footer><button type="button" :disabled="trashClearBusy" @click="trashClearOpen = false">取消</button><button type="button" class="clone-danger-button" :disabled="trashClearBusy || !trashedTaskCount" @click="clearTrashPermanently">{{ trashClearBusy ? '清除中…' : '永久清除' }}</button></footer></div></Dialog>
    <Dialog v-model:open="exportDialogOpen" title="导出" content-class="clone-export-dialog">
      <div class="clone-export-body">
        <div class="clone-export-tabs" role="tablist" aria-label="导出格式"><button type="button" role="tab" :aria-selected="exportFormat === 'markdown'" :class="{ active: exportFormat === 'markdown' }" @click="exportFormat = 'markdown'">Markdown</button><button type="button" role="tab" :aria-selected="exportFormat === 'text'" :class="{ active: exportFormat === 'text' }" @click="exportFormat = 'text'">纯文本</button></div>
        <pre class="clone-export-preview" aria-label="导出内容预览">{{ exportContent }}</pre>
        <footer><button type="button" @click="exportDialogOpen = false">取消</button><button type="button" @click="copyExportContent"><Copy :size="14" />复制</button><button type="button" class="clone-primary-button" @click="downloadExportContent"><Download :size="14" />下载</button></footer>
      </div>
    </Dialog>
    <Dialog v-model:open="taskTemplateDialogOpen" title="保存为模板">
      <form class="clone-template-form" @submit.prevent="saveTaskTemplateFromDialog">
        <p class="clone-muted">模板仅保存此任务的内容和标签。</p>
        <input v-model.trim="taskTemplateName" aria-label="模板名称" placeholder="模板名称" maxlength="120" />
        <footer><button type="button" @click="taskTemplateDialogOpen = false">取消</button><button type="submit" class="clone-primary-button" :disabled="!taskTemplateName">保存</button></footer>
      </form>
    </Dialog>
    <Dialog v-model:open="focusEstimateOpen" title="预计番茄时长">
      <form class="clone-template-form" @submit.prevent="confirmEstimatedFocus">
        <label class="clone-focus-estimate-field">时长（分钟）<input v-model.number="focusEstimateMinutes" type="number" min="1" max="180" aria-label="预计番茄时长（分钟）" /></label>
        <footer><button type="button" @click="focusEstimateOpen = false">取消</button><button type="submit" class="clone-primary-button">开始专注</button></footer>
      </form>
    </Dialog>
    <Dialog v-model:open="deleteTaskConfirmOpen" :title="deleteTaskTargets.length > 1 ? `删除 ${deleteTaskTargets.length} 项任务` : '删除任务'" content-class="clone-delete-task-dialog">
      <div class="clone-confirmation">
        <p v-if="deleteTaskTargets.length === 1">确定删除任务“{{ deleteTaskTargets[0].title }}”吗？</p>
        <p v-else>确定删除选中的 {{ deleteTaskTargets.length }} 项任务吗？删除后可在垃圾桶中恢复。</p>
        <footer><button type="button" :disabled="deleteTaskBusy" @click="cancelDeleteTasks">取消</button><button type="button" class="clone-danger-button" :disabled="deleteTaskBusy || !deleteTaskTargets.length" @click="confirmDeleteTasks">{{ deleteTaskBusy ? '删除中…' : '删除' }}</button></footer>
      </div>
    </Dialog>
    <Dialog v-model:open="listCopyOpen" title="复制清单"><form class="clone-organization-form" @submit.prevent="confirmListCopy"><fieldset><legend>复制任务</legend><label><input v-model="listCopy.mode" type="radio" value="OPEN_ONLY" />只复制未完成任务</label><label><input v-model="listCopy.mode" type="radio" value="ALL_PRESERVE" />复制全部任务，保留已完成状态</label><label><input v-model="listCopy.mode" type="radio" value="ALL_OPEN" />复制全部任务，并将任务设为未完成</label></fieldset><p class="clone-dialog-note">新清单将命名为“{{ listCopy.name }}”。</p><footer><button type="button" :disabled="listCopy.busy" @click="listCopyOpen = false">取消</button><button type="submit" class="clone-primary-button" :disabled="listCopy.busy">{{ listCopy.busy ? '复制中…' : '复制' }}</button></footer></form></Dialog>
    <Dialog v-model:open="organizationConfirmOpen" :title="organizationConfirmation.title"><template #title v-if="organizationConfirmation.action === 'delete-list'">删除清单“<TaskOrganizationIcon v-if="organizationConfirmation.item?.icon" class="clone-confirmation-title-icon" :value="organizationConfirmation.item.icon" :size="16" /><ListTodo v-else class="clone-confirmation-title-icon" :size="16" /> {{ organizationConfirmation.item?.name }}”？</template><div class="clone-confirmation"><p v-if="organizationConfirmation.action === 'dissolve-group'">解散后，文件夹（<TaskOrganizationIcon v-if="organizationConfirmation.item?.icon" class="clone-confirmation-title-icon" :value="organizationConfirmation.item.icon" :size="16" /><Folder v-else class="clone-confirmation-title-icon" :size="16" /> {{ organizationConfirmation.item?.name }}）中的清单将直接显示在侧边栏。</p><p v-else>{{ organizationConfirmation.message }}</p><footer><button type="button" :disabled="organizationConfirmation.busy" @click="organizationConfirmOpen = false">取消</button><button type="button" class="clone-danger-button" :disabled="organizationConfirmation.busy" @click="confirmOrganizationAction">{{ organizationConfirmation.busy ? '处理中…' : organizationConfirmation.confirmLabel }}</button></footer></div></Dialog>
    <Dialog v-model:open="tagMergeOpen" title="合并标签到…"><form class="clone-organization-form" @submit.prevent="confirmTagMerge"><p>你可以将标签“{{ tagMerge.source?.name }}”下的任务合并到另一个标签。合并后，标签“{{ tagMerge.source?.name }}”将被删除；其子标签会迁移至目标标签层级。</p><label>选择标签<TactileSelect v-model="tagMerge.targetId" :options="mergeTargetOptions" placeholder="选择标签" aria-label="选择标签" /></label><footer><button type="button" :disabled="tagMerge.busy" @click="tagMergeOpen = false">取消</button><button type="submit" class="clone-primary-button" :disabled="tagMerge.busy || !mergeTargets.length || !tagMerge.targetId">{{ tagMerge.busy ? '合并中…' : '确定' }}</button></footer></form></Dialog>
    <Dialog v-model:open="detailParentPickerOpen" :title="selectedIds.size ? '批量关联主任务' : '关联主任务'" content-class="clone-parent-picker-dialog">
      <div class="clone-parent-picker">
        <label class="clone-parent-picker-search"><Search :size="15" /><input v-model="detailParentQuery" type="search" placeholder="搜索任务" aria-label="搜索主任务" /></label>
        <button v-if="!selectedIds.size" type="button" class="clone-parent-picker-none" @click="setDetailParent(null)">无主任务</button>
        <div class="clone-parent-picker-list">
          <button v-for="candidate in parentPickerCandidates" :key="candidate.publicId" type="button" @click="setDetailParent(candidate)">
            <span>{{ candidate.title }}</span><small>{{ listName(candidate.listId) }}</small>
          </button>
          <p v-if="!parentPickerCandidates.length">没有可关联的任务</p>
        </div>
      </div>
    </Dialog>
    <HabitLogDialog
      :open="Boolean(habitLogTarget)"
      :habit="habitLogTarget?.habit || null"
      :date="habitLogTarget?.date || ''"
      :mood="habitLogTarget?.checkin?.mood || ''"
      :note="habitLogTarget?.checkin?.note || ''"
      :status="habitLogTarget?.checkin?.status || ''"
      @close="habitLogTarget = null"
      @save="saveHabitLog"
    />
  </div>
</template>

<script setup>
import { inject } from "vue";
import Dialog from "../../ui/Dialog.vue";
import HabitContextMenu from "../../habits/HabitContextMenu.vue";
import HabitLogDialog from "../../habits/HabitLogDialog.vue";
import TactileSelect from "../../ui/TactileSelect.vue";
import TaskColorPicker from "../../TaskColorPicker.vue";
import TaskFilterRuleEditor from "../TaskFilterRuleEditor.vue";
import TaskOrganizationIcon from "../TaskOrganizationIcon.vue";
import {
  Archive,
  CalendarClock,
  Check,
  CheckCircle2,
  ChevronDown,
  Copy,
  Download,
  Eye,
  Flag,
  Folder,
  ListTodo,
  Merge,
  Pencil,
  Pin,
  Plus,
  RotateCcw,
  Save,
  Search,
  SlidersHorizontal,
  Tag,
  Timer,
  Trash2,
  Ungroup,
  X,
} from "lucide-vue-next";
import { TASK_WORKSPACE_KEY } from "../../../composables/tasks/taskWorkspaceContext.js";

const {
  activeLists,
  cancelDeleteTasks,
  cancelNewListGroup,
  clearTrashPermanently,
  closeContext,
  closeHabitContext,
  closeOtherFilterSelect,
  confirmDeleteTasks,
  confirmEstimatedFocus,
  confirmListCopy,
  confirmOrganizationAction,
  confirmTagMerge,
  context,
  contextActivityTask,
  contextSubmenu,
  copyContextTaskLink,
  copyExportContent,
  createChildTag,
  createList,
  createSubtask,
  currentOrganizationIcon,
  deleteHabitFromContext,
  deleteOrganization,
  deleteTask,
  deleteTaskBusy,
  deleteTaskConfirmOpen,
  deleteTaskTargets,
  detailParentPickerOpen,
  detailParentQuery,
  displayOptionsFor,
  downloadExportContent,
  duplicateFilter,
  duplicateTask,
  editInboxFromSystemMenu,
  editListGroup,
  editOrganization,
  exportContent,
  exportDialogOpen,
  exportFormat,
  filterDraftValid,
  filterDueRangeOptions,
  filterEndDateOptions,
  filterListAllSelected,
  filterListSummary,
  filterPreview,
  filterPreviewGroups,
  filterPriorityOptions,
  filterStartDateOptions,
  filterTagSummary,
  filteredOrganizationIcons,
  focusEstimateMinutes,
  focusEstimateOpen,
  folderDialogOpen,
  formatDate,
  getDisplayOption,
  groupListSelected,
  habitContext,
  habitDone,
  habitLogTarget,
  handleListFolderChange,
  isInboxColorEditor,
  isInboxColorList,
  isNoteTask,
  isPinnedObject,
  listCopy,
  listCopyOpen,
  listFolderOptions,
  listName,
  listObjectTypeOptions,
  listSmartViewOptions,
  listViewOptions,
  markHabitMissedFromContext,
  mergeTargetOptions,
  mergeTargets,
  moveContextTask,
  openActivityPanel,
  openDetail,
  openHabitLogForContext,
  openHabitPane,
  openListCopy,
  openOrganizationIconPicker,
  openTagMerge,
  organizationConfirmOpen,
  organizationConfirmation,
  organizationDialog,
  organizationDialogOpen,
  organizationDialogTitle,
  organizationIconCategories,
  organizationIconCategory,
  organizationIconPickerOpen,
  organizationIconSearch,
  organizationMenu,
  organizationMenuOpen,
  parentPickerCandidates,
  previewFilterDraft,
  priorityOptions,
  requestArchiveList,
  requestDeleteOrganization,
  requestDissolveListGroup,
  restoreAbandoned,
  saveHabitLog,
  saveOrganization,
  saveTaskTemplateFromDialog,
  selectOrganizationIcon,
  selectedIds,
  setContextDue,
  setContextPriority,
  setDetailParent,
  setDisplayOption,
  setFilterDateEndpoint,
  setFilterDueRange,
  shareOrganization,
  skipHabitFromContext,
  sortedListGroups,
  sortedTags,
  stageNewListGroup,
  startContextFocus,
  store,
  tagMerge,
  tagMergeOpen,
  tagParentOptions,
  taskTemplateDialogOpen,
  taskTemplateName,
  toggleComplete,
  toggleContextTag,
  toggleFilterGroup,
  toggleFilterList,
  toggleFilterPinned,
  toggleFilterTag,
  toggleHabitFromContext,
  togglePinnedObject,
  trashClearBusy,
  trashClearOpen,
  trashedTaskCount,
} = inject(TASK_WORKSPACE_KEY);
</script>
