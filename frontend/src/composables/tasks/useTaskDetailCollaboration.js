import { ref } from 'vue'
import {
  apiCreateTaskComment,
  apiDeleteTaskAttachment,
  apiDeleteTaskComment,
  apiDownloadTaskAttachment,
  apiListTaskActivity,
  apiListTaskAttachments,
  apiListTaskComments,
  apiUpdateTaskComment
} from '../../../packages/api-client/src/index.js'

/**
 * 任务详情协作面板（活动流 / 评论 / 附件）状态与加载逻辑。
 * 使用单调递增请求版本号防止快速切换任务时旧响应覆盖新任务数据。
 */
export function useTaskDetailCollaboration({ store, getActiveTask }) {
  const activities = ref([])
  const activityLoading = ref(false)
  const comments = ref([])
  const attachments = ref([])
  const commentDraft = ref('')
  const commentEditDraft = ref('')
  const editingCommentId = ref('')
  const commentError = ref('')
  const attachmentError = ref('')
  const attachmentProgress = ref(0)
  const pendingAttachment = ref(null)

  let activityEpoch = 0
  let collaborationEpoch = 0

  function resetCollaboration() {
    activities.value = []
    activityLoading.value = false
    comments.value = []
    attachments.value = []
    commentDraft.value = ''
    commentEditDraft.value = ''
    editingCommentId.value = ''
    commentError.value = ''
    attachmentError.value = ''
    attachmentProgress.value = 0
    pendingAttachment.value = null
  }

  async function loadActivity(task) {
    const epoch = ++activityEpoch
    const taskId = task?.publicId
    if (!taskId || !store.online) {
      activities.value = []
      activityLoading.value = false
      return
    }
    activityLoading.value = true
    try {
      const res = await apiListTaskActivity(taskId, { size: 20 })
      if (epoch !== activityEpoch || getActiveTask()?.publicId !== taskId) return
      activities.value = res?.items || []
    } catch (error) {
      if (epoch !== activityEpoch) return
      store.error = error?.response?.data?.detail || error?.message || '活动记录加载失败'
    } finally {
      if (epoch === activityEpoch) activityLoading.value = false
    }
  }

  async function loadCollaboration(task) {
    const epoch = ++collaborationEpoch
    const taskId = task?.publicId
    comments.value = []
    attachments.value = []
    commentError.value = ''
    attachmentError.value = ''
    if (!taskId || !store.online) return
    const [commentResult, attachmentResult] = await Promise.allSettled([
      apiListTaskComments(taskId, { size: 50 }),
      apiListTaskAttachments(taskId)
    ])
    if (epoch !== collaborationEpoch || getActiveTask()?.publicId !== taskId) return
    if (commentResult.status === 'fulfilled') comments.value = commentResult.value?.items || []
    else commentError.value = commentResult.reason?.response?.data?.detail || commentResult.reason?.message || '评论加载失败'
    if (attachmentResult.status === 'fulfilled') attachments.value = attachmentResult.value || []
    else attachmentError.value = attachmentResult.reason?.response?.data?.detail || attachmentResult.reason?.message || '附件加载失败'
  }

  async function addComment() {
    const task = getActiveTask()
    if (!task || !commentDraft.value.trim()) return
    if (!store.online) {
      commentError.value = '评论需要联网保存'
      return
    }
    commentError.value = ''
    try {
      await apiCreateTaskComment(task.publicId, { bodyMarkdown: commentDraft.value.trim() })
      commentDraft.value = ''
      await Promise.all([loadCollaboration(task), loadActivity(task)])
    } catch (error) {
      commentError.value = error?.response?.data?.detail || error?.message || '发表评论失败'
    }
  }

  function startCommentEdit(comment) {
    editingCommentId.value = comment.publicId
    commentEditDraft.value = comment.bodyMarkdown || ''
  }

  function cancelCommentEdit() {
    editingCommentId.value = ''
    commentEditDraft.value = ''
  }

  async function saveComment(comment) {
    const task = getActiveTask()
    if (!task || !commentEditDraft.value.trim()) return
    if (!store.online) {
      commentError.value = '评论需要联网保存'
      return
    }
    commentError.value = ''
    try {
      await apiUpdateTaskComment(task.publicId, comment.publicId, { bodyMarkdown: commentEditDraft.value.trim() }, comment.revision)
      cancelCommentEdit()
      await Promise.all([loadCollaboration(task), loadActivity(task)])
    } catch (error) {
      commentError.value = error?.response?.data?.detail || error?.message || '保存评论失败'
    }
  }

  async function removeComment(comment) {
    const task = getActiveTask()
    if (!task || !window.confirm('删除这条评论？')) return
    if (!store.online) {
      commentError.value = '评论需要联网删除'
      return
    }
    try {
      await apiDeleteTaskComment(task.publicId, comment.publicId, comment.revision)
      await Promise.all([loadCollaboration(task), loadActivity(task)])
    } catch (error) {
      commentError.value = error?.response?.data?.detail || error?.message || '删除评论失败'
    }
  }

  async function downloadAttachment(file) {
    const task = getActiveTask()
    if (!task?.publicId) return
    try {
      const blob = await apiDownloadTaskAttachment(task.publicId, file.publicId)
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = file.fileName
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      attachmentError.value = error?.response?.data?.detail || error?.message || '下载附件失败'
    }
  }

  async function removeAttachment(file) {
    const task = getActiveTask()
    if (!task || !window.confirm(`删除附件“${file.fileName}”？`)) return
    if (!store.online) {
      attachmentError.value = '附件需要联网删除'
      return
    }
    try {
      await apiDeleteTaskAttachment(task.publicId, file.publicId, file.revision)
      await Promise.all([loadCollaboration(task), loadActivity(task)])
    } catch (error) {
      attachmentError.value = error?.response?.data?.detail || error?.message || '删除附件失败'
    }
  }

  return {
    activities,
    activityLoading,
    comments,
    attachments,
    commentDraft,
    commentEditDraft,
    editingCommentId,
    commentError,
    attachmentError,
    attachmentProgress,
    pendingAttachment,
    resetCollaboration,
    loadActivity,
    loadCollaboration,
    addComment,
    startCommentEdit,
    cancelCommentEdit,
    saveComment,
    removeComment,
    downloadAttachment,
    removeAttachment
  }
}
