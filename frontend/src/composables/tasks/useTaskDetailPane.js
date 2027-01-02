import { computed, nextTick, ref, watch } from "vue";
import { downloadBlob } from "../../utils/fileDownload.js";
import { uuid } from "../../utils/uuid.js";
import { copyText } from "../../utils/clipboard.js";
import { message } from "../../services/message.js";
import { playCompleteSound } from "../../utils/completeSound.js";
import { useExclusivePanels } from "../../utils/exclusivePanels.js";
import { TASK_DETAIL_HISTORY_MARK, taskDetailHistoryAction } from "../../views/taskDetailPresentation.js";
import { moveChecklistItemBy, moveChecklistItem as reorderChecklistItems } from "../../views/taskChecklist.js";
import {
  addDays,
  checklistReminderLocalValue,
  dateKey,
  isRangeValue,
  recurrenceValue as formatRecurrenceValue,
  reminderMinutesFromPresets,
  reminderPresetFromMinutes,
  startOfDay,
  toLocal,
} from "./taskWorkspaceUtils.js";
import {
  apiCreateTaskReminder,
  apiDeleteTaskReminder,
  apiListTaskReminders,
  apiUpdateTaskReminder,
  apiUploadTaskAttachment,
} from "../../../packages/api-client/src/index.js";

export function useTaskDetailPane({
  store,
  router,
  focusStore,
  localSettings,
  activeLists,
  selectedTask,
  selectedIds,
  selectedTasks,
  batchParentCandidates,
  editing,
  editorOpen,
  draft,
  boardDetailAnchor,
  isMobileSidebar,
  detailPresentation,
  getDetailPresentation = () => detailPresentation?.value,
  detailWidth,
  detailPreferenceScope,
  defaultDetailWidth,
  datePopoverOpen,
  detailDateMenu,
  repeatPopoverOpen,
  priorityPopoverOpen,
  datePopoverAnchor,
  priorityPopoverAnchor,
  datePopoverDue,
  datePopoverStart,
  datePopoverAllDay,
  datePickerMode,
  datePickerMonth,
  dateSaving,
  reminderSaving,
  quickReminder,
  detailRangeStartKey,
  detailRangeEndKey,
  detailRangeStartTime,
  detailRangeEndTime,
  detailDateAllDay,
  popoverViewportRevision,
  checklistDragIndex,
  checklistDropTarget,
  detailParentPickerOpen,
  detailParentQuery,
  detailMoreOpen,
  detailMoreSection,
  detailSecondaryOpen,
  detailRichToolbarOpen,
  detailFieldsOpen,
  detailFieldsSaving,
  detailFieldsDraft,
  detailSubtasks,
  detailSubtaskDraftOpen,
  detailSubtaskDraft,
  detailSubtaskSaving,
  detailSubtaskInput,
  detailChecklistEditingIndex,
  detailChecklistDraft,
  inlineTitleEditing,
  inlineTitleDraft,
  inlineTitleSaving,
  inlineRowTitleTaskId,
  inlineRowTitleDraft,
  inlineDescriptionDraft,
  inlineDescriptionError,
  detailAttachmentInput,
  pendingAttachment,
  attachmentProgress,
  attachmentError,
  attachments,
  savedTaskTemplates,
  commentComposerOpen,
  commentDraft,
  loadActivity,
  loadCollaboration,
  resetCollaboration,
  listActivityOpen,
  listActivityLoading,
  bumpListActivityRequest,
  listOptionsOpen,
  moreOpen,
  listName,
  tagFlyout,
  getTagFlyout = () => tagFlyout?.value,
  positionTagFlyout,
  deleteTask,
  habitPaneId,
  recurrenceOptions = [],
}) {
  const recurrenceValue = (value) => formatRecurrenceValue(value, recurrenceOptions);
  let detailResizeState = null;
  let detailPreviousUserSelect = "";
  let reminderLoadSequence = 0;
  let inlineDescriptionTimer = null;
  let inlineDescriptionSavePromise = null;
  const inlineDescriptionQueuedMap = new Map();
  let inlineDescriptionVersion = 0;
  let inlineDescriptionSyncHold = null;
  let detailHistoryArmed = false; // 我们压的条目已生效且还没被消费
  let detailHistoryReleasing = false; // 已发起 history.back()，等 popstate 落地
  let detailHistoryReopen = false; // 释放期间详情又开了，落地后补压一条
  let detailHistoryGhostSkips = 0; // 幽灵条目连续跳过次数，防止极端情况下死循环

  function detailHistoryEntryIsCurrent() {
    try {
      return Boolean(window.history.state?.[TASK_DETAIL_HISTORY_MARK]);
    } catch {
      return false;
    }
  }
  function armDetailHistory() {
    const action = taskDetailHistoryAction({ mobile: isMobileSidebar.value, detailOpen: getDetailPresentation().mobileTaskDetail, entryActive: detailHistoryArmed, source: "open" });
    if (!action.pushEntry) return;
    if (detailHistoryReleasing) {
      detailHistoryReopen = true;
      return;
    }
    try {
      window.history.pushState({ ...(window.history.state || {}), [TASK_DETAIL_HISTORY_MARK]: true }, "");
      detailHistoryArmed = true;
    } catch {
      detailHistoryArmed = false;
    }
  }
  function releaseDetailHistory() {
    const action = taskDetailHistoryAction({ mobile: isMobileSidebar.value, detailOpen: false, entryActive: detailHistoryArmed, source: "dismiss" });
    if (!action.popEntry) return;
    // 条目已经不在栈顶（用户先切了路由、新条目压在它上面）时 back() 会退回上一页，只能清标记；
    // 剩下那条等下次 popstate 落到它上面时按幽灵条目跳过。
    if (!detailHistoryEntryIsCurrent()) {
      detailHistoryArmed = false;
      return;
    }
    detailHistoryArmed = false;
    detailHistoryReleasing = true;
    window.history.back();
  }
  function onDetailHistoryPopState(event) {
    if (detailHistoryReleasing) {
      detailHistoryReleasing = false;
      detailHistoryGhostSkips = 0;
      const reopen = detailHistoryReopen;
      detailHistoryReopen = false;
      if (reopen && getDetailPresentation().mobileTaskDetail) armDetailHistory();
      return;
    }
    const landedOnDetailEntry = Boolean(event?.state?.[TASK_DETAIL_HISTORY_MARK]);
    if (!detailHistoryArmed) {
      // 详情已被别处关掉，我们压的条目成了幽灵：再退一步回到真实条目，别让用户觉得返回没反应
      if (landedOnDetailEntry && detailHistoryGhostSkips < 3) {
        detailHistoryGhostSkips += 1;
        window.history.back();
        return;
      }
      detailHistoryGhostSkips = 0;
      return;
    }
    detailHistoryArmed = false;
    detailHistoryGhostSkips = 0;
    const action = taskDetailHistoryAction({ mobile: isMobileSidebar.value, detailOpen: getDetailPresentation().mobileTaskDetail, entryActive: true, source: "popstate" });
    if (action.closeDetail) closeDetail();
  }

  function toggleDatePopover() {
    datePopoverOpen.value = !datePopoverOpen.value;
    detailDateMenu.value = "";
    repeatPopoverOpen.value = false;
    priorityPopoverOpen.value = false;
    if (datePopoverOpen.value) {
      datePopoverDue.value = toLocal(editorOpen.value ? draft.dueAt : selectedTask.value?.dueAt);
      datePopoverStart.value = toLocal(editorOpen.value ? draft.startAt : selectedTask.value?.startAt);
      datePopoverAllDay.value = Boolean(editorOpen.value ? draft.allDay : selectedTask.value?.allDay);
      detailTimeRowOpen.value = false;
      // 任务本身是时间段（开始与到期不是同一时刻）时直接落在「时间段」页签，否则默认「日期」
      const startValue = editorOpen.value ? draft.startAt : selectedTask.value?.startAt;
      datePickerMode.value = isRangeValue(startValue, datePopoverDue.value) ? "RANGE" : "DATE";
      const currentValue = editorOpen.value ? draft.dueAt : selectedTask.value?.dueAt;
      const currentDate = currentValue ? new Date(currentValue) : new Date();
      datePickerMonth.value = new Date(currentDate.getFullYear(), currentDate.getMonth(), 1);
      // 面板里的「提醒」要回显任务的真实提醒，编辑态直接用草稿，不用读接口
      if (!editorOpen.value) void loadDetailReminderModel();
    }
  }
  const detailTimeRowOpen = ref(false);
  /** 浮层的日期输入在编辑态写回草稿，浏览态写回临时值，两边共用同一套控件 */
  const detailStartModel = computed({
    get: () => (editorOpen.value ? draft.startAt : datePopoverStart.value),
    set: value => { if (editorOpen.value) draft.startAt = value; else datePopoverStart.value = value; }
  });
  const detailDueModel = computed({
    get: () => (editorOpen.value ? draft.dueAt : datePopoverDue.value),
    set: value => { if (editorOpen.value) draft.dueAt = value; else datePopoverDue.value = value; }
  });
  const detailDateSelectedKey = computed(() => {
    const value = detailDueModel.value;
    return value ? dateKey(new Date(value)) : "";
  });
  /** 复用 TaskDateTimePopover 时按 378px 宽度自行定位，不再套用旧的 560px 固定浮层 */
  const detailDatePopoverStyle = computed(() => {
    void popoverViewportRevision.value;
    const anchor = datePopoverAnchor.value;
    if (!anchor || typeof window === "undefined") return { position: "fixed", zIndex: 1000, top: "80px", left: "24px" };
    const rect = anchor.getBoundingClientRect();
    const width = Math.min(378, window.innerWidth - 24);
    const height = Math.min(690, window.innerHeight - 24);
    const left = Math.max(12, Math.min(rect.left, window.innerWidth - width - 12));
    let top = rect.bottom + 8;
    if (top + height > window.innerHeight - 12) top = Math.max(12, rect.top - height - 8);
    if (top + height > window.innerHeight - 12) top = Math.max(12, window.innerHeight - height - 12);
    return { position: "fixed", zIndex: 1000, top: `${top}px`, left: `${left}px`, width: `${width}px` };
  });
  function selectDateKey(key) {
    const [year, month, day] = String(key || "").split("-").map(Number);
    if (!year) return;
    if (datePickerMode.value === "RANGE") {
      // 时间段模式下点日历就是在选区间端点，交给统一的端点处理
      const startKey = detailRangeStartKey.value;
      if (!startKey || detailRangeEndKey.value) pickDetailRangeStart(key);
      else pickDetailRangeEnd(key);
      return;
    }
    selectDatePickerDay(new Date(year, month - 1, day));
  }
  function setDetailDateMode(mode) {
    datePickerMode.value = mode;
    if (mode === "RANGE") {
      // 从「日期」切到「时间段」时，用当前到期日兜底开始日，避免出现空的开始
      if (!detailStartModel.value) detailStartModel.value = detailDueModel.value || toLocal(new Date());
      return;
    }
    // 切回「日期」等于放弃时间段，开始时间必须清空，否则保存后仍然是区间任务
    detailStartModel.value = "";
  }
  function pickDetailRangeStart(key) {
    const allDay = detailDateAllDay.value;
    const startTime = allDay ? "00:00" : (detailRangeStartTime.value || "09:00");
    detailStartModel.value = `${key}T${startTime}`;
    const dueValue = detailDueModel.value;
    if (!dueValue || dateKey(new Date(dueValue)) < key) {
      detailDueModel.value = `${key}T${allDay ? "00:00" : (detailRangeEndTime.value || "10:00")}`;
    }
  }
  function pickDetailRangeEnd(key) {
    const allDay = detailDateAllDay.value;
    const endTime = allDay ? "00:00" : (detailRangeEndTime.value || "10:00");
    const startKey = detailRangeStartKey.value;
    if (startKey && key < startKey) {
      // 先改结束再往前拖：整段翻转，原来的开始变成结束
      detailDueModel.value = `${startKey}T${endTime}`;
      detailStartModel.value = `${key}T${allDay ? "00:00" : (detailRangeStartTime.value || "09:00")}`;
      return;
    }
    detailDueModel.value = `${key}T${endTime}`;
  }
  function applyDetailQuickDate(kind) {
    if (kind === "NEXT_MONTH") { chooseDetailDatePreset("NEXT_MONTH"); return; }
    setDatePopoverOffset(kind === "TOMORROW" ? 1 : kind === "NEXT_WEEK" ? 7 : 0);
  }
  function applyDetailClearDate() {
    setDatePopoverOffset(null);
    setDetailAllDay(false);
  }

  /* ---------- 详情栏复用快捷添加的日期面板 ---------- */
  const detailPanelDueAt = computed(() => toLocal(editorOpen.value ? draft.dueAt : selectedTask.value?.dueAt));
  const detailPanelStartAt = computed(() => toLocal(editorOpen.value ? draft.startAt : selectedTask.value?.startAt));
  const detailPanelAllDay = computed(() => Boolean(editorOpen.value ? draft.allDay : selectedTask.value?.allDay));
  const detailPanelRrule = computed(() => {
    if (editorOpen.value) return draft.rrule === "CUSTOM" ? draft.customRrule : draft.rrule;
    return selectedTask.value?.rrule || "";
  });
  const detailPanelAnchor = computed(() => (editorOpen.value ? draft.recurrenceAnchor : selectedTask.value?.recurrenceAnchor) || "DUE_DATE");
  const detailPanelReminder = computed(() => {
    // 绝对时间提醒无法用面板的「提前多久」表达；返回 null 表示不展示，也不在保存时覆盖它
    if (editorOpen.value) {
      if (!draft.reminderEnabled || draft.reminderKind === "ABSOLUTE") return null;
      return { presets: [reminderPresetFromMinutes(draft.reminderOffset)], dailyUntilDone: draft.dailyUntilDone };
    }
    if (!quickReminder.reminder && !quickReminder.enabled) return null;
    if (quickReminder.reminder?.kind === "ABSOLUTE") return null;
    return { presets: [reminderPresetFromMinutes(quickReminder.offsetMinutes)], dailyUntilDone: quickReminder.dailyUntilDone };
  });
  async function loadDetailReminderModel() {
    const task = selectedTask.value;
    const loadSequence = ++reminderLoadSequence;
    Object.assign(quickReminder, { enabled: false, kind: "RELATIVE", offsetMinutes: 30, remindLocal: "", dailyUntilDone: false, reminder: null });
    if (!task?.publicId || !store.online) return;
    try {
      const reminders = await apiListTaskReminders(task.publicId);
      // 切任务/重新打开详情后，旧请求回来不能覆盖当前任务的提醒回显
      if (loadSequence !== reminderLoadSequence || selectedTask.value?.publicId !== task.publicId) return;
      const reminder = reminders?.[0] || null;
      quickReminder.reminder = reminder;
      if (reminder) Object.assign(quickReminder, {
        enabled: true,
        kind: reminder.kind || "RELATIVE",
        offsetMinutes: reminder.offsetMinutes ?? 30,
        remindLocal: reminder.remindAt ? toLocal(reminder.remindAt) : "",
        dailyUntilDone: Boolean(reminder.dailyUntilDone),
      });
    } catch { /* 提醒读取失败不影响日期编辑 */ }
  }
  async function saveDetailReminderPresets(payload) {
    const minutes = reminderMinutesFromPresets(payload.presets);
    quickReminder.enabled = minutes !== null;
    quickReminder.kind = "RELATIVE";
    if (minutes !== null) quickReminder.offsetMinutes = minutes;
    quickReminder.dailyUntilDone = Boolean(payload.dailyUntilDone);
    await saveTaskReminder();
  }
  async function applyDetailDatePanel(payload) {
    if (!payload?.dueAt) return;
    if (editorOpen.value) {
      draft.dueAt = payload.dueAt;
      draft.startAt = payload.startAt || "";
      draft.allDay = Boolean(payload.allDay);
      if (payload.rrule !== undefined) {
        draft.rrule = payload.rrule ? "CUSTOM" : "";
        draft.customRrule = payload.rrule || "";
        draft.recurrenceAnchor = payload.rrule ? (payload.recurrenceAnchor || "DUE_DATE") : "DUE_DATE";
      }
      if (payload.reminder !== undefined) {
        const minutes = reminderMinutesFromPresets(payload.reminder.presets);
        draft.reminderEnabled = minutes !== null;
        draft.reminderKind = "RELATIVE";
        if (minutes !== null) draft.reminderOffset = minutes;
        draft.dailyUntilDone = Boolean(payload.reminder.dailyUntilDone);
      }
      store.error = "";
      datePopoverOpen.value = false;
      return;
    }
    const task = selectedTask.value;
    if (!task || dateSaving.value) return;
    dateSaving.value = true;
    try {
      const patch = {
        dueAt: new Date(payload.dueAt).toISOString(),
        startAt: payload.startAt ? new Date(payload.startAt).toISOString() : "",
        allDay: Boolean(payload.allDay),
      };
      if (payload.rrule !== undefined) {
        patch.rrule = payload.rrule || "";
        patch.recurrenceAnchor = payload.rrule ? (payload.recurrenceAnchor || "DUE_DATE") : "";
      }
      selectedTask.value = await store.update(task, patch);
      store.error = "";
      if (payload.reminder !== undefined) await saveDetailReminderPresets(payload.reminder);
      datePopoverOpen.value = false;
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "日期保存失败";
    } finally { dateSaving.value = false; }
  }
  async function clearDetailDatePanel() {
    if (editorOpen.value) {
      draft.dueAt = "";
      draft.startAt = "";
      draft.allDay = false;
      datePopoverOpen.value = false;
      return;
    }
    const task = selectedTask.value;
    if (!task) return;
    try {
      selectedTask.value = await store.update(task, { dueAt: "", startAt: "", allDay: false });
      store.error = "";
      datePopoverOpen.value = false;
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "日期清除失败"; }
  }
  function refreshAttributePopoverLayout() {
    popoverViewportRevision.value += 1;
    positionTagFlyout();
  }
  function handleViewportPopoverLayout() {
    // 无属性浮层或标签浮窗打开时，滚动/缩放不做任何响应式写入或布局测量
    if (!datePopoverOpen.value && !priorityPopoverOpen.value && !getTagFlyout().taskId) return;
    refreshAttributePopoverLayout();
  }
  function attributePopoverStyle(kind) {
    void popoverViewportRevision.value;
    const anchor = ({ date: datePopoverAnchor, priority: priorityPopoverAnchor })[kind]?.value;
    if (!anchor || typeof window === "undefined") return {};
    const rect = anchor.getBoundingClientRect();
    const viewportWidth = window.innerWidth;
    const viewportHeight = window.innerHeight;
    const pane = anchor.closest(".clone-detail-pane");
    const paneRect = pane?.getBoundingClientRect();
    const preferredWidth = kind === "date" ? 560 : kind === "repeat" ? 560 : 190;
    const paneWidth = paneRect?.width > 0 ? paneRect.width - 16 : viewportWidth - 24;
    const width = Math.max(1, Math.min(preferredWidth, paneWidth, viewportWidth - 24));
    const height = kind === "date" ? 620 : kind === "repeat" ? 650 : 270;
    const left = paneRect?.width > 0
      ? (kind === "priority" ? paneRect.right - width - 8 : paneRect.left + 8)
      : (kind === "priority" ? rect.right - width : rect.left);
    const clampedLeft = Math.max(12, Math.min(left, viewportWidth - width - 12));
    const usableHeight = Math.min(height, viewportHeight - 24);
    const below = rect.bottom + 8;
    const top = below + usableHeight > viewportHeight - 12 ? Math.max(12, rect.top - usableHeight - 8) : below;
    return { position: "fixed", zIndex: 1000, top: `${top}px`, left: `${clampedLeft}px`, width: `${width}px`, maxHeight: `calc(100dvh - 24px)` };
  }
  function selectDatePickerDay(date) {
    const currentValue = editorOpen.value ? draft.dueAt : datePopoverDue.value;
    const current = currentValue ? new Date(currentValue) : new Date();
    date.setHours(current.getHours(), current.getMinutes(), 0, 0);
    if (editorOpen.value) draft.dueAt = toLocal(date);
    else datePopoverDue.value = toLocal(date);
  }
  function setDatePopoverOffset(offset) {
    if (offset === null) {
      if (editorOpen.value) { draft.startAt = ""; draft.dueAt = ""; }
      else { datePopoverStart.value = ""; datePopoverDue.value = ""; }
      return;
    }
    const baseValue = editorOpen.value ? draft.dueAt : datePopoverDue.value;
    const baseDate = baseValue ? new Date(baseValue) : new Date();
    const date = startOfDay(addDays(new Date(), offset));
    date.setHours(baseDate.getHours(), baseDate.getMinutes(), 0, 0);
    if (editorOpen.value) draft.dueAt = toLocal(date);
    else datePopoverDue.value = toLocal(date);
    datePickerMonth.value = new Date(date.getFullYear(), date.getMonth(), 1);
  }
  function chooseDetailDatePreset(preset) {
    if (preset === "NEXT_MONTH") {
      const current = editorOpen.value ? draft.dueAt : datePopoverDue.value;
      const base = current ? new Date(current) : new Date();
      const date = new Date(base.getFullYear(), base.getMonth() + 1, 1);
      selectDatePickerDay(date);
      datePickerMonth.value = new Date(date.getFullYear(), date.getMonth(), 1);
      return;
    }
    const offsets = { TODAY: 0, TOMORROW: 1, NEXT_WEEK: 7 };
    setDatePopoverOffset(Object.prototype.hasOwnProperty.call(offsets, preset) ? offsets[preset] : 0);
  }
  function moveDetailMonth(offset) {
    datePickerMonth.value = new Date(datePickerMonth.value.getFullYear(), datePickerMonth.value.getMonth() + offset, 1);
  }
  function selectDetailDateKey(key) {
    const date = new Date(`${key}T00:00:00`);
    selectDatePickerDay(date);
  }
  function selectDetailTime(time) {
    const current = editorOpen.value ? draft.dueAt : datePopoverDue.value;
    const date = current ? new Date(current) : new Date();
    const [hours, minutes] = time.split(":").map(Number);
    date.setHours(hours, minutes, 0, 0);
    if (editorOpen.value) {
      draft.dueAt = toLocal(date);
      draft.allDay = false;
    } else {
      datePopoverDue.value = toLocal(date);
      datePopoverAllDay.value = false;
    }
  }
  function clearDetailTime() {
    // 只把时刻归零，全天标记由调用方（setDetailAllDay）设置，避免两边互相调用递归
    const snap = (value) => {
      const date = new Date(value);
      date.setHours(0, 0, 0, 0);
      return toLocal(date);
    };
    const due = editorOpen.value ? draft.dueAt : datePopoverDue.value;
    if (due) editorOpen.value ? (draft.dueAt = snap(due)) : (datePopoverDue.value = snap(due));
    const start = editorOpen.value ? draft.startAt : datePopoverStart.value;
    if (start) editorOpen.value ? (draft.startAt = snap(start)) : (datePopoverStart.value = snap(start));
  }
  function clearDetailDate() {
    if (editorOpen.value) {
      draft.startAt = "";
      draft.dueAt = "";
      draft.allDay = true;
    } else {
      datePopoverStart.value = "";
      datePopoverDue.value = "";
      datePopoverAllDay.value = true;
    }
  }
  function setDetailAllDay(value) {
    if (editorOpen.value) draft.allDay = Boolean(value);
    else datePopoverAllDay.value = Boolean(value);
    if (value) clearDetailTime();
  }
  async function confirmTaskDueDate() {
    const start = editorOpen.value ? draft.startAt : datePopoverStart.value;
    const due = editorOpen.value ? draft.dueAt : datePopoverDue.value;
    if (datePickerMode.value === "RANGE") {
      if (!start || !due) {
        store.error = "请选择开始和结束日期";
        return;
      }
      if (new Date(due) <= new Date(start)) {
        store.error = "时间段结尾必须晚于开始";
        return;
      }
    } else {
      // 「日期」模式只保留一个到期时间，别把旧的时间段开始偷偷留在库里
      detailStartModel.value = "";
    }
    if (editorOpen.value) {
      datePopoverOpen.value = false;
      store.error = "";
      return;
    }
    await saveTaskDueDate();
  }
  /** 日期浮层里的「重复」是浮层内部的子面板：只和同级的内嵌提醒互斥，不能把宿主日期浮层一起关掉 */
  function togglePriorityPopover() {
    priorityPopoverOpen.value = !priorityPopoverOpen.value;
    datePopoverOpen.value = false;
    repeatPopoverOpen.value = false;
  }
  async function applyTaskDueOffset(offset) {
    if (editorOpen.value) {
      draft.dueAt = offset === null ? "" : toLocal(addDays(startOfDay(new Date()), offset));
      return;
    }
    if (!selectedTask.value) return;
    try {
      selectedTask.value = await store.update(selectedTask.value, { dueAt: offset === null ? "" : addDays(startOfDay(new Date()), offset).toISOString() });
      store.error = "";
      datePopoverDue.value = toLocal(selectedTask.value.dueAt);
      datePopoverOpen.value = false;
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "日期保存失败"; }
  }
  async function saveTaskDueDate() {
    if (!selectedTask.value || dateSaving.value) return;
    dateSaving.value = true;
    try {
      selectedTask.value = await store.update(selectedTask.value, {
        dueAt: datePopoverDue.value ? new Date(datePopoverDue.value).toISOString() : "",
        startAt: datePickerMode.value === "RANGE" && datePopoverStart.value ? new Date(datePopoverStart.value).toISOString() : "",
        // 全天开关也要一起落库，否则只改日期会把「全天」状态丢掉
        allDay: datePopoverAllDay.value,
      });
      store.error = "";
      datePopoverOpen.value = false;
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "日期保存失败"; }
    finally { dateSaving.value = false; }
  }
  async function selectTaskRepeat(value) {
    if (value === "CUSTOM" && !editorOpen.value) {
      const task = selectedTask.value;
      openEdit(task);
      draft.rrule = "CUSTOM";
      draft.customRrule = recurrenceValue(task?.rrule) === "CUSTOM" ? task.rrule : "";
      repeatPopoverOpen.value = false;
      return;
    }
    if (editorOpen.value) draft.rrule = value;
    else await setTaskRepeat(value);
    repeatPopoverOpen.value = false;
  }
  async function saveTaskReminder() {
    const task = selectedTask.value;
    if (!task?.publicId || reminderSaving.value) return;
    if (!store.online) { store.error = "提醒需要联网保存"; return; }
    if (quickReminder.enabled && quickReminder.kind === "RELATIVE" && !task.dueAt) { store.error = "相对提醒需要先设置任务截止时间"; return; }
    if (quickReminder.enabled && quickReminder.kind === "ABSOLUTE" && !quickReminder.remindLocal) { store.error = "请设置提醒时间"; return; }
    reminderSaving.value = true;
    try {
      if (!quickReminder.enabled) {
        if (quickReminder.reminder) await apiDeleteTaskReminder(task.publicId, quickReminder.reminder.publicId, quickReminder.reminder.revision);
        quickReminder.reminder = null;
      } else {
        const payload = {
          kind: quickReminder.kind,
          offsetMinutes: quickReminder.kind === "RELATIVE" ? Number(quickReminder.offsetMinutes) : null,
          remindAt: quickReminder.kind === "ABSOLUTE" ? new Date(quickReminder.remindLocal).toISOString() : null,
          channel: "IN_APP",
          dailyUntilDone: quickReminder.dailyUntilDone,
        };
        quickReminder.reminder = quickReminder.reminder
          ? await apiUpdateTaskReminder(task.publicId, quickReminder.reminder.publicId, payload, quickReminder.reminder.revision)
          : await apiCreateTaskReminder(task.publicId, payload);
      }
      store.error = "";
      await loadActivity(task);
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "提醒保存失败"; }
    finally { reminderSaving.value = false; }
  }
  async function disableTaskReminder() {
    quickReminder.enabled = false;
    await saveTaskReminder();
  }
  function detailWidthKey() {
    return `task_detail_width:${store.accountScope || "anonymous"}`;
  }
  function loadDetailWidth() {
    const scope = store.accountScope || "anonymous";
    detailPreferenceScope.value = scope;
    detailWidth.value = defaultDetailWidth;
    try {
      const value = Number(localStorage.getItem(detailWidthKey()));
      if (Number.isFinite(value) && value >= 320 && value <= 720 && value !== 390) detailWidth.value = value;
    } catch {}
  }
  function persistDetailWidth() {
    if (detailPreferenceScope.value !== (store.accountScope || "anonymous")) return;
    try { localStorage.setItem(detailWidthKey(), String(detailWidth.value)); } catch {}
  }
  function startDetailResize(event) {
    if (window.innerWidth < 1280 || event.button !== 0) return;
    detailResizeState = { startX: event.clientX, startWidth: detailWidth.value };
    detailPreviousUserSelect = document.body.style.userSelect;
    event.currentTarget.setPointerCapture?.(event.pointerId);
    document.body.style.userSelect = "none";
    window.addEventListener("pointermove", updateDetailResize);
    window.addEventListener("pointerup", stopDetailResize, { once: true });
    window.addEventListener("pointercancel", stopDetailResize, { once: true });
    event.preventDefault();
  }
  function updateDetailResize(event) {
    if (!detailResizeState) return;
    detailWidth.value = Math.min(720, Math.max(320, detailResizeState.startWidth - (event.clientX - detailResizeState.startX)));
  }
  function stopDetailResize() {
    if (!detailResizeState) return;
    detailResizeState = null;
    document.body.style.userSelect = detailPreviousUserSelect;
    window.removeEventListener("pointermove", updateDetailResize);
    window.removeEventListener("pointercancel", stopDetailResize);
    persistDetailWidth();
  }
  function resetDetailWidth() {
    detailWidth.value = defaultDetailWidth;
    persistDetailWidth();
  }
  function resizeDetailByKey(event) {
    if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
    event.preventDefault();
    const step = event.shiftKey ? 48 : 16;
    detailWidth.value = Math.min(720, Math.max(320, detailWidth.value + (event.key === 'ArrowLeft' ? step : -step)));
    persistDetailWidth();
  }

  async function setTaskDue(offset) {
    if (!selectedTask.value) return;
    const dueAt = addDays(startOfDay(new Date()), offset).toISOString();
    selectedTask.value = await store.update(selectedTask.value, { dueAt });
  }
  async function clearTaskDue() {
    if (!selectedTask.value) return;
    selectedTask.value = await store.update(selectedTask.value, { dueAt: "" });
  }
  async function setTaskRepeat(value) {
    if (!selectedTask.value) return;
    selectedTask.value = await store.update(selectedTask.value, { rrule: value, recurrenceAnchor: value ? "DUE_DATE" : "" });
  }
  async function setTaskPriority(value) {
    if (!selectedTask.value) return;
    selectedTask.value = await store.update(selectedTask.value, { priority: value });
  }
  async function toggleDescriptionChecklist(task) {
    if (!task) return;
    if (inlineDescriptionTimer) {
      clearTimeout(inlineDescriptionTimer);
      inlineDescriptionTimer = null;
    }
    const latest = store.getTaskById(task.publicId) || task;
    const currentDescription = selectedTask.value?.publicId === latest.publicId
      ? inlineDescriptionDraft.value
      : (latest.description || "");
    if (latest.checklist?.length) {
      // 已有描述且有检查项时，把检查项追加到原描述后，绝不覆盖丢失原描述
      const checklistText = latest.checklist
        .map(item => `${item.completed ? "- [x] " : "- [ ] "}${item.title}`)
        .join("\n");
      const existing = String(currentDescription || "").trimEnd();
      const mergedDescription = existing ? `${existing}\n\n${checklistText}` : checklistText;
      inlineDescriptionVersion += 1;
      inlineDescriptionDraft.value = mergedDescription;
      selectedTask.value = await store.update(latest, { description: mergedDescription, checklist: [] });
      return;
    }
    const parsedChecklist = String(currentDescription || "")
      .split(/\r?\n/)
      .map(line => {
        const checked = /^\s*[-*+]\s*\[[xX]\]\s*/.test(line);
        const title = line.replace(/^\s*[-*+]\s*(?:\[[ xX]\]\s*)?/, "").trim();
        return title ? { title, completed: checked } : null;
      })
      .filter(Boolean)
      .map((item, sortOrder) => ({ ...item, sortOrder }));
    if (!parsedChecklist.length) return;
    inlineDescriptionVersion += 1;
    inlineDescriptionDraft.value = "";
    selectedTask.value = await store.update(latest, { description: "", checklist: parsedChecklist });
  }
  function addChecklistItem() {
    draft.checklistItems.push({ id: `new-${Date.now()}-${draft.checklistItems.length}`, title: "", completed: false });
  }
  function dragChecklistItem(index, event) {
    checklistDragIndex.value = index;
    event.dataTransfer?.setData("text/plain", String(index));
    if (event.dataTransfer) event.dataTransfer.effectAllowed = "move";
  }
  /** 行内 input / button 之间移动也会触发 dragleave，只有真正离开整行才清高亮，否则指示线一直闪 */
  function leaveEditChecklistRow(event) {
    const next = event.relatedTarget;
    if (next && event.currentTarget.contains(next)) return;
    checklistDropTarget.value = null;
  }
  function leaveDetailChecklistRow(event, index) {
    const next = event.relatedTarget;
    if (next && event.currentTarget.contains(next)) return;
    if (detailChecklistDropTarget.value === index) detailChecklistDropTarget.value = null;
  }
  function moveChecklistItem(from, offset) {
    const to = from + offset;
    if (to < 0 || to >= draft.checklistItems.length) return;
    draft.checklistItems = reorderChecklistItems(draft.checklistItems, from, to);
    checklistDropTarget.value = null;
  }
  function dropChecklistItem(target) {
    const from = checklistDragIndex.value;
    checklistDragIndex.value = null;
    checklistDropTarget.value = null;
    if (from === null || from === target) return;
    draft.checklistItems = reorderChecklistItems(draft.checklistItems, from, target);
  }
  function removeChecklistItem(index) {
    draft.checklistItems.splice(index, 1);
  }
  async function toggleChecklistItem(task, item) {
    // store.update 会把新数组写回同一份响应式数据，item.completed 可能被就地改掉，先记下原值再判断要不要响
    const wasCompleted = Boolean(item.completed);
    const checklist = (task.checklist || []).map((entry) => entry === item || entry.publicId === item.publicId ? { ...entry, completed: !entry.completed } : entry);
    const updated = await store.update(task, { checklist });
    if (!wasCompleted) playCompleteSound(localSettings.completeSound);
    if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
  }
  function closeDetailMoreOnOutsidePointer(event) {
    if (detailMoreOpen.value && !event.target.closest?.(".clone-detail-footer")) {
      detailMoreOpen.value = false;
      detailMoreSection.value = "";
    }
  }
  function closeDetailMore() {
    detailMoreOpen.value = false;
    detailMoreSection.value = "";
  }
  async function associateTaskParent() {
    closeDetailMore();
    if (!selectedTask.value && !selectedIds.size) return;
    detailParentQuery.value = "";
    detailParentPickerOpen.value = true;
  }
  function openBatchParentPicker() {
    if (!selectedIds.size || !batchParentCandidates.value.length) return;
    detailParentQuery.value = "";
    detailParentPickerOpen.value = true;
  }
  async function setDetailParent(parent) {
    if (selectedIds.size) {
      const targets = [...selectedTasks.value];
      if (!parent || !batchParentCandidates.value.some(item => item.publicId === parent.publicId)) return;
      try {
        for (const task of targets) await store.update(task, { parentId: parent.publicId });
        detailParentPickerOpen.value = false;
        message.success(`已将 ${targets.length} 项关联到主任务“${parent.title}”`);
      } catch (error) {
        message.error(error?.response?.data?.detail || error?.message || "批量关联主任务失败");
      }
      return;
    }
    const task = selectedTask.value;
    if (!task) return;
    try {
      selectedTask.value = await store.update(task, { parentId: parent?.publicId || null });
      detailParentPickerOpen.value = false;
      message.success(parent ? `已关联主任务“${parent.title}”` : "已取消主任务关联");
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || "关联主任务失败");
    }
  }
  async function pinDetailTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      selectedTask.value = await store.sortTask(task, 0);
      message.success("任务已置顶到当前清单和状态的首位");
    } catch (error) {
      message.error(error?.message || "任务置顶失败");
    }
  }
  async function abandonDetailTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task || task.status === "ABANDONED") return;
    try {
      await store.abandon(task);
      selectedTask.value = store.tasks.find(item => item.publicId === task.publicId) || null;
    } catch (error) {
      message.error(error?.message || "放弃任务失败");
    }
  }
  async function toggleDetailTaskTag(tag) {
    const task = selectedTask.value;
    if (!task || !tag) return;
    const tagIds = task.tagIds || [];
    try {
      const updated = await store.update(task, {
        tagIds: tagIds.includes(tag.publicId)
          ? tagIds.filter(id => id !== tag.publicId)
          : [...tagIds, tag.publicId],
      });
      selectedTask.value = updated;
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || "更新标签失败");
    }
  }
  function chooseDetailAttachment() {
    closeDetailMore();
    detailAttachmentInput.value?.click();
  }
  async function startDetailFocus(mode = "POMODORO", plannedMinutes = 0) {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      const payload = { taskId: task.publicId };
      // 正计时：plannedMinutes=0，后端不设计划结束时间，由用户手动完成
      if (mode === "COUNT_UP") payload.plannedMinutes = 0;
      else if (plannedMinutes > 0) payload.plannedMinutes = plannedMinutes;
      await focusStore.start(payload);
      await router.push("/tasks/focus");
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || "无法开始专注");
    }
  }
  // 预计番茄时长：输入 1-180 分钟后开始番茄专注
  const focusEstimateOpen = ref(false);
  const focusEstimateMinutes = ref(25);
  function startEstimatedFocus() {
    closeDetailMore();
    focusEstimateMinutes.value = Number(focusStore.settings?.focusMinutes) || 25;
    focusEstimateOpen.value = true;
  }
  async function confirmEstimatedFocus() {
    const minutes = Math.min(180, Math.max(1, Number(focusEstimateMinutes.value) || 25));
    focusEstimateOpen.value = false;
    await startDetailFocus("POMODORO", minutes);
  }
  async function moveDetailTaskFromMenu(list) {
    await moveDetailTaskToList(list);
    closeDetailMore();
  }
  // 导出弹窗：Markdown / 纯文本预览 + 复制 + 下载
  const exportDialogOpen = ref(false);
  const exportFormat = ref("markdown");
  const exportContent = computed(() => {
    const task = selectedTask.value;
    if (!task) return "";
    const checklist = (task.checklist || []).map(item => `${item.completed ? "[x]" : "[ ]"} ${item.title}`).join("\n");
    if (exportFormat.value === "text") {
      return [task.title, task.description || "", checklist].filter(Boolean).join("\n\n");
    }
    const markdownChecklist = (task.checklist || []).map(item => `- [${item.completed ? "x" : " "}] ${item.title}`).join("\n");
    return `# ${task.title}\n\n${task.description || ""}${markdownChecklist ? `\n\n${markdownChecklist}` : ""}\n`;
  });
  function openExportDialog() {
    closeDetailMore();
    exportDialogOpen.value = true;
  }
  async function copyExportContent() {
    try {
      await copyText(exportContent.value);
      message.success("已复制导出内容");
    } catch {
      message.error("复制失败，请手动选择内容复制");
    }
  }
  function downloadExportContent() {
    const task = selectedTask.value;
    if (!task) return;
    const extension = exportFormat.value === "text" ? "txt" : "md";
    const mimeType = exportFormat.value === "text" ? "text/plain;charset=utf-8" : "text/markdown;charset=utf-8";
    void downloadBlob(new Blob([exportContent.value], { type: mimeType }), `${String(task.title || "task").replace(/[\\/:*?"<>|]/g, "-")}.${extension}`);
  }
  // 保存为模板：应用内弹窗输入名称
  const taskTemplateDialogOpen = ref(false);
  const taskTemplateName = ref("");
  function openTaskTemplateDialog() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    taskTemplateName.value = task.title || "模板";
    taskTemplateDialogOpen.value = true;
  }
  function saveTaskTemplateFromDialog() {
    const task = selectedTask.value;
    const name = taskTemplateName.value.trim();
    if (!task || !name) return;
    const template = { id: uuid(), title: task.title, templateName: name, description: task.description || "", checklist: (task.checklist || []).map(item => item.title) };
    try {
      const templates = [...savedTaskTemplates.value, template];
      localStorage.setItem(taskTemplateStorageKey(), JSON.stringify(templates));
      savedTaskTemplates.value = templates;
      taskTemplateDialogOpen.value = false;
      message.success("已保存为模板");
    } catch {
      message.error("模板保存失败");
    }
  }
  // 任务/笔记动态：由更多菜单（或右键菜单）触发的浮层，不再展开详情下半区
  const activityPanelOpen = ref(false);
  const activityPanelTask = ref(null);
  const contextActivityTask = ref(null);
  async function openActivityPanel() {
    closeDetailMore();
    const target = contextActivityTask.value || selectedTask.value;
    contextActivityTask.value = null;
    if (!target) return;
    activityPanelTask.value = target;
    activityPanelOpen.value = true;
    await loadActivity(target);
  }
  async function showDetailActivity() {
    await openActivityPanel();
  }
  function taskTemplateStorageKey() {
    return `task-detail-templates:${store.accountScope || "anonymous"}`;
  }
  function loadSavedTaskTemplates() {
    try {
      const templates = JSON.parse(localStorage.getItem(taskTemplateStorageKey()) || "[]");
      savedTaskTemplates.value = Array.isArray(templates) ? templates : [];
    } catch {
      savedTaskTemplates.value = [];
    }
  }
  async function duplicateDetailTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      const copy = await store.create({
        ...task,
        title: `${task.title} 副本`,
        status: "OPEN",
        completedAt: null,
        abandonedAt: null,
        publicId: undefined,
      });
      selectedTask.value = copy;
      openDetail(copy);
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || "创建副本失败");
    }
  }
  async function copyDetailTaskLink() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      const url = new URL("/tasks/all", window.location.origin);
      url.searchParams.set("task", task.publicId);
      await copyText(url.href);
      message.success("任务链接已复制");
    } catch {
      message.warning("复制失败，请检查浏览器剪贴板权限");
    }
  }
  // 转换为笔记/任务：只切换条目级类型（itemKind），条目可留在任意类型清单
  async function convertDetailTaskToNoteNow() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      const updated = await store.update(task, { itemKind: "NOTE" });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
      message.success("已转换为笔记");
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "转换失败";
    }
  }
  async function convertDetailNoteToTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    try {
      const updated = await store.update(task, { itemKind: "TASK" });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
      message.success("已转换为任务");
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "转换失败";
    }
  }
  async function convertDetailTaskToNote(list) {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task || !list) return;
    try {
      selectedTask.value = await store.update(task, { listId: list.publicId, priority: "NONE" });
      message.success(`已转换并移动到笔记清单“${list.name}”`);
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || "转换为笔记失败");
    }
  }
  function exportDetailTask(format = "markdown") {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    const checklist = (task.checklist || []).map(item => `- [${item.completed ? "x" : " "}] ${item.title}`).join("\n");
    const markdown = `# ${task.title}\n\n${task.description || ""}${checklist ? `\n\n${checklist}` : ""}\n`;
    const content = format === "text"
      ? [task.title, task.description || "", (task.checklist || []).map(item => `${item.completed ? "[x]" : "[ ]"} ${item.title}`).join("\n")].filter(Boolean).join("\n\n")
      : markdown;
    const extension = format === "text" ? "txt" : "md";
    const mimeType = format === "text" ? "text/plain;charset=utf-8" : "text/markdown;charset=utf-8";
    void downloadBlob(new Blob([content], { type: mimeType }), `${task.title.replace(/[\\/:*?"<>|]/g, "-") || "task"}.${extension}`);
  }
  function openDetailTaskNote() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    const popup = window.open("", `task-note-${task.publicId}`, "popup,width=420,height=620,resizable=yes,scrollbars=yes");
    if (!popup) return message.warning("浏览器阻止了便签窗口，请允许弹窗后重试");
    popup.document.title = `${task.title} - 便签`;
    const style = popup.document.createElement("style");
    style.textContent = "body{margin:0;padding:24px;background:#f7f7f5;color:#242424;font:14px/1.65 system-ui,sans-serif}main{max-width:620px;margin:0 auto}h1{margin:0 0 18px;font-size:21px;line-height:1.35}article{white-space:pre-wrap;overflow-wrap:anywhere}ul{padding-left:22px}li{margin:6px 0}.meta{margin-top:22px;color:#777;font-size:12px}";
    const main = popup.document.createElement("main");
    const title = popup.document.createElement("h1");
    title.textContent = task.title;
    const body = popup.document.createElement("article");
    body.textContent = task.description || "";
    main.append(title, body);
    if (task.checklist?.length) {
      const list = popup.document.createElement("ul");
      for (const item of task.checklist) {
        const row = popup.document.createElement("li");
        row.textContent = `${item.completed ? "☑" : "☐"} ${item.title}`;
        list.append(row);
      }
      main.append(list);
    }
    const meta = popup.document.createElement("p");
    meta.className = "meta";
    meta.textContent = listName(task.listId);
    main.append(meta);
    popup.document.head.append(style);
    popup.document.body.replaceChildren(main);
    popup.focus();
  }
  function printDetailTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (!task) return;
    const printWindow = window.open("", "_blank");
    if (!printWindow) return message.warning("浏览器阻止了打印窗口，请允许弹窗后重试");
    printWindow.document.title = task.title;
    const heading = printWindow.document.createElement("h1");
    heading.textContent = task.title;
    const description = printWindow.document.createElement("pre");
    description.textContent = task.description || "";
    printWindow.document.body.replaceChildren(heading, description);
    printWindow.document.head.insertAdjacentHTML("beforeend", "<style>body{font:16px/1.6 system-ui,sans-serif;margin:40px}pre{font:inherit;white-space:pre-wrap}</style>");
    printWindow.document.close();
    window.setTimeout(() => {
      if (!printWindow.closed) {
        printWindow.focus();
        printWindow.print();
      }
    }, 180);
  }
  function deleteDetailTask() {
    const task = selectedTask.value;
    closeDetailMore();
    if (task) void deleteTask(task);
  }
  function openDetail(task) {
    if (!task) return;
    if (selectedTask.value && inlineDescriptionDraft.value !== (selectedTask.value.description || "")) {
      void saveInlineDescription().catch(() => {});
    }
    listActivityOpen.value = false;
    reminderLoadSequence += 1;
    closeAttributePopovers();
    Object.assign(quickReminder, { enabled: false, kind: "RELATIVE", offsetMinutes: 30, remindLocal: "", dailyUntilDone: false, reminder: null });
    selectedTask.value = task;
    closeDetailMore();
    inlineDescriptionDraft.value = task.description || "";
    inlineDescriptionError.value = "";
    editorOpen.value = false;
    inlineTitleEditing.value = false;
    detailChecklistEditingIndex.value = -1;
    detailRichToolbarOpen.value = false;
    detailSecondaryOpen.value = false;
    detailFieldsOpen.value = false;
    cancelDetailSubtask();
    commentComposerOpen.value = false;
    commentDraft.value = "";
    void loadActivity(task);
    void loadCollaboration(task);
  }
  async function openTaskIndicator(task, kind) {
    openDetail(task);
    await nextTick();
    if (kind === "repeat") {
      // 重复现在由日期浮层里的「重复」二级菜单配置：先开浮层，再让面板把这一项展开
      if (!datePopoverOpen.value) toggleDatePopover();
      detailDateMenu.value = "repeat";
      return;
    }
    if (kind === "focus") {
      document.querySelector('[aria-label="专注记录"].clone-detail-focus-summary')?.scrollIntoView({ block: "nearest", behavior: "smooth" });
      return;
    }
    if (kind === "attachments") {
      detailSecondaryOpen.value = true;
      await nextTick();
      const target = document.querySelector(".clone-collaboration-section[aria-label='附件']");
      target?.scrollIntoView({ block: "nearest", behavior: "smooth" });
      return;
    }
    const selector = kind === "checklist"
      ? '[aria-label="检查项"].clone-checklist-read'
      : kind === "subtasks"
        ? '[aria-label="子任务"].clone-detail-subtasks'
        : ".clone-detail-description-block";
    document.querySelector(selector)?.scrollIntoView({ block: "nearest", behavior: "smooth" });
  }
  function openTaskRow(task, event) {
    // 打开任务详情时先收起习惯详情，右栏只有一个主体
    habitPaneId.value = "";
    const anchorElement = event?.currentTarget;
    const rect = anchorElement?.getBoundingClientRect?.();
    const clickX = Number(event?.clientX);
    const clickY = Number(event?.clientY);
    boardDetailAnchor.value = rect ? {
      top: rect.top,
      right: rect.right,
      left: rect.left,
      clickX: clickX > 0 ? clickX : (rect.left + rect.right) / 2,
      clickY: clickY > 0 ? clickY : 0,
      centerX: clickX > 0 ? clickX : (rect.left + rect.right) / 2,
    } : null;
    openDetail(task);
    if (isMobileSidebar.value) {
      inlineRowTitleTaskId.value = "";
      return;
    }
    inlineRowTitleTaskId.value = task.publicId;
    inlineRowTitleDraft.value = task.title;
    void nextTick(() => {
      document.querySelector(".clone-task-content input")?.focus();
      window.requestAnimationFrame(() => {
        if (!anchorElement?.isConnected) return;
        const updatedRect = anchorElement.getBoundingClientRect();
        boardDetailAnchor.value = {
          top: updatedRect.top,
          right: updatedRect.right,
          left: updatedRect.left,
          clickX: clickX > 0 ? clickX : (updatedRect.left + updatedRect.right) / 2,
          clickY: clickY > 0 ? clickY : 0,
          centerX: clickX > 0 ? clickX : (updatedRect.left + updatedRect.right) / 2,
        };
      });
    });
  }

  function beginInlineTitleEdit() {
    inlineTitleDraft.value = selectedTask.value?.title || "";
    inlineTitleEditing.value = true;
  }
  function cancelInlineTitleEdit() {
    inlineTitleEditing.value = false;
    inlineTitleDraft.value = selectedTask.value?.title || "";
  }
  async function saveInlineTitle() {
    if (!inlineTitleEditing.value || inlineTitleSaving.value) return;
    const title = inlineTitleDraft.value.trim();
    if (!title || title === selectedTask.value?.title) return cancelInlineTitleEdit();
    inlineTitleSaving.value = true;
    try {
      selectedTask.value = await store.update(selectedTask.value, { title });
      inlineTitleEditing.value = false;
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "标题保存失败";
    } finally {
      inlineTitleSaving.value = false;
    }
  }
  function scheduleInlineDescriptionSave(value) {
    inlineDescriptionError.value = "";
    inlineDescriptionVersion += 1;
    if (inlineDescriptionTimer) clearTimeout(inlineDescriptionTimer);
    const task = selectedTask.value;
    inlineDescriptionTimer = setTimeout(() => {
      inlineDescriptionTimer = null;
      void persistInlineDescription(task, inlineDescriptionDraft.value).catch(() => {});
    }, 650);
  }
  async function persistInlineDescription(task, value) {
    if (!task?.publicId) return;
    inlineDescriptionQueuedMap.set(task.publicId, { taskId: task.publicId, value, version: inlineDescriptionVersion, fallback: task });
    if (inlineDescriptionSavePromise) return inlineDescriptionSavePromise;
    const promise = (async () => {
      while (inlineDescriptionQueuedMap.size) {
        const [firstKey, queued] = inlineDescriptionQueuedMap.entries().next().value;
        inlineDescriptionQueuedMap.delete(firstKey);
        const latest = store.tasks.find(item => item.publicId === queued.taskId) || queued.fallback;
        if (queued.value === (latest.description || "")) continue;
        try {
          const updated = await store.update(latest, { description: queued.value });
          if (selectedTask.value?.publicId === queued.taskId && inlineDescriptionVersion === queued.version) selectedTask.value = updated;
          if (selectedTask.value?.publicId === queued.taskId && inlineDescriptionVersion !== queued.version) {
            inlineDescriptionQueuedMap.set(queued.taskId, { taskId: queued.taskId, value: inlineDescriptionDraft.value, version: inlineDescriptionVersion, fallback: selectedTask.value });
          }
        } catch (error) {
          inlineDescriptionError.value = error?.response?.data?.detail || error?.message || "描述保存失败";
          throw error;
        }
      }
    })();
    inlineDescriptionSavePromise = promise;
    try {
      await promise;
      inlineDescriptionError.value = "";
    } finally {
      if (inlineDescriptionSavePromise === promise) inlineDescriptionSavePromise = null;
    }
  }
  function saveInlineDescription() {
    if (inlineDescriptionTimer) clearTimeout(inlineDescriptionTimer);
    inlineDescriptionTimer = null;
    return persistInlineDescription(selectedTask.value, inlineDescriptionDraft.value);
  }
  function holdInlineDescriptionSync() {
    if (!inlineDescriptionSyncHold) inlineDescriptionSyncHold = store.holdSync();
  }
  async function releaseInlineDescriptionSync() {
    try {
      await saveInlineDescription();
    } catch {
      return;
    }
    if (!inlineDescriptionSyncHold) return;
    store.releaseSyncHold(inlineDescriptionSyncHold);
    inlineDescriptionSyncHold = null;
  }
  function handleManualSync(event) {
    event.preventDefault();
    void (async () => {
      try {
        await saveInlineDescription();
        await store.syncNow();
      } catch (error) {
        inlineDescriptionError.value = error?.response?.data?.detail || error?.message || "描述保存失败，同步已暂停";
      }
    })().catch(() => {});
  }
  // 描述区「+」插入菜单：格式项调用编辑器命令，资源项触发附件/子任务/标签/关联任务
  const detailBlockMenuOpen = ref(false);
  const detailDescriptionEditor = ref(null);
  const detailLinkPickerOpen = ref(false);
  const detailLinkQuery = ref("");
  const detailLinkOptions = computed(() => {
    if (!detailLinkPickerOpen.value) return [];
    const keyword = detailLinkQuery.value.trim().toLowerCase();
    const candidates = store.tasks.filter(task => !task.deleted && task.publicId !== selectedTask.value?.publicId);
    const matched = keyword ? candidates.filter(task => String(task.title || "").toLowerCase().includes(keyword)) : candidates;
    return matched.slice(0, 20);
  });
  function toggleDetailBlockMenu() {
    detailBlockMenuOpen.value = !detailBlockMenuOpen.value;
    if (detailBlockMenuOpen.value) {
      detailLinkPickerOpen.value = false;
      detailLinkQuery.value = "";
    }
  }
  function insertDetailBlock(kind) {
    detailBlockMenuOpen.value = false;
    if (["heading1", "heading2", "heading3", "list", "ordered", "check", "quote", "divider"].includes(kind)) {
      // 先让编辑器获得焦点，否则块级命令在无选区时不生效（描述为空时点「+」插入标题会没反应）
      detailDescriptionEditor.value?.focusEditor();
      detailDescriptionEditor.value?.runToolbar(kind);
      return;
    }
    if (kind === "attachment") {
      detailAttachmentInput.value?.click();
      return;
    }
    if (kind === "subtask") {
      createSubtask(selectedTask.value);
      return;
    }
    if (kind === "tag") {
      if (!detailTagPickerOpen.value) toggleDetailTagPicker();
      return;
    }
    if (kind === "linkTask") {
      detailLinkQuery.value = "";
      detailLinkPickerOpen.value = true;
    }
  }
  function chooseDetailLinkTask(task) {
    const url = new URL("/tasks/all", window.location.origin);
    url.searchParams.set("task", task.publicId);
    detailDescriptionEditor.value?.insertLink(task.title || "未命名任务", url.href);
    detailLinkPickerOpen.value = false;
  }

  // 底部清单选择：搜索 + 点击移动
  const detailListPickerOpen = ref(false);
  const detailListQuery = ref("");
  const detailListOptions = computed(() => {
    const keyword = detailListQuery.value.trim().toLowerCase();
    const lists = activeLists.value;
    return keyword ? lists.filter(list => String(list.name || "").toLowerCase().includes(keyword)) : lists;
  });
  function toggleDetailListPicker() {
    detailListPickerOpen.value = !detailListPickerOpen.value;
    if (detailListPickerOpen.value) {
      detailListQuery.value = "";
      detailTagPickerOpen.value = false;
      detailBlockMenuOpen.value = false;
    }
  }
  async function moveDetailTaskToList(list) {
    const task = selectedTask.value;
    detailListPickerOpen.value = false;
    if (!task || list.publicId === task.listId) return;
    try {
      const updated = await store.update(task, { listId: list.publicId });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "移动清单失败";
    }
  }
  const detailTagPickerOpen = ref(false);
  const draftDetailTagIds = ref([]);
  const detailTagSaving = ref(false);
  function toggleDetailTagPicker() {
    detailTagPickerOpen.value = !detailTagPickerOpen.value;
    draftDetailTagIds.value = [...(selectedTask.value?.tagIds || [])];
  }
  function toggleDraftDetailTag(id, checked) {
    draftDetailTagIds.value = checked ? [...new Set([...draftDetailTagIds.value, id])] : draftDetailTagIds.value.filter(value => value !== id);
  }
  async function applyDetailTags() {
    const task = selectedTask.value;
    if (!task || detailTagSaving.value) return;
    detailTagSaving.value = true;
    try {
      const updated = await store.update(task, { tagIds: draftDetailTagIds.value });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
      detailTagPickerOpen.value = false;
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "标签保存失败";
    } finally {
      detailTagSaving.value = false;
    }
  }
  async function removeDetailTag(tagId) {
    const task = selectedTask.value;
    if (!task) return;
    try {
      const updated = await store.update(task, { tagIds: (task.tagIds || []).filter(id => id !== tagId) });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
      draftDetailTagIds.value = draftDetailTagIds.value.filter(id => id !== tagId);
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "移除标签失败";
    }
  }
  function beginDetailChecklistEdit(item, index) {
    detailChecklistEditingIndex.value = index;
    detailChecklistDraft.value = item.title || "";
    void nextTick(() => document.querySelector(`[data-checklist-index="${index}"] .clone-detail-checklist-title-input`)?.focus());
  }
  // 检查项：拖动排序 / 回车续建 / 删除
  const detailChecklistDraftOpen = ref(false);
  const detailChecklistNewDraft = ref("");
  const detailChecklistDraftInput = ref(null);
  const detailChecklistDragIndex = ref(null);
  const detailChecklistDropTarget = ref(null);
  let detailChecklistQueue = Promise.resolve();
  function enqueueDetailChecklistMutation(taskId, mutate) {
    const run = async () => {
      const current = store.getTaskById(taskId) || (selectedTask.value?.publicId === taskId ? selectedTask.value : null);
      if (!current) return;
      const checklist = mutate(current.checklist || []);
      if (!checklist) return;
      try {
        const updated = await store.update(current, { checklist: checklist.map((item, index) => ({ ...item, sortOrder: index })) });
        if (selectedTask.value?.publicId === taskId) selectedTask.value = updated;
      } catch (error) {
        store.error = error?.response?.data?.detail || error?.message || "检查项保存失败";
      }
    };
    detailChecklistQueue = detailChecklistQueue.then(run, run);
    return detailChecklistQueue;
  }
  async function applyDetailChecklist(checklist) {
    const task = selectedTask.value;
    if (!task) return;
    return enqueueDetailChecklistMutation(task.publicId, () => checklist);
  }
  function startDetailChecklistDrag(index, event) {
    detailChecklistDragIndex.value = index;
    event.dataTransfer?.setData("text/plain", String(index));
    if (event.dataTransfer) event.dataTransfer.effectAllowed = "move";
  }
  function dropDetailChecklist(target) {
    const from = detailChecklistDragIndex.value;
    detailChecklistDragIndex.value = null;
    detailChecklistDropTarget.value = null;
    const task = selectedTask.value;
    if (from === null || from === target || !task?.checklist) return;
    const next = [...task.checklist];
    const [moved] = next.splice(from, 1);
    next.splice(target, 0, moved);
    void applyDetailChecklist(next);
  }
  /** 详情检查项的点击式排序：和拖拽走同一条 applyDetailChecklist 写回路径 */
  function moveDetailChecklistItem(index, offset) {
    const task = selectedTask.value;
    if (!task?.checklist?.length) return;
    const next = moveChecklistItemBy(task.checklist, index, offset);
    if (next === task.checklist) return;
    void applyDetailChecklist(next);
  }
  async function removeDetailChecklistItem(task, index) {
    if (!task) return;
    if (selectedTask.value?.publicId !== task.publicId) return;
    const targetItem = task.checklist?.[index];
    await enqueueDetailChecklistMutation(task.publicId, (list) => {
      if (targetItem?.publicId) {
        return list.filter(item => item.publicId !== targetItem.publicId);
      }
      return list.filter((_, itemIndex) => itemIndex !== index);
    });
  }
  // 检查项提醒：行内闹钟按钮 → 小面板设置时间（检查项级提醒，后端定时扫描推送站内消息）
  const checklistReminderIndex = ref(-1);
  const checklistReminderDraft = ref("");
  const checklistReminderSaving = ref(false);
  function openChecklistReminder(item, index) {
    checklistReminderIndex.value = checklistReminderIndex.value === index ? -1 : index;
    checklistReminderDraft.value = checklistReminderLocalValue(item.remindAt);
  }
  function setChecklistReminderOffset(days) {
    const date = new Date();
    if (days === 0) date.setHours(date.getHours() + 1, 0, 0, 0);
    else { date.setDate(date.getDate() + 1); date.setHours(9, 0, 0, 0); }
    checklistReminderDraft.value = checklistReminderLocalValue(date.toISOString());
  }
  async function updateChecklistReminder(index, isoValue) {
    const task = selectedTask.value;
    if (!task?.checklist) return;
    checklistReminderSaving.value = true;
    try {
      const checklist = task.checklist.map((entry, entryIndex) => entryIndex === index ? { ...entry, remindAt: isoValue } : entry);
      await applyDetailChecklist(checklist);
      checklistReminderIndex.value = -1;
    } finally {
      checklistReminderSaving.value = false;
    }
  }
  async function saveChecklistReminder(item, index) {
    const value = checklistReminderDraft.value ? new Date(checklistReminderDraft.value) : null;
    if (!value || Number.isNaN(value.getTime())) {
      store.error = "请选择提醒时间";
      return;
    }
    await updateChecklistReminder(index, value.toISOString());
  }
  async function clearChecklistReminder(item, index) {
    checklistReminderDraft.value = "";
    await updateChecklistReminder(index, null);
  }
  function startDetailChecklistDraft() {
    detailChecklistDraftOpen.value = true;
    void nextTick(() => detailChecklistDraftInput.value?.focus());
  }
  function cancelDetailChecklistDraft() {
    detailChecklistNewDraft.value = "";
    detailChecklistDraftOpen.value = false;
  }
  async function submitDetailChecklistDraft() {
    const title = detailChecklistNewDraft.value.trim();
    const task = selectedTask.value;
    if (!task) return;
    if (!title) {
      detailChecklistDraftOpen.value = false;
      return;
    }
    detailChecklistNewDraft.value = "";
    detailChecklistDraftOpen.value = true;
    void nextTick(() => detailChecklistDraftInput.value?.focus());
    await enqueueDetailChecklistMutation(task.publicId, (list) => [
      ...list,
      { title, completed: false, sortOrder: list.length }
    ]);
  }
  // 编辑已有项按回车：保存后聚焦底部输入行，直接录入下一条
  async function saveDetailChecklistTitleAndNext(task, index) {
    await saveDetailChecklistTitle(task, index);
    startDetailChecklistDraft();
  }
  function cancelDetailChecklistEdit(item) {
    detailChecklistDraft.value = item.title || "";
    detailChecklistEditingIndex.value = -1;
  }
  async function saveDetailChecklistTitle(task, index) {
    if (detailChecklistEditingIndex.value !== index) return;
    task = store.tasks.find(item => item.publicId === task?.publicId) || task;
    const current = task?.checklist?.[index];
    const title = detailChecklistDraft.value.trim();
    detailChecklistEditingIndex.value = -1;
    if (!current || !title || title === current.title) {
      detailChecklistDraft.value = current?.title || "";
      return;
    }
    const checklist = task.checklist.map((item, itemIndex) => itemIndex === index ? { ...item, title } : item);
    try {
      const updated = await store.update(task, { checklist });
      if (selectedTask.value?.publicId === task.publicId) selectedTask.value = updated;
    } catch (error) {
      detailChecklistDraft.value = current.title || "";
      store.error = error?.response?.data?.detail || error?.message || "检查项保存失败";
    }
  }
  async function openEdit(task) {
    if (!task) return;
    if (selectedTask.value?.publicId === task.publicId && inlineDescriptionDraft.value !== (task.description || "")) {
      await saveInlineDescription();
    }
    reminderLoadSequence += 1;
    closeAttributePopovers();
    Object.assign(quickReminder, { enabled: false, kind: "RELATIVE", offsetMinutes: 30, remindLocal: "", dailyUntilDone: false, reminder: null });
    editing.value = task;
    selectedTask.value = task;
    Object.assign(draft, {
      title: task.title,
      description: task.description || "",
      listId: task.listId || store.inbox?.publicId || "",
      parentId: task.parentId || "",
      tagIds: [...(task.tagIds || [])],
      priority: task.priority || "NONE",
      durationMinutes: task.durationMinutes || 0,
      allDay: Boolean(task.allDay),
      startAt: toLocal(task.startAt),
      dueAt: toLocal(task.dueAt),
      rrule: [
        "",
        "FREQ=DAILY",
        "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "FREQ=WEEKLY",
        "FREQ=MONTHLY",
        "FREQ=YEARLY",
      ].includes(task.rrule || "")
        ? task.rrule || ""
        : "CUSTOM",
      customRrule: [
        "",
        "FREQ=DAILY",
        "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "FREQ=WEEKLY",
        "FREQ=MONTHLY",
        "FREQ=YEARLY",
      ].includes(task.rrule || "")
        ? ""
        : task.rrule || "",
      recurrenceAnchor: task.recurrenceAnchor || "DUE_DATE",
      reminderEnabled: false,
      reminderKind: "RELATIVE",
      reminderOffset: 30,
      remindLocal: "",
      dailyUntilDone: false,
      reminder: null,
      checklistText: (task.checklist || []).map((item) => item.title).join("\n"),
      checklistItems: (task.checklist || []).map((item, index) => ({ id: item.publicId || `item-${index}`, title: item.title || "", completed: Boolean(item.completed) })),
    });
    editorOpen.value = true;
    detailSecondaryOpen.value = false;
    commentComposerOpen.value = false;
    datePopoverOpen.value = false;
    repeatPopoverOpen.value = false;
    priorityPopoverOpen.value = false;
    void loadActivity(task);
    void loadCollaboration(task);
    const editLoadSeq = reminderLoadSequence;
    const editTaskId = task.publicId;
    if (store.online) {
      try {
        const reminders = await apiListTaskReminders(editTaskId);
        if (editLoadSeq !== reminderLoadSequence || editing.value?.publicId !== editTaskId) return;
        const reminder = reminders?.[0];
        if (reminder)
          Object.assign(draft, {
            reminderEnabled: true,
            reminderKind: reminder.kind,
            reminderOffset: reminder.offsetMinutes ?? 30,
            remindLocal: reminder.remindAt ? toLocal(reminder.remindAt) : "",
            dailyUntilDone: Boolean(reminder.dailyUntilDone),
            reminder,
          });
      } catch (error) {
        if (editLoadSeq === reminderLoadSequence && editing.value?.publicId === editTaskId) {
          store.error =
            error?.response?.data?.detail || error?.message || "提醒加载失败";
        }
      }
    }
  }
  function openCreate(parentId = "") {
    editing.value = null;
    selectedTask.value = {};
    resetCollaboration();
    Object.assign(draft, {
      title: "",
      description: "",
      listId: store.inbox?.publicId || "",
      parentId,
      tagIds: [],
      priority: "NONE",
      durationMinutes: 0,
      allDay: false,
      startAt: "",
      dueAt: "",
      rrule: "",
      customRrule: "",
      recurrenceAnchor: "DUE_DATE",
      reminderEnabled: false,
      reminderKind: "RELATIVE",
      reminderOffset: 30,
      remindLocal: "",
      dailyUntilDone: false,
      reminder: null,
      checklistText: "",
      checklistItems: [],
    });
    editorOpen.value = true;
    datePopoverOpen.value = false;
    repeatPopoverOpen.value = false;
    priorityPopoverOpen.value = false;
  }
  // 子任务：拖动排序 / 右键菜单 / 点击进入子任务详情
  const detailSubtaskDragIndex = ref(null);
  const detailSubtaskDropTarget = ref(null);
  const detailSubtaskOpenAfterCreate = ref(false);
  function startDetailSubtaskDrag(index, event) {
    detailSubtaskDragIndex.value = index;
    event.dataTransfer?.setData("text/plain", String(index));
    if (event.dataTransfer) event.dataTransfer.effectAllowed = "move";
  }
  async function dropDetailSubtask(target) {
    const from = detailSubtaskDragIndex.value;
    detailSubtaskDragIndex.value = null;
    detailSubtaskDropTarget.value = null;
    if (from === null || from === target) return;
    const children = [...detailSubtasks.value];
    if (!children[from]) return;
    const [moved] = children.splice(from, 1);
    children.splice(target, 0, moved);
    try {
      // 子任务是独立任务：按新顺序写回各自的 sortOrder（仅对变化的写库）
      for (let index = 0; index < children.length; index += 1) {
        if (Number(children[index].sortOrder || 0) !== index) await store.update(children[index], { sortOrder: index });
      }
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || "子任务排序失败";
    }
  }
  function createSubtask(task, options = {}) {
    if (!task) return;
    if (selectedTask.value?.publicId !== task.publicId) openDetail(task);
    detailMoreOpen.value = false;
    detailMoreSection.value = "";
    detailSubtaskDraft.value = "";
    detailSubtaskDraftOpen.value = true;
    detailSubtaskOpenAfterCreate.value = Boolean(options.openDetail);
    void nextTick(() => detailSubtaskInput.value?.focus());
  }
  function toggleDetailFields() {
    if (detailFieldsOpen.value) { detailFieldsOpen.value = false; return; }
    const task = selectedTask.value;
    if (!task) return;
    Object.assign(detailFieldsDraft, { listId: task.listId || store.inbox?.publicId || "", parentId: task.parentId || "", startAt: toLocal(task.startAt), durationMinutes: Number(task.durationMinutes) || 0, allDay: Boolean(task.allDay) });
    detailFieldsOpen.value = true;
  }
  async function saveDetailFields() {
    const task = selectedTask.value;
    if (!task || detailFieldsSaving.value) return;
    detailFieldsSaving.value = true;
    try {
      selectedTask.value = await store.update(task, { listId: detailFieldsDraft.listId, parentId: detailFieldsDraft.parentId || null, startAt: detailFieldsDraft.startAt ? new Date(detailFieldsDraft.startAt).toISOString() : "", durationMinutes: Number(detailFieldsDraft.durationMinutes) || 0, allDay: Boolean(detailFieldsDraft.allDay) });
      detailFieldsOpen.value = false;
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "任务字段保存失败"; }
    finally { detailFieldsSaving.value = false; }
  }
  function cancelDetailSubtask() { detailSubtaskDraftOpen.value = false; detailSubtaskDraft.value = ""; }
  async function saveDetailSubtask() {
    const parent = selectedTask.value;
    const title = detailSubtaskDraft.value.trim();
    if (!parent || !title || detailSubtaskSaving.value) return;
    detailSubtaskSaving.value = true;
    try {
      const created = await store.create({ title, listId: parent.listId || store.inbox?.publicId || "", parentId: parent.publicId });
      detailSubtaskDraftOpen.value = false;
      detailSubtaskDraft.value = "";
      message.success("子任务已添加");
      // 从中间栏右键「添加子任务」进入时，创建后直接打开该子任务的详情
      if (detailSubtaskOpenAfterCreate.value && created?.publicId) {
        detailSubtaskOpenAfterCreate.value = false;
        const fresh = store.tasks.find(item => item.publicId === created.publicId) || created;
        openDetail(fresh);
      }
    } catch (error) { store.error = error?.response?.data?.detail || error?.message || "子任务添加失败"; }
    finally { detailSubtaskSaving.value = false; }
  }
  function closeDetail() {
    if (selectedTask.value && inlineDescriptionDraft.value !== (selectedTask.value.description || "")) {
      void saveInlineDescription();
    }
    reminderLoadSequence += 1;
    listActivityOpen.value = false;
    bumpListActivityRequest();
    listActivityLoading.value = false;
    selectedTask.value = null;
    boardDetailAnchor.value = null;
    detailParentPickerOpen.value = false;
    editing.value = null;
    editorOpen.value = false;
    inlineTitleEditing.value = false;
    detailChecklistEditingIndex.value = -1;
    detailSecondaryOpen.value = false;
    commentComposerOpen.value = false;
    commentDraft.value = "";
    resetCollaboration();
    datePopoverOpen.value = false;
    repeatPopoverOpen.value = false;
    priorityPopoverOpen.value = false;
    if (isMobileSidebar.value) {
      inlineRowTitleTaskId.value = "";
      detailListPickerOpen.value = false;
      detailTagPickerOpen.value = false;
      detailBlockMenuOpen.value = false;
      detailLinkPickerOpen.value = false;
      closeDetailMore();
    }
  }
  // 详情栏/工具栏的浮层互斥：日期、表单里的重复下拉、优先级、插入菜单、父任务选择、页面菜单、清单选项
  // 注意：「提醒」「重复」是日期浮层内部的内嵌面板，不能进互斥组——否则一打开就会把宿主日期浮层关掉
  useExclusivePanels("workspace", [
    ["date", () => datePopoverOpen.value, value => (datePopoverOpen.value = value)],
    ["repeat", () => repeatPopoverOpen.value, value => (repeatPopoverOpen.value = value)],
    ["priority", () => priorityPopoverOpen.value, value => (priorityPopoverOpen.value = value)],
    ["detailBlock", () => detailBlockMenuOpen.value, value => (detailBlockMenuOpen.value = value)],
    ["detailParent", () => detailParentPickerOpen.value, value => (detailParentPickerOpen.value = value)],
    ["pageMore", () => moreOpen.value, value => (moreOpen.value = value)],
    ["listOptions", () => listOptionsOpen.value, value => (listOptionsOpen.value = value)]
  ]);

  function closeAttributePopovers() {
    datePopoverOpen.value = false;
    repeatPopoverOpen.value = false;
    priorityPopoverOpen.value = false;
  }
  // 换一条任务时把日期/优先级/重复浮层收掉，并 flush 上一条任务尚未落库的行内描述防抖
  watch(() => selectedTask.value?.publicId || "", (_nextId, prevId) => {
    closeAttributePopovers();
    if (inlineDescriptionTimer && prevId) {
      clearTimeout(inlineDescriptionTimer);
      inlineDescriptionTimer = null;
      const prevTask = store.tasks.find(item => item.publicId === prevId);
      if (prevTask) void persistInlineDescription(prevTask, inlineDescriptionDraft.value).catch(() => {});
    }
  });
  function closeAttributePopoversOnOutsidePointer(event) {
    // 日期/重复浮层整体（含浮层内的页签、日历、时间输入）都算「里面」，否则一点页签就自己关了。
    // .clone-quick-flyout 是日期面板里「提醒/重复/结束」的二级菜单，它被 teleport 到 body，
    // DOM 上已经不在 .clone-date-popover-shell 里，不放行就会「点个提醒选项整块浮层消失」。
    if (event.target.closest?.(".clone-toolbar-popover, .clone-date-popover-shell, .task-date-time-popover, .clone-quick-flyout, .clone-detail-tool[aria-label='设置日期'], .clone-detail-repeat-tool, .clone-detail-priority-tool")) return;
    closeAttributePopovers();
  }
  async function uploadAttachment(event) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file || !(editing.value || selectedTask.value)?.publicId) return;
    pendingAttachment.value = file;
    await uploadAttachmentFile(file);
  }
  async function uploadAttachmentFile(file) {
    const task = editing.value || selectedTask.value;
    if (!task?.publicId || !file) return;
    if (!store.online) {
      attachmentError.value = "当前离线，附件未上传；联网后可重试";
      return;
    }
    attachmentError.value = "";
    attachmentProgress.value = 1;
    try {
      await apiUploadTaskAttachment(task.publicId, file, (value) => { attachmentProgress.value = value; });
      pendingAttachment.value = null;
      await Promise.all([loadCollaboration(task), loadActivity(task)]);
    } catch (error) {
      attachmentError.value = error?.response?.data?.detail || error?.message || "上传附件失败";
    } finally {
      attachmentProgress.value = 0;
    }
  }
  async function retryAttachment() {
    await uploadAttachmentFile(pendingAttachment.value);
  }
  async function saveDetail() {
    if ((draft.reminderEnabled || draft.reminder) && !store.online) {
      store.error = "提醒需要联网保存";
      return;
    }
    const rrule =
      draft.rrule === "CUSTOM" ? draft.customRrule.trim() : draft.rrule;
    const payload = {
      title: draft.title.trim(),
      description: draft.description,
      listId: draft.listId,
      parentId: draft.parentId || "",
      tagIds: draft.tagIds,
      priority: draft.priority,
      startAt: draft.startAt ? new Date(draft.startAt).toISOString() : "",
      dueAt: draft.dueAt ? new Date(draft.dueAt).toISOString() : "",
      durationMinutes: Number(draft.durationMinutes) || 0,
      allDay: draft.allDay,
      timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      rrule,
      recurrenceAnchor: rrule ? draft.recurrenceAnchor : "",
      checklist: draft.checklistItems
        .map((item, index) => ({
          title: item.title.trim(),
          completed: Boolean(item.completed),
          sortOrder: index,
        }))
        .filter((item) => item.title),
    };
    try {
      const saved = editing.value
        ? await store.update(editing.value, payload)
        : await store.create(payload);
      if (draft.reminderEnabled || draft.reminder) {
        await store.syncNow();
        const serverTask =
          store.tasks.find((item) => item.publicId === saved.publicId) || saved;
        const reminder = {
          kind: draft.reminderKind,
          offsetMinutes:
            draft.reminderKind === "RELATIVE" ? draft.reminderOffset : null,
          remindAt:
            draft.reminderKind === "ABSOLUTE" && draft.remindLocal
              ? new Date(draft.remindLocal).toISOString()
              : null,
          channel: "IN_APP",
          dailyUntilDone: draft.dailyUntilDone,
        };
        if (draft.reminderEnabled) {
          if (draft.reminder)
            await apiUpdateTaskReminder(
              serverTask.publicId,
              draft.reminder.publicId,
              reminder,
              draft.reminder.revision,
            );
          else await apiCreateTaskReminder(serverTask.publicId, reminder);
        } else if (draft.reminder) {
          await apiDeleteTaskReminder(
            serverTask.publicId,
            draft.reminder.publicId,
            draft.reminder.revision,
          );
        }
      }
      selectedTask.value =
        store.tasks.find((item) => item.publicId === saved.publicId) || saved;
      editorOpen.value = false;
    } catch (error) {
      store.error =
        error?.response?.data?.detail || error?.message || "任务保存失败";
    }
  }

  function getDetailHistoryState() {
    return {
      armed: detailHistoryArmed,
      releasing: detailHistoryReleasing,
      reopen: detailHistoryReopen,
      ghostSkips: detailHistoryGhostSkips,
    };
  }

  function disposeDetailPane() {
    stopDetailResize();
    detailHistoryArmed = false;
    detailHistoryReleasing = false;
    detailHistoryReopen = false;
    if (inlineDescriptionSyncHold) {
      const token = inlineDescriptionSyncHold;
      inlineDescriptionSyncHold = null;
      void saveInlineDescription().catch(() => {}).finally(() => store.releaseSyncHold(token));
    }
  }

  return {
    abandonDetailTask,
    activityPanelOpen,
    activityPanelTask,
    addChecklistItem,
    applyDetailDatePanel,
    armDetailHistory,
    associateTaskParent,
    attributePopoverStyle,
    beginDetailChecklistEdit,
    beginInlineTitleEdit,
    cancelDetailChecklistDraft,
    cancelDetailChecklistEdit,
    cancelDetailSubtask,
    cancelInlineTitleEdit,
    checklistReminderDraft,
    checklistReminderIndex,
    checklistReminderSaving,
    chooseDetailAttachment,
    chooseDetailLinkTask,
    clearChecklistReminder,
    clearDetailDatePanel,
    closeAttributePopoversOnOutsidePointer,
    closeDetail,
    closeDetailMore,
    closeDetailMoreOnOutsidePointer,
    confirmEstimatedFocus,
    contextActivityTask,
    convertDetailNoteToTask,
    convertDetailTaskToNoteNow,
    copyDetailTaskLink,
    copyExportContent,
    createSubtask,
    deleteDetailTask,
    detailBlockMenuOpen,
    detailChecklistDraftInput,
    detailChecklistDraftOpen,
    detailChecklistDragIndex,
    detailChecklistDropTarget,
    detailChecklistNewDraft,
    detailDatePopoverStyle,
    detailDescriptionEditor,
    detailDueModel,
    detailHistoryArmed,
    detailHistoryReleasing,
    detailHistoryReopen,
    detailLinkOptions,
    detailLinkPickerOpen,
    detailLinkQuery,
    detailListOptions,
    detailListPickerOpen,
    detailListQuery,
    detailPanelAllDay,
    detailPanelAnchor,
    detailPanelDueAt,
    detailPanelReminder,
    detailPanelRrule,
    detailPanelStartAt,
    detailStartModel,
    detailSubtaskDragIndex,
    detailSubtaskDropTarget,
    disposeDetailPane,
    downloadExportContent,
    dragChecklistItem,
    dropChecklistItem,
    dropDetailChecklist,
    dropDetailSubtask,
    duplicateDetailTask,
    exportContent,
    exportDialogOpen,
    exportFormat,
    focusEstimateMinutes,
    focusEstimateOpen,
    getDetailHistoryState,
    handleManualSync,
    handleViewportPopoverLayout,
    holdInlineDescriptionSync,
    insertDetailBlock,
    leaveDetailChecklistRow,
    leaveEditChecklistRow,
    loadDetailWidth,
    loadSavedTaskTemplates,
    moveChecklistItem,
    moveDetailChecklistItem,
    moveDetailTaskFromMenu,
    moveDetailTaskToList,
    onDetailHistoryPopState,
    openActivityPanel,
    openBatchParentPicker,
    openChecklistReminder,
    openCreate,
    openDetail,
    openDetailTaskNote,
    openEdit,
    openExportDialog,
    openTaskIndicator,
    openTaskRow,
    openTaskTemplateDialog,
    pinDetailTask,
    printDetailTask,
    releaseDetailHistory,
    releaseInlineDescriptionSync,
    removeChecklistItem,
    removeDetailChecklistItem,
    removeDetailTag,
    resetDetailWidth,
    resizeDetailByKey,
    retryAttachment,
    saveChecklistReminder,
    saveDetail,
    saveDetailChecklistTitle,
    saveDetailChecklistTitleAndNext,
    saveDetailFields,
    saveDetailSubtask,
    saveInlineDescription,
    saveInlineTitle,
    saveTaskTemplateFromDialog,
    scheduleInlineDescriptionSave,
    setChecklistReminderOffset,
    setDetailParent,
    setTaskPriority,
    startDetailChecklistDraft,
    startDetailChecklistDrag,
    startDetailFocus,
    startDetailResize,
    startDetailSubtaskDrag,
    startEstimatedFocus,
    stopDetailResize,
    submitDetailChecklistDraft,
    taskTemplateDialogOpen,
    taskTemplateName,
    toggleChecklistItem,
    toggleDatePopover,
    toggleDescriptionChecklist,
    toggleDetailBlockMenu,
    toggleDetailFields,
    toggleDetailListPicker,
    toggleDetailTagPicker,
    detailTagPickerOpen,
    toggleDetailTaskTag,
    togglePriorityPopover,
    uploadAttachment
  };
}
