import { reactive, ref } from 'vue'
import {
  apiCreateTaskFilter,
  apiCreateTaskListGroup,
  apiDeleteTaskFilter,
  apiDeleteTaskTag,
  apiGetTaskSidebarPreferences,
  apiListTaskFilters,
  apiMergeTaskTag,
  apiUpdateTaskFilter,
  apiUpdateTaskListGroup,
  apiUpdateTaskSidebarPreferences,
  apiUpdateTaskTag
} from '../../../packages/api-client/src/index.js'
import { copyText } from '../../utils/clipboard.js'
import { message } from '../../services/message.js'
import { advancedFilterConditionsFromRules, buildAdvancedFilterRules } from '../../views/taskAdvancedFilter.js'
import { serializeFilterRules } from '../../views/taskFilterRules.js'
import { getListDropPlacement, moveItem, reorderListDrop } from '../../views/taskSidebar.js'
import { mergeSidebarPreferenceChanges } from '../../views/taskSidebarPreferences.js'
import { dateKey, matchesFilterDraft as matchFilterDraft } from './taskWorkspaceUtils.js'

export function useTaskSidebarOrganization({
  store,
  route,
  router,
  filters,
  sections,
  sectionDisplayModes,
  sectionDisplayMenu,
  activeLists,
  sidebarLists,
  sortedListGroups,
  listCopy,
  listCopyOpen,
  tagMerge,
  tagMergeOpen,
  mergeTargets,
  folderDialogOpen,
  filterPreview,
  filterListAllSelected,
  filterDateOptions,
  tagOpenCount,
  itemCount,
  persistListGroupState,
  api = {
    apiCreateTaskFilter,
    apiCreateTaskListGroup,
    apiDeleteTaskFilter,
    apiDeleteTaskTag,
    apiGetTaskSidebarPreferences,
    apiListTaskFilters,
    apiMergeTaskTag,
    apiUpdateTaskFilter,
    apiUpdateTaskListGroup,
    apiUpdateTaskSidebarPreferences,
    apiUpdateTaskTag
  }
}) {
  const organizationDrag = ref(null)
  const organizationDropTarget = ref('')
  const organizationDropPlacement = ref('')
  const organizationMenuOpen = ref(false)
  const organizationDialogOpen = ref(false)
  const organizationMenu = reactive({ open: false, kind: '', item: null, x: 0, y: 0 })
  const organizationDialog = reactive({
    open: false,
    kind: '',
    item: null,
    name: '',
    color: '#2563eb',
    icon: '',
    parentId: '',
    groupId: '',
    newGroupName: '',
    newGroupIcon: '📁',
    newGroupColor: '#64748b',
    groupListIds: [],
    viewType: 'LIST',
    objectType: 'TASK',
    showInSmartLists: true,
    pinned: false,
    filter: {}
  })
  const organizationIconPickerOpen = ref(false)
  const organizationIconTarget = ref('list')
  const organizationIconSearch = ref('')
  const organizationIconCategory = ref('all')
  const sidebarObjectPrefs = reactive({
    pinnedSystem: [],
    hiddenSystem: [],
    conditionalSystem: [],
    pinnedLists: [],
    hiddenLists: [],
    pinnedTags: [],
    hiddenTags: [],
    pinnedFilters: [],
    hiddenFilters: [],
    displayModes: {}
  })
  const sidebarPrefsRevision = ref(0)
  let sidebarPrefsSave = Promise.resolve()
  let sidebarPrefsSaveTimer
  let sidebarPrefsScope = ''
  let sidebarPrefsLoading = false
  let sidebarPrefsPendingSave = false
  let sidebarPrefsMutationVersion = 0
  let organizationDropMarkerElement = null

  const organizationConfirmOpen = ref(false)
  const organizationConfirmation = reactive({
    action: '',
    item: null,
    title: '',
    message: '',
    confirmLabel: '确认',
    busy: false
  })

  function previewListItems(groupId) {
    return sidebarLists.value
      .filter(item => (item.groupId || '') === (groupId || '') && !isHiddenObject('list', item) && !isPinnedObject('list', item))
      .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0))
  }

  function listsInGroup(groupId) {
    return previewListItems(groupId)
  }

  function persistSidebarSections() {
    try { localStorage.setItem(`task_sidebar_sections:${store.accountScope || 'anonymous'}`, JSON.stringify(sections)) } catch {}
    sidebarPrefsMutationVersion += 1
    scheduleSidebarPreferencesSave()
  }

  function loadSidebarSections() {
    try { Object.assign(sections, JSON.parse(localStorage.getItem(`task_sidebar_sections:${store.accountScope || 'anonymous'}`) || '{}')) } catch {}
  }

  function loadSectionDisplayModes() {
    try {
      Object.assign(sectionDisplayModes, { filters: 'SHOW', tags: 'SHOW' }, JSON.parse(localStorage.getItem(`task_sidebar_section_display:${store.accountScope || 'anonymous'}`) || '{}'))
    } catch {
      Object.assign(sectionDisplayModes, { filters: 'SHOW', tags: 'SHOW' })
    }
  }

  function sectionDisplayOptions(section) {
    if (section === 'tags') return [
      { value: 'WHEN_HAS_CONTENT', label: '显示（非空标签）' },
      { value: 'SHOW', label: '显示' },
      { value: 'HIDE', label: '隐藏' }
    ]
    return [{ value: 'SHOW', label: '显示' }, { value: 'HIDE', label: '隐藏' }]
  }

  function isSectionDisplayed(section) {
    const mode = sectionDisplayModes[section]
    if (mode === 'HIDE') return false
    if (mode === 'WHEN_HAS_CONTENT') return store.tags.some(tag => tagOpenCount(tag.publicId) > 0)
    return true
  }

  function toggleSectionDisplayMenu(section) {
    sectionDisplayMenu.value = sectionDisplayMenu.value === section ? '' : section
  }

  function setSectionDisplayMode(section, mode) {
    if (!sectionDisplayOptions(section).some(option => option.value === mode)) return
    sectionDisplayModes[section] = mode
    try { localStorage.setItem(`task_sidebar_section_display:${store.accountScope || 'anonymous'}`, JSON.stringify(sectionDisplayModes)) } catch {}
    sectionDisplayMenu.value = ''
  }

  function sidebarObjectPrefsKey() {
    return `task_sidebar_objects:${store.accountScope || 'anonymous'}`
  }

  function persistSidebarObjectPrefs() {
    try { localStorage.setItem(sidebarObjectPrefsKey(), JSON.stringify(sidebarObjectPrefs)) } catch {}
    sidebarPrefsMutationVersion += 1
    scheduleSidebarPreferencesSave()
  }

  function loadSidebarObjectPrefs() {
    const empty = { pinnedSystem: [], hiddenSystem: [], conditionalSystem: [], pinnedLists: [], hiddenLists: [], pinnedTags: [], hiddenTags: [], pinnedFilters: [], hiddenFilters: [], displayModes: {} }
    try { Object.assign(sidebarObjectPrefs, empty, JSON.parse(localStorage.getItem(sidebarObjectPrefsKey()) || '{}')) }
    catch { Object.assign(sidebarObjectPrefs, empty) }
  }

  function sidebarPreferencesPayload() {
    const collapsedSections = Object.fromEntries(Object.entries(sections).map(([key, expanded]) => [key, !expanded]))
    return {
      hiddenSystemViews: [...sidebarObjectPrefs.hiddenSystem],
      pinnedSystemViews: [...sidebarObjectPrefs.pinnedSystem],
      conditionalSystemViews: [...sidebarObjectPrefs.conditionalSystem],
      hiddenListIds: [...sidebarObjectPrefs.hiddenLists],
      pinnedListIds: [...sidebarObjectPrefs.pinnedLists],
      hiddenTagIds: [...sidebarObjectPrefs.hiddenTags],
      pinnedTagIds: [...sidebarObjectPrefs.pinnedTags],
      hiddenFilterIds: [...sidebarObjectPrefs.hiddenFilters],
      pinnedFilterIds: [...sidebarObjectPrefs.pinnedFilters],
      collapsedSections
    }
  }

  function persistLocalSidebarPreferences() {
    try { localStorage.setItem(sidebarObjectPrefsKey(), JSON.stringify(sidebarObjectPrefs)) } catch {}
    try { localStorage.setItem(`task_sidebar_sections:${store.accountScope || 'anonymous'}`, JSON.stringify(sections)) } catch {}
    persistListGroupState()
  }

  function applySidebarPreferences(preferences) {
    sidebarPrefsRevision.value = Number(preferences?.revision || 0)
    Object.assign(sidebarObjectPrefs, {
      hiddenSystem: preferences?.hiddenSystemViews || [],
      pinnedSystem: preferences?.pinnedSystemViews || [],
      conditionalSystem: preferences?.conditionalSystemViews || [],
      hiddenLists: preferences?.hiddenListIds || [],
      pinnedLists: preferences?.pinnedListIds || [],
      hiddenTags: preferences?.hiddenTagIds || [],
      pinnedTags: preferences?.pinnedTagIds || [],
      hiddenFilters: preferences?.hiddenFilterIds || [],
      pinnedFilters: preferences?.pinnedFilterIds || [],
      displayModes: {}
    })
    for (const [key, collapsed] of Object.entries(preferences?.collapsedSections || {})) {
      if (key in sections) sections[key] = !collapsed
    }
    sidebarPrefsScope = store.accountScope
    persistLocalSidebarPreferences()
  }

  function scheduleSidebarPreferencesSave() {
    if (!store.accountScope || !store.online) return
    if (sidebarPrefsLoading || sidebarPrefsScope !== store.accountScope) {
      sidebarPrefsPendingSave = true
      return
    }
    sidebarPrefsPendingSave = false
    clearTimeout(sidebarPrefsSaveTimer)
    sidebarPrefsSaveTimer = setTimeout(() => {
      const expectedScope = store.accountScope
      sidebarPrefsSave = sidebarPrefsSave.catch(() => {}).then(async () => {
        if (expectedScope !== store.accountScope) return
        const payload = sidebarPreferencesPayload()
        try {
          const saved = await api.apiUpdateTaskSidebarPreferences(payload, sidebarPrefsRevision.value)
          if (expectedScope === store.accountScope) applySidebarPreferences(saved)
        } catch (error) {
          if (error?.response?.status === 409 || error?.response?.status === 412) {
            try {
              const latest = await api.apiGetTaskSidebarPreferences()
              if (expectedScope !== store.accountScope) return
              sidebarPrefsRevision.value = Number(latest?.revision || 0)
              const saved = await api.apiUpdateTaskSidebarPreferences(payload, sidebarPrefsRevision.value)
              if (expectedScope === store.accountScope) applySidebarPreferences(saved)
              return
            } catch (retryError) { error = retryError }
          }
          if (expectedScope === store.accountScope) store.error = error?.response?.data?.detail || error?.message || '侧栏偏好同步失败，当前设备设置仍保留'
        }
      })
    }, 180)
  }

  async function loadSidebarPreferences(filtersReady = Promise.resolve()) {
    const scope = store.accountScope
    sidebarPrefsScope = scope
    if (!scope || !store.online) return loadSidebarObjectPrefs()
    const mutationVersion = sidebarPrefsMutationVersion
    const localSnapshot = sidebarPreferencesPayload()
    sidebarPrefsLoading = true
    try {
      const saved = await api.apiGetTaskSidebarPreferences()
      if (scope !== store.accountScope) return
      const serverHasPreferences = [saved?.hiddenSystemViews, saved?.pinnedSystemViews, saved?.conditionalSystemViews, saved?.hiddenListIds, saved?.pinnedListIds,
        saved?.hiddenTagIds, saved?.pinnedTagIds, saved?.hiddenFilterIds, saved?.pinnedFilterIds].some(values => values?.length)
        || Object.keys(saved?.collapsedSections || {}).length > 0
      if (!serverHasPreferences && Number(saved?.revision) <= 1) {
        await filtersReady
        if (scope !== store.accountScope) return
        const legacy = sidebarPreferencesPayload()
        legacy.pinnedFilterIds = [...new Set([...legacy.pinnedFilterIds, ...filters.value.filter(item => item.pinned).map(item => item.publicId)])]
        const migrated = await api.apiUpdateTaskSidebarPreferences(legacy, Number(saved?.revision || 0))
        if (scope === store.accountScope) {
          applySidebarPreferences(migrated)
          sidebarPrefsPendingSave = false
        }
        return
      }
      const changedDuringLoad = mutationVersion !== sidebarPrefsMutationVersion
      const preferences = changedDuringLoad
        ? mergeSidebarPreferenceChanges(saved, localSnapshot, sidebarPreferencesPayload())
        : saved
      applySidebarPreferences(preferences)
      if (changedDuringLoad || sidebarPrefsPendingSave) scheduleSidebarPreferencesSave()
    } catch (error) {
      loadSidebarObjectPrefs()
      loadSidebarSections()
      store.error = error?.response?.data?.detail || error?.message || '侧栏偏好读取失败，使用当前设备缓存'
    } finally {
      if (scope === store.accountScope) {
        sidebarPrefsLoading = false
        if (sidebarPrefsPendingSave && sidebarPrefsScope === scope) scheduleSidebarPreferencesSave()
      }
    }
  }

  function objectPreferenceKey(kind, pinned = false) {
    return ({ system: pinned ? 'pinnedSystem' : 'hiddenSystem', list: pinned ? 'pinnedLists' : 'hiddenLists', tag: pinned ? 'pinnedTags' : 'hiddenTags', filter: 'hiddenFilters' })[kind]
  }

  function objectIdentity(kind, item) { return kind === 'system' ? item.key : item.publicId }
  function displayOptionKey(kind, item) { return `${kind}:${objectIdentity(kind, item)}` }

  function displayOptionsFor(kind, item) {
    const options = [{ value: 'SHOW', label: '显示' }, { value: 'HIDE', label: '隐藏' }]
    if (kind === 'system' && item?.key === 'abandoned') options.push({ value: 'WHEN_HAS_CONTENT', label: '有内容时显示' })
    else if (kind === 'system' && !['summary', 'completed', 'trash'].includes(item?.key)) options.push({ value: 'WHEN_HAS_CONTENT', label: '有内容时显示' })
    return options
  }

  function getDisplayOption(kind, item) {
    if (kind === 'system' && sidebarObjectPrefs.conditionalSystem.includes(item?.key)) return 'WHEN_HAS_CONTENT'
    if (isHiddenObject(kind, item)) return 'HIDE'
    return 'SHOW'
  }

  function setDisplayOption(kind, item, mode) {
    const value = displayOptionsFor(kind, item).some(option => option.value === mode) ? mode : 'SHOW'
    const id = objectIdentity(kind, item)
    const hiddenKey = objectPreferenceKey(kind, false)
    const pinnedKey = objectPreferenceKey(kind, true)
    if (kind === 'system') sidebarObjectPrefs.conditionalSystem = value === 'WHEN_HAS_CONTENT'
      ? [...new Set([...sidebarObjectPrefs.conditionalSystem, id])]
      : sidebarObjectPrefs.conditionalSystem.filter(key => key !== id)
    sidebarObjectPrefs[hiddenKey] = value === 'HIDE' ? [...new Set([...sidebarObjectPrefs[hiddenKey], id])] : sidebarObjectPrefs[hiddenKey].filter(key => key !== id)
    if (pinnedKey && value !== 'SHOW') sidebarObjectPrefs[pinnedKey] = sidebarObjectPrefs[pinnedKey].filter(key => key !== id)
    persistSidebarObjectPrefs()
    organizationMenuOpen.value = false
  }

  function isPinnedObject(kind, item) {
    if (!item) return false
    if (kind === 'filter') return Boolean(sidebarObjectPrefs.pinnedFilters.includes(item.publicId))
    if (kind === 'group') return Boolean(item.pinned)
    const key = objectPreferenceKey(kind, true)
    return Boolean(key && sidebarObjectPrefs[key].includes(objectIdentity(kind, item)))
  }

  function isHiddenObject(kind, item) {
    if (!item) return false
    const key = objectPreferenceKey(kind, false)
    if (key && sidebarObjectPrefs[key].includes(objectIdentity(kind, item))) return true
    if (kind === 'system' && sidebarObjectPrefs.conditionalSystem.includes(item.key)) return Number(itemCount(item.key)) <= 0
    return false
  }

  function setObjectVisibility(kind, item, visible) {
    const key = objectPreferenceKey(kind, false)
    const id = objectIdentity(kind, item)
    sidebarObjectPrefs[key] = visible ? sidebarObjectPrefs[key].filter(value => value !== id) : [...new Set([...sidebarObjectPrefs[key], id])]
    if (kind === 'system') sidebarObjectPrefs.conditionalSystem = sidebarObjectPrefs.conditionalSystem.filter(value => value !== id)
    sidebarObjectPrefs.displayModes[displayOptionKey(kind, item)] = visible ? 'SHOW' : 'HIDE'
    persistSidebarObjectPrefs()
  }

  function toggleHiddenObject(kind, item) {
    setObjectVisibility(kind, item, isHiddenObject(kind, item))
    organizationMenuOpen.value = false
  }

  async function updateFilterPinned(item, pinned) {
    sidebarObjectPrefs.pinnedFilters = pinned ? [...new Set([...sidebarObjectPrefs.pinnedFilters, item.publicId])] : sidebarObjectPrefs.pinnedFilters.filter(value => value !== item.publicId)
    persistSidebarObjectPrefs()
  }

  function setFilterPinned(item, pinned) {
    organizationMenuOpen.value = false
    return updateFilterPinned(item, pinned)
  }

  function togglePinnedObject(kind, item) {
    if (kind === 'group') {
      store.updateListGroup(item, { name: item.name, color: item.color, icon: item.icon, sortOrder: item.sortOrder, pinned: !item.pinned }).catch(error => { store.error = error?.response?.data?.detail || error?.message || '更新分组置顶失败' })
      organizationMenuOpen.value = false
      return
    }
    if (kind === 'filter') return updateFilterPinned(item, !isPinnedObject(kind, item))
    const key = objectPreferenceKey(kind, true)
    const id = objectIdentity(kind, item)
    if (!key) return
    const pinned = !isPinnedObject(kind, item)
    sidebarObjectPrefs[key] = pinned ? [...sidebarObjectPrefs[key], id] : sidebarObjectPrefs[key].filter(value => value !== id)
    if (isHiddenObject(kind, item)) sidebarObjectPrefs[objectPreferenceKey(kind, false)] = sidebarObjectPrefs[objectPreferenceKey(kind, false)].filter(value => value !== id)
    persistSidebarObjectPrefs()
    organizationMenuOpen.value = false
  }

  function openOrganizationDialog(kind, item = null, overrides = {}) {
    const defaults = { list: { color: '#2563eb', icon: '', groupId: '' }, tag: { color: '#2f746f', parentId: '' }, filter: {}, group: { color: '#64748b', icon: '📁' } }[kind] || {}
    const filter = kind === 'filter' ? { mode: item?.mode || 'BASIC', listIds: [...(item?.listIds || [])], tagIds: [...(item?.tagIds || [])], tagMode: item?.tagMode || (item?.tagIds?.length ? 'SELECTED' : 'ALL'), taskTypes: [...(item?.taskTypes || [])], priorities: [...(item?.priorities || [])], status: item?.status || 'OPEN', dueRange: item?.dueRange || 'ANY', dueStart: item?.dueStart || '', dueEnd: item?.dueEnd || '', keyword: item?.keyword || '', includeSubtasks: item?.includeSubtasks !== false, matchAllTags: Boolean(item?.matchAllTags), pinned: isPinnedObject('filter', item), rules: item?.rules || null, advanced: advancedFilterConditionsFromRules(item?.rules), previewed: false, ...(overrides.filter || {}) } : {}
    Object.assign(organizationDialog, { open: true, kind, item, name: item?.name || overrides.name || '', color: item?.color || defaults.color || '#2563eb', icon: item?.icon || defaults.icon || '', parentId: item?.parentId || overrides.parentId || defaults.parentId || '', groupId: item?.groupId || overrides.groupId || '', newGroupName: '', newGroupIcon: '📁', newGroupColor: '#64748b', groupListIds: [...(overrides.groupListIds || [])], viewType: item?.viewType || 'LIST', objectType: item?.objectType || 'TASK', showInSmartLists: item?.showInSmartLists !== false, pinned: Boolean(item?.pinned), filter })
    filterPreview.value = []
    organizationDialogOpen.value = true
    organizationMenuOpen.value = false
  }

  async function createList(groupId = '') { openOrganizationDialog('list', null, { groupId }) }
  async function createTag() { openOrganizationDialog('tag') }

  function handleListFolderChange(value) {
    if (value === '__CREATE_GROUP__') {
      organizationDialog.newGroupName = ''
      organizationDialog.newGroupIcon = '📁'
      folderDialogOpen.value = true
      return
    }
    organizationDialog.groupId = value
  }

  function stageNewListGroup() {
    if (!organizationDialog.newGroupName.trim()) return
    organizationDialog.groupId = '__CREATE_GROUP__'
    folderDialogOpen.value = false
  }

  function cancelNewListGroup() { folderDialogOpen.value = false }

  function openOrganizationIconPicker(target) {
    organizationIconTarget.value = target
    organizationIconSearch.value = ''
    organizationIconCategory.value = 'all'
    organizationIconPickerOpen.value = true
  }

  function selectOrganizationIcon(icon) {
    if (organizationIconTarget.value === 'new-group') organizationDialog.newGroupIcon = icon
    else organizationDialog.icon = icon
    organizationIconPickerOpen.value = false
  }

  function openOrganizationMenu(kind, item, event) {
    const width = 210
    const height = 230
    Object.assign(organizationMenu, { open: true, kind, item, x: Math.max(8, Math.min(event.clientX, window.innerWidth - width - 8)), y: Math.max(8, Math.min(event.clientY, window.innerHeight - height - 8)) })
    organizationMenuOpen.value = true
  }

  function isInboxColorList(item) { return item?.systemKey === 'INBOX' }

  function editInboxFromSystemMenu() {
    const inbox = store.lists.find(item => item.systemKey === 'INBOX')
    organizationMenuOpen.value = false
    if (inbox) openOrganizationDialog('list', inbox)
  }

  function editOrganization(kind) { openOrganizationDialog(kind, organizationMenu.item) }

  function organizationPath(kind, item) {
    if (kind === 'system') return item.to
    if (kind === 'list') return item.systemKey === 'INBOX' ? '/tasks/inbox' : `/tasks/list/${item.publicId}`
    if (kind === 'tag') return `/tasks/tag/${item.publicId}`
    if (kind === 'filter') return `/tasks/filter/${item.publicId}`
    return `/tasks/group/${item.publicId}`
  }

  async function shareOrganization(kind) {
    const url = new URL(organizationPath(kind, organizationMenu.item), window.location.origin).href
    organizationMenuOpen.value = false
    try { await copyText(url); message.success('清单链接已复制') }
    catch { window.prompt('复制清单链接', url) }
  }

  function editListGroup() { openOrganizationDialog('group', organizationMenu.item); organizationMenuOpen.value = false }
  function createChildTag() { const tag = organizationMenu.item; openOrganizationDialog('tag', null, { parentId: tag.publicId }) }
  function createFilter() { openOrganizationDialog('filter') }

  function openListCopy() {
    const source = organizationMenu.item
    Object.assign(listCopy, { source, name: `${source.name} 副本`, mode: 'ALL_PRESERVE', busy: false })
    organizationMenuOpen.value = false
    listCopyOpen.value = true
  }

  async function confirmListCopy() {
    if (!listCopy.source || listCopy.busy) return
    listCopy.busy = true
    try {
      const source = listCopy.source
      const copiedList = await store.createList({ name: listCopy.name.trim(), color: source.color || '', icon: source.icon || '', archived: false, sortOrder: store.lists.reduce((max, list) => Math.max(max, Number(list.sortOrder) || 0), 0) + 1024, groupId: source.groupId || '' })
      const newListId = copiedList?.publicId || copiedList?.id
      if (!newListId) throw new Error('新清单已创建，但无法取得其标识')
      let copiedCount = 0
      if (listCopy.mode !== 'NONE') {
        const pending = store.tasks.filter(item => !item.deleted && item.listId === source.publicId && (listCopy.mode !== 'OPEN_ONLY' || item.status !== 'COMPLETED'))
        const mapped = new Map()
        while (pending.length) {
          const index = pending.findIndex(item => !item.parentId || mapped.has(item.parentId))
          if (index < 0) throw new Error('任务父子关系不完整，清单已创建但任务复制未完成')
          const item = pending.splice(index, 1)[0]
          const created = await store.create({
            listId: newListId,
            parentId: item.parentId ? mapped.get(item.parentId) : null,
            title: item.title,
            description: item.description || '',
            priority: item.priority || 'NONE',
            startAt: item.startAt,
            dueAt: item.dueAt,
            allDay: item.allDay,
            timezone: item.timezone,
            durationMinutes: item.durationMinutes,
            tagIds: [...(item.tagIds || [])],
            checklist: (item.checklist || []).map((check, sortOrder) => ({ title: check.title, completed: Boolean(check.completed), sortOrder })),
            rrule: item.rrule || null,
            recurrenceAnchor: item.recurrenceAnchor || null
          })
          const createdId = created?.publicId || created?.id
          if (!createdId) throw new Error(`“${item.title}”已写入本地，但无法建立子任务映射`)
          if (listCopy.mode === 'ALL_PRESERVE' && item.status === 'COMPLETED') await store.complete(created)
          mapped.set(item.publicId, createdId)
          copiedCount += 1
        }
      }
      listCopyOpen.value = false
      message.success(listCopy.mode !== 'NONE' ? `已复制清单和 ${copiedCount} 条任务` : '已复制清单设置')
    } catch (error) {
      store.error = `${error?.response?.data?.detail || error?.message || '复制清单失败'}；已创建的内容会保留，请检查后再继续`
    } finally { listCopy.busy = false }
  }

  function openTagMerge() {
    Object.assign(tagMerge, { source: organizationMenu.item, targetId: '', busy: false })
    organizationMenuOpen.value = false
    tagMergeOpen.value = true
  }

  async function confirmTagMerge() {
    if (!tagMerge.source || !tagMerge.targetId || tagMerge.busy) return
    if (!store.online) { store.error = '合并标签需要联网执行'; return }
    const source = tagMerge.source
    const target = store.tags.find(item => item.publicId === tagMerge.targetId)
    if (!target) { store.error = '目标标签已不存在，请刷新后重试'; return }
    tagMerge.busy = true
    try {
      await store.syncNow()
      const result = await api.apiMergeTaskTag(source.publicId, target.publicId, target.revision, source.revision)
      tagMergeOpen.value = false
      await store.refreshServer()
      message.success(`已合并标签，迁移 ${result.movedTasks} 条任务和 ${result.movedChildren} 个子标签`)
    } catch (error) {
      store.error = `${error?.response?.data?.detail || error?.message || '合并失败'}；源标签已保留，可刷新后重试`
      await store.refreshServer()
    } finally { tagMerge.busy = false }
  }

  function filterPayload(item, overrides = {}, useDraft = false) {
    const source = useDraft ? organizationDialog.filter : item || organizationDialog.filter
    const basic = source.mode !== 'ADVANCED'
    return {
      name: useDraft || !item ? organizationDialog.name.trim() : source.name,
      mode: source.mode || 'BASIC',
      listIds: basic ? [...(source.listIds || [])] : [],
      tagIds: basic ? [...(source.tagIds || [])] : [],
      tagMode: basic ? source.tagMode || 'SELECTED' : 'SELECTED',
      taskTypes: basic ? [...(source.taskTypes || [])] : [],
      priorities: [...(source.priorities || [])],
      status: source.status || 'OPEN',
      dueRange: source.dueRange || 'ANY',
      keyword: source.keyword || '',
      dueStart: basic ? source.dueStart || null : null,
      dueEnd: basic ? source.dueEnd || null : null,
      includeSubtasks: source.includeSubtasks !== false,
      matchAllTags: Boolean(source.matchAllTags),
      sortOrder: source.sortOrder ?? filters.value.length,
      pinned: false,
      icon: useDraft || !item ? organizationDialog.icon || null : source.icon || null,
      rules: source.mode === 'ADVANCED' ? serializeFilterRules(useDraft ? buildAdvancedFilterRules(source.advanced.conditions, source.advanced.joins) : source.rules) : null,
      ...overrides
    }
  }

  function groupListSelected(groupId) {
    const ids = activeLists.value.filter(list => list.groupId === groupId).map(list => list.publicId)
    return filterListAllSelected.value || (ids.length > 0 && ids.every(id => organizationDialog.filter.listIds.includes(id)))
  }

  function closeOtherFilterSelect(active) {
    const details = [...document.querySelectorAll('[role=dialog] .clone-filter-select')]
    details.forEach((item, index) => { if ((active === 'list' ? index !== 0 : index !== 1)) item.open = false })
  }

  function toggleFilterGroup(groupId, checked) {
    const ids = activeLists.value.filter(list => list.groupId === groupId).map(list => list.publicId)
    const selected = filterListAllSelected.value ? activeLists.value.map(list => list.publicId) : organizationDialog.filter.listIds
    organizationDialog.filter.listIds = checked
      ? [...new Set([...selected, ...ids])]
      : selected.filter(id => !ids.includes(id))
  }

  function toggleFilterList(listId, checked) {
    const selected = filterListAllSelected.value ? activeLists.value.map(list => list.publicId) : organizationDialog.filter.listIds
    organizationDialog.filter.listIds = checked
      ? [...new Set([...selected, listId])]
      : selected.filter(id => id !== listId)
  }

  function toggleFilterTag(tagId, checked) {
    organizationDialog.filter.tagMode = 'SELECTED'
    organizationDialog.filter.tagIds = checked
      ? [...new Set([...organizationDialog.filter.tagIds, tagId])]
      : organizationDialog.filter.tagIds.filter(id => id !== tagId)
    if (!organizationDialog.filter.tagIds.length) organizationDialog.filter.tagMode = 'ALL'
  }

  function setFilterDueRange() {
    if (organizationDialog.filter.dueRange !== 'CUSTOM') return
    const options = filterDateOptions.value
    const today = options.find(option => option.offset === 0)?.value || dateKey(new Date())
    if (!options.some(option => option.value === organizationDialog.filter.dueStart)) organizationDialog.filter.dueStart = today
    if (!options.some(option => option.value === organizationDialog.filter.dueEnd && option.value > organizationDialog.filter.dueStart)) {
      organizationDialog.filter.dueEnd = options.find(option => option.offset === 7)?.value || options.find(option => option.value > organizationDialog.filter.dueStart)?.value || ''
    }
  }

  function setFilterDateEndpoint(endpoint, value) {
    if (endpoint === 'start') {
      organizationDialog.filter.dueStart = value
      if (!organizationDialog.filter.dueEnd || organizationDialog.filter.dueEnd <= value) {
        organizationDialog.filter.dueEnd = filterDateOptions.value.find(option => option.value > value)?.value || ''
      }
      return
    }
    if (value > organizationDialog.filter.dueStart) organizationDialog.filter.dueEnd = value
  }

  async function toggleFilterPinned() {
    const item = organizationMenu.item
    organizationMenuOpen.value = false
    await updateFilterPinned(item, !isPinnedObject('filter', item))
  }

  async function duplicateFilter() {
    const item = organizationMenu.item
    organizationMenuOpen.value = false
    try { await api.apiCreateTaskFilter(filterPayload(item, { name: `${item.name} 副本`, sortOrder: filters.value.length })); await loadFilters(); message.success('已复制筛选器') }
    catch (error) { store.error = error?.response?.data?.detail || error?.message || '复制筛选器失败' }
  }

  function matchesFilterDraft(task, filter) {
    return matchFilterDraft(task, filter, store.lists)
  }

  function previewFilterDraft() {
    filterPreview.value = store.tasks.filter(task => matchesFilterDraft(task, organizationDialog.filter))
    organizationDialog.filter.previewed = true
  }

  async function saveOrganization() {
    const item = organizationDialog.item
    const kind = organizationDialog.kind
    const name = organizationDialog.name.trim()
    if (kind === 'list' && isInboxColorList(item)) {
      try {
        await store.updateList(item, { color: organizationDialog.color })
        organizationDialogOpen.value = false
        void store.refreshServer()
      } catch (error) { store.error = error?.response?.data?.detail || error?.message || '保存收集箱颜色失败' }
      return
    }
    if (!name) return
    try {
      if (kind === 'list') {
        const payload = { name, color: organizationDialog.color, icon: organizationDialog.icon || '', archived: item?.archived || false, sortOrder: item?.sortOrder ?? (store.lists.reduce((max, list) => Math.max(max, Number(list.sortOrder) || 0), 0) + 1024), viewType: organizationDialog.viewType, objectType: organizationDialog.objectType, showInSmartLists: organizationDialog.showInSmartLists }
        let groupId = organizationDialog.groupId
        if (groupId === '__CREATE_GROUP__') {
          const folderName = organizationDialog.newGroupName.trim()
          if (!folderName) return
          const created = await api.apiCreateTaskListGroup({ name: folderName, color: organizationDialog.newGroupColor, icon: organizationDialog.newGroupIcon, sortOrder: store.listGroups.length, pinned: false })
          groupId = created?.publicId || store.listGroups.find(group => group.name === folderName)?.publicId || ''
          if (!groupId) throw new Error('文件夹已创建，请刷新后重新选择')
          organizationDialog.groupId = groupId
        }
        const saved = item ? await store.updateList(item, payload) : await store.createList({ ...payload, groupId })
        const target = store.lists.find(value => value.publicId === (item?.publicId || saved?.id || saved?.publicId))
        if (item && target && (target.groupId || '') !== (groupId || '')) {
          await store.syncNow()
          if (store.conflicts.length || store.rejected.length || store.syncError) throw new Error('清单编辑尚未同步成功，请同步后再修改文件夹')
          await store.assignListGroup(target, groupId)
        }
      } else if (kind === 'tag') {
        const payload = { name, color: organizationDialog.color, icon: organizationDialog.icon || null, parentId: organizationDialog.parentId || null, sortOrder: item?.sortOrder ?? store.tags.length }
        if (item) await store.updateTag(item, payload); else await store.createTag(payload)
        void store.refreshServer()
      } else if (kind === 'filter') {
        const payload = filterPayload(item, { name, sortOrder: item?.sortOrder ?? filters.value.length }, true)
        if (item) await api.apiUpdateTaskFilter(item.publicId, payload, item.revision)
        else await api.apiCreateTaskFilter(payload)
        await loadFilters()
      } else if (kind === 'group') {
        if (item) await store.updateListGroup(item, { name, color: organizationDialog.color, icon: organizationDialog.icon || '', sortOrder: item.sortOrder, pinned: organizationDialog.pinned })
        else {
          const group = await api.apiCreateTaskListGroup({ name, color: organizationDialog.color, icon: organizationDialog.icon || '', sortOrder: store.listGroups.length, pinned: organizationDialog.pinned })
          if (group?.publicId) store.listGroups = [...store.listGroups.filter(value => value.publicId !== group.publicId), group]
          const createdGroup = group?.publicId ? group : store.listGroups.find(value => value.name === name)
          const ids = organizationDialog.groupListIds.length ? organizationDialog.groupListIds : organizationDialog.groupId ? [organizationDialog.groupId] : []
          if (createdGroup) for (const id of ids) {
            const list = store.lists.find(value => value.publicId === id)
            if (list) await store.assignListGroup(list, createdGroup.publicId)
          }
        }
      }
      organizationDialogOpen.value = false
      void store.refreshServer()
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || '保存失败' }
  }

  function requestOrganizationConfirmation(action, item, title, msg, confirmLabel) {
    Object.assign(organizationConfirmation, { action, item, title, message: msg, confirmLabel, busy: false })
    organizationMenuOpen.value = false
    organizationConfirmOpen.value = true
  }

  function requestArchiveList() {
    const item = organizationMenu.item
    requestOrganizationConfirmation('archive-list', item, item.archived ? `取消归档“${item.name}”？` : `归档清单“${item.name}”？`, item.archived ? '取消归档后，清单将重新显示在侧边栏中。' : '归档后，该清单将放入文件夹‘已归档的清单’中。清单中的任务或笔记将在智能清单中不再显示，到期也不提醒。', item.archived ? '取消归档' : '归档')
  }

  function requestDeleteOrganization(kind) {
    const item = organizationMenu.item
    if (kind !== 'list') return deleteOrganization(kind)
    requestOrganizationConfirmation('delete-list', item, `删除清单“${item.name}”？`, '清单内的所有任务也将被删除。', '删除')
  }

  function requestDissolveListGroup() {
    const group = organizationMenu.item
    requestOrganizationConfirmation('dissolve-group', group, `解散文件夹“${group.name}”？`, '', '解散')
  }

  async function confirmOrganizationAction() {
    const { action, item } = organizationConfirmation
    if (!item || organizationConfirmation.busy) return
    organizationConfirmation.busy = true
    try {
      if (action === 'archive-list') {
        await store.updateList(item, { archived: !item.archived })
      } else if (action === 'delete-list') {
        await store.deleteList(item)
      } else if (action === 'dissolve-group') {
        const members = activeLists.value.filter(list => list.groupId === item.publicId)
        for (const list of members) await store.assignListGroup(list, '')
        await store.deleteListGroup(item)
        if (route.name === 'tasks-group' && route.params.publicId === item.publicId) await router.push('/tasks/all')
      }
      organizationConfirmOpen.value = false
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '操作失败'
      void store.refreshServer()
    } finally { organizationConfirmation.busy = false }
  }

  async function deleteOrganization(kind) {
    const item = organizationMenu.item
    organizationMenuOpen.value = false
    if (!window.confirm(`删除${({ list: '清单', tag: '标签', filter: '筛选器' })[kind]}“${item.name}”？`)) return
    try {
      if (kind === 'list') await store.deleteList(item)
      else if (kind === 'tag') { await api.apiDeleteTaskTag(item.publicId, item.revision); await store.refreshServer() }
      else { await api.apiDeleteTaskFilter(item.publicId, item.revision); await loadFilters() }
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || '删除失败' }
  }

  function updateDropMarker(element, placement) {
    if (organizationDropMarkerElement && organizationDropMarkerElement !== element) {
      organizationDropMarkerElement.classList.remove('drop-before', 'drop-after', 'drop-merge')
    }
    organizationDropMarkerElement = element
    element.classList.remove('drop-before', 'drop-after', 'drop-merge')
    element.classList.add(placement === 'merge' ? 'drop-merge' : `drop-${placement}`)
  }

  function clearDropMarker() {
    organizationDropMarkerElement?.classList.remove('drop-before', 'drop-after', 'drop-merge')
    organizationDropMarkerElement = null
  }

  function endOrganizationDrag() {
    organizationDrag.value = null
    organizationDropTarget.value = ''
    organizationDropPlacement.value = ''
    organizationDropMarkerElement?.classList.remove('drop-before', 'drop-after', 'drop-merge', 'drag-over')
    clearDropMarker()
    document.querySelectorAll('.clone-sortable-group.drop-before, .clone-sortable-group.drop-after, .clone-sortable-group.drag-over').forEach(element => element.classList.remove('drop-before', 'drop-after', 'drag-over'))
  }

  function startOrganizationDrag(kind, item, event) {
    endOrganizationDrag()
    organizationDrag.value = { kind, item: { ...item } }
    if (event?.dataTransfer) {
      event.dataTransfer.effectAllowed = 'move'
      event.dataTransfer.setData('text/plain', `${kind}:${item.publicId}`)
    }
  }

  function setOrganizationDropPosition(targetKey, event) {
    const rect = event.currentTarget.getBoundingClientRect()
    organizationDropTarget.value = targetKey
    organizationDropPlacement.value = event.clientY < rect.top + rect.height / 2 ? 'before' : 'after'
  }

  function isDropBefore(targetKey) { return organizationDropTarget.value === targetKey && organizationDropPlacement.value === 'before' }
  function isDropAfter(targetKey) { return organizationDropTarget.value === targetKey && organizationDropPlacement.value === 'after' }
  function handleSortableDragOver(targetKey, event) { setOrganizationDropPosition(targetKey, event) }

  function handleGroupDragOver(group, event) {
    if (event.target.closest('.clone-sortable-item')) return
    if (organizationDrag.value?.kind === 'list') {
      organizationDropTarget.value = `group:${group.publicId}`
      organizationDropPlacement.value = 'merge'
      event.currentTarget.classList.add('drag-over')
      event.currentTarget.classList.remove('drop-before', 'drop-after')
    } else {
      setOrganizationDropPosition(`group:${group.publicId}`, event)
      event.currentTarget.classList.remove('drag-over', 'drop-before', 'drop-after')
      event.currentTarget.classList.add(`drop-${organizationDropPlacement.value}`)
    }
  }

  function handleListRootDragOver(event) {
    if (organizationDrag.value?.kind !== 'list' || event.target.closest('.clone-sortable-item, .clone-sortable-group')) return
    organizationDropTarget.value = 'list-root'
    organizationDropPlacement.value = 'after'
    clearDropMarker()
  }

  function handleListDragOver(target, event) {
    const source = organizationDrag.value
    if (!source || source.kind !== 'list' || source.item.publicId === target.publicId) return
    const placement = getListDropPlacement(event.clientY, event.currentTarget.getBoundingClientRect())
    organizationDropTarget.value = placement === 'merge' ? `new-group:${target.publicId}` : target.publicId
    organizationDropPlacement.value = placement
    updateDropMarker(event.currentTarget, placement)
  }

  function handleOrganizationDragOver(event) {
    if (!organizationDrag.value) return
    if (organizationDrag.value.kind === 'list') return
    const row = event.target.closest('.clone-sortable-item')
    if (row) {
      const href = row.getAttribute('href') || ''
      const id = href.split('?')[0].split('/').filter(Boolean).at(-1)
      if (!id) return
      const rect = row.getBoundingClientRect()
      const offset = (event.clientY - rect.top) / Math.max(rect.height, 1)
      if (organizationDrag.value.kind === 'tag' && id !== organizationDrag.value.item.publicId && offset >= 0.3 && offset <= 0.7) {
        organizationDropTarget.value = `tag-merge:${id}`
        organizationDropPlacement.value = 'merge'
        updateDropMarker(row, 'merge')
        return
      }
      const edge = offset < 0.5 ? 'before' : 'after'
      organizationDropTarget.value = id
      organizationDropPlacement.value = edge
      updateDropMarker(row, edge)
      return
    }
    const groupRow = event.target.closest('.clone-sortable-group')
    if (!groupRow) { clearDropMarker(); return }
    clearDropMarker()
    const href = groupRow.querySelector('.clone-group-navigation')?.getAttribute('href') || ''
    const id = href.split('?')[0].split('/').filter(Boolean).at(-1)
    if (!id) return
    if (organizationDrag.value.kind === 'list') {
      organizationDropTarget.value = `group:${id}`
      organizationDropPlacement.value = 'merge'
      groupRow.classList.add('drag-over')
      groupRow.classList.remove('drop-before', 'drop-after')
      return
    }
    const heading = groupRow.querySelector('.clone-list-group-heading') || groupRow
    const rect = heading.getBoundingClientRect()
    const edge = event.clientY < rect.top + rect.height / 2 ? 'before' : 'after'
    organizationDropTarget.value = `group:${id}`
    organizationDropPlacement.value = edge
    groupRow.classList.remove('drag-over')
    groupRow.classList.add(`drop-${edge}`)
  }

  function handleListDragLeave() {}

  function dropListOnList(target) {
    if (organizationDropTarget.value === `new-group:${target.publicId}` && organizationDrag.value?.kind === 'list') {
      const source = organizationDrag.value.item
      endOrganizationDrag()
      openOrganizationDialog('group', null, { groupListIds: [source.publicId, target.publicId], name: `${source.name}、${target.name}` })
      return
    }
    dropOrganization('list', target)
  }

  function handleSidebarDrop() {
    const source = organizationDrag.value
    const targetKey = organizationDropTarget.value
    if (!source || !targetKey) return endOrganizationDrag()
    if (source.kind === 'tag' && targetKey.startsWith('tag-merge:')) {
      const target = store.tags.find(item => item.publicId === targetKey.slice('tag-merge:'.length))
      return target ? mergeTagPair(source.item, target) : endOrganizationDrag()
    }
    if (source.kind === 'list') {
      if (targetKey === 'list-root') return dropOrganizationRoot('list')
      if (targetKey.startsWith('group:')) {
        const group = sortedListGroups.value.find(item => item.publicId === targetKey.slice(6))
        return group ? dropGroup(group) : endOrganizationDrag()
      }
      const listId = targetKey.startsWith('new-group:') ? targetKey.slice(10) : targetKey
      const target = sidebarLists.value.find(item => item.publicId === listId)
      return target ? dropListOnList(target) : endOrganizationDrag()
    }
    if (source.kind === 'group') {
      const groupId = targetKey.startsWith('group:') ? targetKey.slice(6) : targetKey
      const group = sortedListGroups.value.find(item => item.publicId === groupId)
      return group ? dropGroup(group) : endOrganizationDrag()
    }
    const collection = source.kind === 'tag' ? store.tags : filters.value
    const target = collection.find(item => item.publicId === targetKey)
    return target ? dropOrganization(source.kind, target) : endOrganizationDrag()
  }

  async function commitListDrop(source, targetGroupId, targetId = '', placement = 'after') {
    if (targetId === source.publicId) return
    const sourceGroupId = source.groupId || ''
    const allLists = sidebarLists.value.slice().sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0))
    const destinationLists = allLists.filter(item => (item.groupId || '') === (targetGroupId || '') && item.publicId !== source.publicId)
    const orderedDestination = reorderListDrop(destinationLists, { ...source, groupId: targetGroupId || null }, targetId, placement)
    const assignment = sourceGroupId !== (targetGroupId || '')
      ? { listId: source.publicId, groupId: targetGroupId || null }
      : null
    await store.reorderLists(orderedDestination, assignment)
  }

  async function mergeTagPair(source, target) {
    endOrganizationDrag()
    if (!store.online) { store.error = '合并标签需要联网执行'; return }
    if (source.publicId === target.publicId) return
    tagMerge.source = source
    if (!mergeTargets.value.some(item => item.publicId === target.publicId)) {
      store.error = '该标签不能作为合并目标'
      return
    }
    try {
      await store.syncNow()
      const currentSource = store.tags.find(item => item.publicId === source.publicId) || source
      const currentTarget = store.tags.find(item => item.publicId === target.publicId) || target
      const result = await api.apiMergeTaskTag(currentSource.publicId, currentTarget.publicId, currentTarget.revision, currentSource.revision)
      await store.refreshServer()
      message.success(`已合并标签，迁移 ${result.movedTasks} 条任务和 ${result.movedChildren} 个子标签`)
    } catch (error) {
      store.error = `${error?.response?.data?.detail || error?.message || '合并失败'}；源标签已保留，可刷新后重试`
    }
  }

  async function dropOrganization(kind, target) {
    const source = organizationDrag.value
    if (!source || source.kind !== kind || source.item.publicId === target.publicId) return endOrganizationDrag()
    const placement = organizationDropPlacement.value
    if (kind === 'tag' && placement === 'merge') return mergeTagPair(source.item, target)
    endOrganizationDrag()
    try {
      if (kind === 'list') {
        await commitListDrop(source.item, target.groupId || '', target.publicId, placement)
      } else {
        const collection = kind === 'tag' ? store.tags.filter(value => (value.parentId || '') === (target.parentId || '')) : filters.value
        const ordered = moveItem(collection, source.item.publicId, target.publicId, placement)
        if (kind === 'tag') for (const value of ordered) await api.apiUpdateTaskTag(value.publicId, { name: value.name, color: value.color || '', parentId: value.parentId || '', sortOrder: value.sortOrder }, value.revision)
        else for (const value of ordered) await api.apiUpdateTaskFilter(value.publicId, { ...value, sortOrder: value.sortOrder }, value.revision)
        await store.refreshServer()
        await loadFilters()
      }
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || '排序保存失败' }
  }

  async function dropOrganizationRoot(kind) {
    const source = organizationDrag.value
    endOrganizationDrag()
    if (kind === 'list' && source?.kind === 'list') {
      try { await commitListDrop(source.item, '', '', 'after') }
      catch (error) { store.error = error?.message || '移动清单失败' }
    }
  }

  async function dropGroup(target) {
    const source = organizationDrag.value
    if (!source || source.item.publicId === target.publicId) return endOrganizationDrag()
    const placement = organizationDropPlacement.value
    endOrganizationDrag()
    try {
      if (source.kind === 'list') {
        await commitListDrop(source.item, target.publicId, '', 'after')
      } else if (source.kind === 'group') {
        const ordered = moveItem(sortedListGroups.value, source.item.publicId, target.publicId, placement)
        for (const value of ordered) await api.apiUpdateTaskListGroup(value.publicId, { name: value.name, sortOrder: value.sortOrder }, value.revision)
        void store.refreshServer()
      }
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || '移动失败' }
  }

  async function loadFilters() {
    if (!store.online) return
    try {
      filters.value = await api.apiListTaskFilters()
    } catch {
      filters.value = []
    }
  }

  function clearSidebarPrefsTimer() {
    clearTimeout(sidebarPrefsSaveTimer)
  }

  return {
    organizationDrag,
    organizationDropTarget,
    organizationDropPlacement,
    organizationMenuOpen,
    organizationDialogOpen,
    organizationMenu,
    organizationDialog,
    organizationIconPickerOpen,
    organizationIconTarget,
    organizationIconSearch,
    organizationIconCategory,
    sidebarObjectPrefs,
    sidebarPrefsRevision,
    organizationConfirmOpen,
    organizationConfirmation,
    previewListItems,
    listsInGroup,
    persistSidebarSections,
    loadSidebarSections,
    loadSectionDisplayModes,
    sectionDisplayOptions,
    isSectionDisplayed,
    toggleSectionDisplayMenu,
    setSectionDisplayMode,
    sidebarObjectPrefsKey,
    persistSidebarObjectPrefs,
    loadSidebarObjectPrefs,
    sidebarPreferencesPayload,
    persistLocalSidebarPreferences,
    applySidebarPreferences,
    scheduleSidebarPreferencesSave,
    loadSidebarPreferences,
    objectPreferenceKey,
    objectIdentity,
    displayOptionKey,
    displayOptionsFor,
    getDisplayOption,
    setDisplayOption,
    isPinnedObject,
    isHiddenObject,
    setObjectVisibility,
    toggleHiddenObject,
    updateFilterPinned,
    setFilterPinned,
    togglePinnedObject,
    openOrganizationDialog,
    createList,
    createTag,
    handleListFolderChange,
    stageNewListGroup,
    cancelNewListGroup,
    openOrganizationIconPicker,
    selectOrganizationIcon,
    openOrganizationMenu,
    isInboxColorList,
    editInboxFromSystemMenu,
    editOrganization,
    organizationPath,
    shareOrganization,
    editListGroup,
    createChildTag,
    createFilter,
    openListCopy,
    confirmListCopy,
    openTagMerge,
    confirmTagMerge,
    filterPayload,
    groupListSelected,
    closeOtherFilterSelect,
    toggleFilterGroup,
    toggleFilterList,
    toggleFilterTag,
    setFilterDueRange,
    setFilterDateEndpoint,
    toggleFilterPinned,
    duplicateFilter,
    matchesFilterDraft,
    previewFilterDraft,
    saveOrganization,
    requestOrganizationConfirmation,
    requestArchiveList,
    requestDeleteOrganization,
    requestDissolveListGroup,
    confirmOrganizationAction,
    deleteOrganization,
    updateDropMarker,
    clearDropMarker,
    endOrganizationDrag,
    startOrganizationDrag,
    setOrganizationDropPosition,
    isDropBefore,
    isDropAfter,
    handleSortableDragOver,
    handleGroupDragOver,
    handleListRootDragOver,
    handleListDragOver,
    handleOrganizationDragOver,
    handleListDragLeave,
    dropListOnList,
    handleSidebarDrop,
    commitListDrop,
    mergeTagPair,
    dropOrganization,
    dropOrganizationRoot,
    dropGroup,
    loadFilters,
    clearSidebarPrefsTimer
  }
}
