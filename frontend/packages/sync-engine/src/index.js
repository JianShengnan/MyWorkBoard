const DEFAULT_DB = 'salary-tracker-sync-v2'
// 合并时超过这个条数才值得全表预读建索引；日常改一条任务只应点查那一两条
const BULK_MERGE_THRESHOLD = 200
const MAX_PUSH_BATCH_SIZE = 200
const DEFAULT_STORES = [
  'ledger-books',
  'ledger-accounts',
  'ledger-categories',
  'ledger-merchants',
  'ledger-members',
  'ledger-projects',
  'ledger-roles',
  'ledger-budgets',
  'ledger-transactions'
]

export class SyncEngine {
  constructor({ dbName = DEFAULT_DB, stores = DEFAULT_STORES, transport = {}, entityPrefix = 'ledger' } = {}) {
    this.dbName = dbName
    this.stores = stores
    this.transport = transport
    this.entityPrefix = entityPrefix
    this.memory = new Map([...stores, 'oplog', 'meta', 'conflicts', 'rejected'].map(store => [store, new Map()]))
    this.dbPromise = null
  }

  async open() {
    if (this.dbPromise) return this.dbPromise
    if (typeof indexedDB === 'undefined') return null
    const pendingPromise = new Promise((resolve, reject) => {
      const request = indexedDB.open(this.dbName, 3)
      request.onupgradeneeded = () => {
        const db = request.result
        const tx = request.transaction
        for (const store of [...this.stores, 'oplog', 'meta', 'conflicts', 'rejected']) {
          const objectStore = db.objectStoreNames.contains(store)
            ? tx.objectStore(store)
            : db.createObjectStore(store, { keyPath: 'key' })
          if (store !== 'meta' && !objectStore.indexNames.contains('by_book')) {
            objectStore.createIndex('by_book', 'bookId', { unique: false })
          }
        }
      }
      request.onblocked = () => reject(new Error('IndexedDB open blocked by another tab'))
      request.onsuccess = () => {
        const db = request.result
        db.onversionchange = () => {
          db.close?.()
          if (this.dbPromise === pendingPromise) this.dbPromise = null
        }
        resolve(db)
      }
      request.onerror = () => reject(request.error)
    }).catch(() => {
      if (this.dbPromise === pendingPromise) this.dbPromise = null
      return null
    })
    this.dbPromise = pendingPromise
    return pendingPromise
  }

  async close() {
    const db = await this.dbPromise
    db?.close?.()
    this.dbPromise = null
  }

  async put(entityType, value, options = {}) {
    const safeValue = cloneSerializable(value)
    const entityStore = this.storeName(entityType)
    const singularType = singular(entityType)
    const entityId = String(safeValue.id ?? randomId())
    const bookId = String(options.bookId || safeValue.bookId || (singularType === 'book' ? entityId : 'default'))
    const opId = options.opId || randomId()
    const now = new Date().toISOString()
    const record = {
      ...safeValue,
      id: entityId,
      bookId,
      key: entityKey(bookId, entityId),
      updatedAt: safeValue.updatedAt ?? now
    }
    const recordOp = options.recordOp !== false
    const db = await this.open()
    if (!db) {
      if (!this.memory.has(entityStore)) this.memory.set(entityStore, new Map())
      const entityMap = this.memory.get(entityStore)
      const oplogMap = this.memory.get('oplog')
      const pending = recordOp ? oplogMap.get(String(opId)) : null
      const previous = recordOp && !pending ? entityMap.get(record.key) : null
      const base = pending?.base ?? (previous ? stripLocal(previous) : null)
      entityMap.set(record.key, record)
      if (recordOp) {
        oplogMap.set(String(opId), {
          key: String(opId),
          id: opId,
          opId,
          bookId,
          entityType: singularType,
          entityId,
          operation: options.operation || 'UPSERT',
          baseRevision: Number(options.baseRevision ?? safeValue.revision ?? 0),
          base,
          payload: stripLocal(record),
          createdAt: pending?.createdAt || now,
          seq: pending?.seq ?? nextOplogSeq()
        })
      }
      return stripLocal(record)
    }
    if (!recordOp) {
      await new Promise((resolve, reject) => {
        const tx = db.transaction(entityStore, 'readwrite')
        tx.objectStore(entityStore).put(record)
        tx.oncomplete = () => resolve()
        tx.onerror = () => reject(tx.error)
        tx.onabort = () => reject(tx.error || new Error('IndexedDB transaction aborted'))
      })
      return stripLocal(record)
    }
    // 实体与 oplog 在同一 readwrite 事务中原子落库，避免进程中断导致两者不一致。
    await new Promise((resolve, reject) => {
      const tx = db.transaction([entityStore, 'oplog'], 'readwrite')
      const eStore = tx.objectStore(entityStore)
      const oStore = tx.objectStore('oplog')
      const writeBoth = base => {
        eStore.put(record)
        oStore.put({
          key: String(opId),
          id: opId,
          opId,
          bookId,
          entityType: singularType,
          entityId,
          operation: options.operation || 'UPSERT',
          baseRevision: Number(options.baseRevision ?? safeValue.revision ?? 0),
          base,
          payload: stripLocal(record),
          createdAt: pendingCreatedAt || now,
          seq: pendingSeq ?? nextOplogSeq()
        })
      }
      let pendingCreatedAt = ''
      let pendingSeq = null
      const opReq = oStore.get(String(opId))
      opReq.onsuccess = () => {
        const pending = opReq.result
        if (pending) {
          pendingCreatedAt = pending.createdAt || ''
          pendingSeq = pending.seq ?? null
          writeBoth(pending.base ?? null)
        } else {
          const prevReq = eStore.get(record.key)
          prevReq.onsuccess = () => writeBoth(prevReq.result ? stripLocal(prevReq.result) : null)
        }
      }
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error)
      tx.onabort = () => reject(tx.error || new Error('IndexedDB transaction aborted'))
    })
    return stripLocal(record)
  }

  async remove(entityType, id, options = {}) {
    const record = await this.get(entityType, id, { bookId: options.bookId })
    return this.put(entityType, {
      ...(record || { id: String(id), bookId: options.bookId }),
      deleted: true,
      deletedAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    }, {
      ...options,
      operation: 'DELETE',
      baseRevision: options.baseRevision ?? record?.revision ?? 0
    })
  }

  async get(entityType, id, { bookId } = {}) {
    if (bookId) return stripLocal(await this.read(this.storeName(entityType), entityKey(bookId, id)))
    const records = await this.readAll(this.storeName(entityType))
    return stripLocal(records.find(record => String(record.id) === String(id)))
  }

  async list(entityType, { bookId, includeDeleted = false, sort = true } = {}) {
    const store = this.storeName(entityType)
    const { rows, fresh } = bookId
      ? await this.readByBookWithOrigin(store, bookId)
      : await this.readAllWithOrigin(store)
    const filtered = []
    for (let i = 0; i < rows.length; i += 1) {
      const record = rows[i]
      if (!record) continue
      if (bookId && String(record.bookId) !== String(bookId)) continue
      if (!includeDeleted && record.deleted) continue
      filtered.push(fresh ? stripLocalFast(record) : stripLocal(record))
    }
    if (sort) filtered.sort(compareUpdatedAtDesc)
    return filtered
  }

  /**
   * 批量写入本地库（不记录 oplog），用于把服务端整批数据落到本地。
   * 逐条 put 时一万条任务就是一万个 IndexedDB 事务，实测能把首屏拖到数秒；
   * 这里按批共用一个事务，调用方按 500 条左右切分即可。
   */
  async putMany(entityType, values, { bookId } = {}) {
    const entityStore = this.storeName(entityType)
    const records = (values || []).map(value => {
      const safeValue = cloneSerializable(value)
      const entityId = String(safeValue.id ?? randomId())
      const scope = String(bookId || safeValue.bookId || 'default')
      return {
        ...safeValue,
        id: entityId,
        bookId: scope,
        key: entityKey(scope, entityId),
        updatedAt: safeValue.updatedAt ?? new Date().toISOString()
      }
    })
    if (!records.length) return []
    await this.writeMany(entityStore, records)
    return records
  }

  async replace(entityType, values, { bookId } = {}) {
    const store = this.storeName(entityType)
    const now = new Date().toISOString()
    const current = bookId ? await this.readByBook(store, bookId) : await this.readAll(store)
    const deleteKeys = current
      .filter(item => !bookId || String(item.bookId) === String(bookId))
      .map(item => String(item.key))
    const nextRecords = (values || []).map(value => {
      const safeValue = cloneSerializable(value)
      const entityId = String(safeValue.id ?? randomId())
      const scope = String(bookId || safeValue.bookId || (singular(entityType) === 'book' ? entityId : 'default'))
      return {
        ...safeValue,
        id: entityId,
        bookId: scope,
        key: entityKey(scope, entityId),
        updatedAt: safeValue.updatedAt ?? now
      }
    })
    const db = await this.open()
    if (!db) {
      if (!this.memory.has(store)) this.memory.set(store, new Map())
      const target = this.memory.get(store)
      for (const key of deleteKeys) target.delete(key)
      for (const record of nextRecords) target.set(record.key, record)
    } else if (deleteKeys.length || nextRecords.length) {
      await new Promise((resolve, reject) => {
        const tx = db.transaction(store, 'readwrite')
        const objectStore = tx.objectStore(store)
        for (const key of deleteKeys) objectStore.delete(key)
        for (const record of nextRecords) objectStore.put(record)
        tx.oncomplete = () => resolve()
        tx.onerror = () => reject(tx.error)
      })
    }
    return nextRecords
      .sort(compareUpdatedAtDesc)
      .map(record => (db ? stripLocalFast(record) : stripLocal(record)))
  }

  /**
   * 批量写入实体与对应 oplog（单次 IndexedDB 事务）。
   * 用于拖拽排序重平衡、批量编辑等，将 O(N) 个串行事务压缩为 1 个事务。
   */
  async putBatch(entityType, entries, { bookId, recordOp = true } = {}) {
    if (!entries?.length) return []
    const entityStore = this.storeName(entityType)
    const singularType = singular(entityType)
    const now = new Date().toISOString()
    const prepared = entries.map(entry => {
      const safeValue = cloneSerializable(entry.value)
      const entityId = String(safeValue.id ?? randomId())
      const scope = String(entry.bookId || bookId || safeValue.bookId || (singularType === 'book' ? entityId : 'default'))
      const opId = entry.opId || randomId()
      const record = {
        ...safeValue,
        id: entityId,
        bookId: scope,
        key: entityKey(scope, entityId),
        updatedAt: safeValue.updatedAt ?? now
      }
      return {
        record,
        entityId,
        scope,
        opId,
        operation: entry.operation || 'UPSERT',
        baseRevision: Number(entry.baseRevision ?? safeValue.revision ?? 0)
      }
    })

    const db = await this.open()
    if (!db) {
      if (!this.memory.has(entityStore)) this.memory.set(entityStore, new Map())
      const entityMap = this.memory.get(entityStore)
      const oplogMap = this.memory.get('oplog')
      for (const item of prepared) {
        const pending = recordOp ? oplogMap.get(String(item.opId)) : null
        const previous = recordOp && !pending ? entityMap.get(item.record.key) : null
        const base = pending?.base ?? (previous ? stripLocal(previous) : null)
        entityMap.set(item.record.key, item.record)
        if (recordOp) {
          oplogMap.set(String(item.opId), {
            key: String(item.opId),
            id: item.opId,
            opId: item.opId,
            bookId: item.scope,
            entityType: singularType,
            entityId: item.entityId,
            operation: item.operation,
            baseRevision: item.baseRevision,
            base,
            payload: stripLocal(item.record),
            createdAt: pending?.createdAt || now,
            seq: pending?.seq ?? nextOplogSeq()
          })
        }
      }
      return prepared.map(item => stripLocal(item.record))
    }

    const stores = recordOp ? [entityStore, 'oplog'] : [entityStore]
    await new Promise((resolve, reject) => {
      const tx = db.transaction(stores, 'readwrite')
      const eStore = tx.objectStore(entityStore)
      const oStore = recordOp ? tx.objectStore('oplog') : null
      for (const item of prepared) {
        if (!recordOp) {
          eStore.put(item.record)
          continue
        }
        const opReq = oStore.get(String(item.opId))
        opReq.onsuccess = () => {
          const pending = opReq.result
          const writeItem = base => {
            eStore.put(item.record)
            oStore.put({
              key: String(item.opId),
              id: item.opId,
              opId: item.opId,
              bookId: item.scope,
              entityType: singularType,
              entityId: item.entityId,
              operation: item.operation,
              baseRevision: item.baseRevision,
              base,
              payload: stripLocal(item.record),
              createdAt: pending?.createdAt || now,
              seq: pending?.seq ?? nextOplogSeq()
            })
          }
          if (pending) {
            writeItem(pending.base ?? null)
          } else {
            const prevReq = eStore.get(item.record.key)
            prevReq.onsuccess = () => writeItem(prevReq.result ? stripLocal(prevReq.result) : null)
          }
        }
      }
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error)
    })
    return prepared.map(item => stripLocal(item.record))
  }

  async pendingOperations(bookId) {
    const { rows, fresh } = bookId
      ? await this.readByBookWithOrigin('oplog', bookId)
      : await this.readAllWithOrigin('oplog')
    return rows
      .filter(item => !bookId || String(item.bookId) === String(bookId))
      .sort(compareOplogOrder)
      .map(item => (fresh ? stripLocalFast(item) : stripLocal(item)))
  }

  async conflicts(bookId) {
    const { rows, fresh } = bookId
      ? await this.readByBookWithOrigin('conflicts', bookId)
      : await this.readAllWithOrigin('conflicts')
    return rows
      .filter(item => !bookId || String(item.bookId) === String(bookId))
      .map(item => (fresh ? stripLocalFast(item) : stripLocal(item)))
  }

  async rejected(bookId) {
    const { rows, fresh } = bookId
      ? await this.readByBookWithOrigin('rejected', bookId)
      : await this.readAllWithOrigin('rejected')
    return rows
      .filter(item => !bookId || String(item.bookId) === String(bookId))
      .map(item => (fresh ? stripLocalFast(item) : stripLocal(item)))
  }

  async sync(bookId) {
    if (!bookId) throw new Error('bookId is required')
    let pushed = 0
    let rebuildAttempts = 0
    // 使用局部变量隔离并发 book 同步，避免相互覆盖 touchedKeys
    const touchedKeys = new Map()
    // 旧版本留下的存量冲突也先试着自动修复，能合的直接放回队列重推
    await this.rebaseStoredConflicts(bookId)
    let pending = await this.pendingOperations(bookId)
    // 冲突优先自动重推一次：把本地改动的字段合到服务端新版本上，多数「版本已变化」能被吃掉，
    // 用户不再看到冲突；真的同字段互相覆盖时才留冲突记录交给人工处理。
    while (pending.length && this.transport.push && rebuildAttempts < 3) {
      rebuildAttempts += 1
      let retried = false
      let fatalPushError = null
      for (let offset = 0; offset < pending.length; offset += MAX_PUSH_BATCH_SIZE) {
        const batch = pending.slice(offset, offset + MAX_PUSH_BATCH_SIZE)
        // 记录本轮发出时的操作快照：若请求飞行期间用户在本地又修改了同一实体（复用了同 opId），
        // 响应回来时绝不能把本地更新后的 oplog 删掉或用旧服务端实体覆盖最新本地数据。
        const sentSnapshots = new Map(batch.map(operation => [
          operation.opId,
          JSON.stringify({ operation: operation.operation, payload: operation.payload })
        ]))
        let response
        try {
          response = await this.transport.push(bookId, batch)
        } catch (error) {
          const status = error?.response?.status
          if (status === 400 || status === 422) {
            fatalPushError = error
            break
          }
          throw error
        }
        const byId = new Map(batch.map(operation => [operation.opId, operation]))
        for (const result of response?.results || []) {
          const operation = byId.get(result.opId)
          if (!operation) continue
          if (result.status === 'APPLIED' || result.status === 'DUPLICATE') {
            const currentOp = await this.read('oplog', operation.opId)
            const currentSnap = currentOp
              ? JSON.stringify({ operation: currentOp.operation, payload: currentOp.payload })
              : null
            const mutatedInFlight = Boolean(currentOp && currentSnap !== sentSnapshots.get(operation.opId))
            if (mutatedInFlight) {
              // 飞行期间本地有新改动：以新 opId + 服务端最新 revision 重排队列，保留本地最新实体不回弹
              const nextRevision = Number(result.entity?.revision ?? result.serverRevision ?? (Number(operation.baseRevision || 0) + 1))
              const nextOpId = randomId()
              const nextPayload = { ...(currentOp.payload || {}), revision: nextRevision }
              await this.removeStore('oplog', operation.opId)
              await this.removeStore('conflicts', operation.opId)
              await this.write('oplog', {
                ...currentOp,
                key: nextOpId,
                id: nextOpId,
                opId: nextOpId,
                baseRevision: nextRevision,
                base: result.entity ? this.flattenEntity(result.entity) : currentOp.base,
                payload: nextPayload
              })
              const entityStore = this.storeName(currentOp.entityType)
              const localEntity = await this.read(entityStore, entityKey(bookId, currentOp.entityId))
              if (localEntity) {
                await this.write(entityStore, { ...localEntity, revision: nextRevision })
              }
              retried = true
              pushed++
              continue
            }
            await this.removeStore('oplog', operation.opId)
            await this.removeStore('conflicts', operation.opId)
            if (result.entity) {
              // 服务端结果里若没带 entityType/entityId，用本地操作补齐，避免写错存储
              await this.mergeBatch([{
                ...result,
                entityType: result.entityType || operation.entityType,
                entityId: result.entityId || operation.entityId,
                operation: 'UPSERT',
                payload: result.entity
              }], bookId, new Map(), touchedKeys)
            }
            pushed++
          } else if (result.status === 'CONFLICT') {
            const rebase = await this.tryRebase(operation, result, bookId)
            if (rebase === 'retry') {
              retried = true
              continue
            }
            if (rebase === 'resolved') {
              pushed++
              continue
            }
            await this.write('conflicts', {
              key: operation.opId,
              id: operation.opId,
              bookId,
              operation,
              result,
              createdAt: new Date().toISOString()
            })
          } else if (result.status === 'FORBIDDEN' || result.status === 'REJECTED') {
            await this.write('rejected', {
              key: operation.opId,
              id: operation.opId,
              bookId,
              operation,
              result,
              createdAt: new Date().toISOString()
            })
            await this.removeStore('oplog', operation.opId)
            // 服务端拒绝或无权限时回滚本地乐观写入，避免 UI 永久残留无法同步的脏数据
            const entityStore = this.storeName(operation.entityType)
            const key = entityKey(bookId, operation.entityId)
            if (operation.base) {
              await this.write(entityStore, {
                ...operation.base,
                key,
                id: operation.entityId,
                bookId
              })
            } else {
              await this.removeStore(entityStore, key)
            }
            this.markTouched(entityStore, key, touchedKeys)
          }
        }
      }
      if (fatalPushError) throw fatalPushError
      if (!retried) break
      pending = await this.pendingOperations(bookId)
    }

    let pulled = 0
    let cursor = Number(await this.meta(`cursor:${bookId}`) || 0)
    if (this.transport.pull) {
      try {
        let hasMore = true
        const mergeCaches = new Map()
        while (hasMore) {
          const response = await this.transport.pull(bookId, cursor)
          const operations = response?.operations || []
          await this.mergeBatch(operations, bookId, mergeCaches, touchedKeys)
          for (const operation of operations) {
            cursor = Math.max(cursor, Number(operation.cursor || 0))
            pulled++
          }
          cursor = Math.max(cursor, Number(response?.cursor || 0))
          hasMore = Boolean(response?.hasMore)
        }
        await this.setMeta(`cursor:${bookId}`, cursor)
      } catch (error) {
        if (error?.response?.status !== 410 && error?.code !== 'SYNC_RESET_REQUIRED') throw error
        await this.resetBook(bookId)
        await this.setMeta(`cursor:${bookId}`, 0)
        return {
          pushed,
          pulled,
          cursor: 0,
          resetRequired: true,
          pending: (await this.pendingOperations(bookId)).length
        }
      }
    }
    const changed = {}
    for (const [store, keys] of touchedKeys.entries()) changed[store] = [...keys]
    return {
      pushed,
      pulled,
      cursor,
      changed,
      pending: (await this.pendingOperations(bookId)).length,
      conflicts: (await this.conflicts(bookId)).length,
      rejected: (await this.rejected(bookId)).length
    }
  }

  async merge(operation, bookId = operation.bookId) {
    return (await this.mergeBatch([operation], bookId))[0]
  }

  async mergeBatch(operations, bookId, caches = new Map(), touchedKeys = null) {
    const groups = new Map()
    const results = new Array(operations.length)
    operations.forEach((operation, index) => {
      const store = this.storeName(operation.entityType || 'transaction')
      if (!groups.has(store)) groups.set(store, [])
      groups.get(store).push({ operation, index })
    })
    await Promise.all([...groups.entries()].map(async ([store, entries]) => {
      let cache = caches.get(store)
      if (!cache) {
        cache = new Map()
        caches.set(store, cache)
      }
      // 日常同步通常只有一两条操作（改个标题、勾个完成）。以前无论几条都要把整个
      // store 全表读进内存建索引——任务上万条时，单这一项每次同步就是几百毫秒。
      // 少量操作按 key 点查；只有大批量（首屏灌库、冲突重放）才全表预读。
      const bulk = entries.length >= BULK_MERGE_THRESHOLD
      if (bulk && !cache.size) {
        for (const record of await this.readAll(store)) cache.set(String(record.key), record)
      }
      const writes = new Map()
      const purged = new Set()
      for (const { operation, index } of entries) {
        const entityId = String(operation.entityId ?? operation.payload?.id)
        const scope = String(bookId || operation.bookId || operation.payload?.bookId || 'default')
        const key = entityKey(scope, entityId)
        let current = cache.get(key)
        if (current === undefined && !bulk) {
          current = await this.read(store, key)
          if (current !== undefined) cache.set(key, current)
        }
        const incoming = {
          ...(operation.payload || {}),
          ...(this.entityPrefix === 'task' ? operation.payload?.extra || {} : {}),
          id: entityId,
          bookId: scope,
          key
        }
        // 服务端 oplog 快照是投影，可能缺字段（任务实体就没有 createdAt / abandonedAt /
        // itemKind）。整条覆盖会让本地实体变成残缺对象——排序兜底字段一丢，刚编辑过的
        // 任务就会跳到列表最前面。这里以本地已有值为底，服务端下发的字段覆盖上去。
        const payload = current ? { ...stripLocal(current), ...incoming } : incoming
        if (operation.operation === 'PURGE') {
          cache.delete(payload.key)
          writes.delete(payload.key)
          purged.add(payload.key)
          await this.removeStore(store, payload.key)
          results[index] = null
          continue
        }
        if (current && Number(current.revision || 0) > Number(payload.revision || 0)) {
          results[index] = stripLocal(current)
          continue
        }
        if (operation.operation === 'DELETE' || payload.deleted) payload.deleted = true
        cache.set(payload.key, payload)
        writes.set(payload.key, payload)
        results[index] = stripLocal(payload)
      }
      await this.writeMany(store, [...writes.values()])
      // 记录本轮真正落库的 key：调用方据此做增量刷新，不必把整库重读重排一遍
      for (const key of [...writes.keys(), ...purged]) this.markTouched(store, key, touchedKeys)
    }))
    return results
  }

  markTouched(store, key, targetMap = null) {
    if (!store || key === undefined || key === null) return
    const touched = targetMap || this.touchedKeys || (this.touchedKeys = new Map())
    let touchedStore = touched.get(store)
    if (!touchedStore) {
      touchedStore = new Set()
      touched.set(store, touchedStore)
    }
    touchedStore.add(String(key))
  }

  /**
   * 冲突自动修复：服务端版本变了，但本地改动和服务端改动不落在同一批字段上时，
   * 直接把本地改动的字段合到服务端最新版本、用新 revision 重推，不再打扰用户。
   * 返回 'retry' 表示已改写 oplog（下次 push 会重试），'resolved' 表示已采纳服务端并清理，
   * false 表示只能留冲突。
   */
  async tryRebase(operation, result, bookId) {
    const server = result?.serverEntity
    const serverRevision = Number(result?.serverRevision ?? server?.revision ?? 0)
    if (!server || !serverRevision) return false
    if (operation.operation === 'DELETE') {
      // 删除是意图明确的整体操作，直接把基线挪到服务端最新版本再删一次即可
      await this.write('oplog', { ...operation, baseRevision: serverRevision })
      return 'retry'
    }
    const local = operation.payload || {}
    if (!local || !Object.keys(local).length) return false
    const serverFlat = this.flattenEntity(server)
    const merged = rebasePayload(operation.base || null, local, serverFlat)
    if (!merged) return false
    if (!merged.touched) {
      // 本地没有实质改动，只是拿着旧 revision：直接采纳服务端版本，不再重推
      await this.put(operation.entityType, { ...serverFlat, bookId: operation.bookId }, {
        bookId: operation.bookId,
        recordOp: false
      })
      await this.removeStore('oplog', operation.opId)
      return 'resolved'
    }
    const payload = { ...merged.merged, id: operation.entityId, revision: serverRevision }
    await this.put(operation.entityType, { ...payload, bookId: operation.bookId }, {
      bookId: operation.bookId,
      recordOp: false
    })
    await this.write('oplog', { ...operation, payload, baseRevision: serverRevision })
    return 'retry'
  }

  /** 服务端实体在任务域是「扁平字段 + extra」，统一摊平成一份便于逐字段比较 */
  flattenEntity(entity) {
    if (!entity) return {}
    if (this.entityPrefix === 'task' && entity.extra && typeof entity.extra === 'object') {
      return { ...entity, ...entity.extra }
    }
    return { ...entity }
  }

  /** 把库里已经存在的冲突挨个尝试自动合并，能合的直接回到待推送队列 */
  async rebaseStoredConflicts(bookId) {
    const stored = await this.conflicts(bookId)
    for (const conflict of stored) {
      const operation = conflict.operation
      if (!operation?.opId) continue
      try {
        const rebase = await this.tryRebase(operation, conflict.result, conflict.bookId || bookId)
        if (rebase) await this.removeStore('conflicts', operation.opId)
      } catch {
        // 合不了就保留，交给用户按原有流程处理
      }
    }
  }

  async resolveConflict(opId, strategy, mergedPayload) {
    const conflict = await this.read('conflicts', String(opId))
    if (!conflict) return null
    const original = conflict.operation
    const pending = await this.read('oplog', String(opId))
    const operation = pending || original
    const server = conflict.result?.serverEntity
    const serverRevision = Number(conflict.result?.serverRevision ?? server?.revision ?? 0)
    if (strategy === 'server') {
      if (server) {
        await this.put(operation.entityType, {
          ...server,
          ...(this.entityPrefix === 'task' ? server.extra || {} : {}),
          id: operation.entityId,
          revision: serverRevision
        }, {
          bookId: conflict.bookId,
          recordOp: false
        })
      }
      await this.removeStore('oplog', opId)
    } else {
      const localPayload = operation.payload || original.payload || {}
      const payload = strategy === 'merged'
        ? { ...server, ...(this.entityPrefix === 'task' ? server?.extra || {} : {}), ...mergedPayload }
        : { ...server, ...(this.entityPrefix === 'task' ? server?.extra || {} : {}), ...localPayload }
      payload.id = operation.entityId
      if (serverRevision) payload.revision = serverRevision
      if (server) {
        await this.put(operation.entityType, payload, {
          bookId: conflict.bookId,
          recordOp: false
        })
      }
      await this.write('oplog', {
        ...operation,
        key: operation.opId,
        payload,
        baseRevision: serverRevision
      })
    }
    await this.removeStore('conflicts', opId)
    return true
  }

  async resetBook(bookId) {
    const db = await this.open()
    const targetBook = String(bookId)
    for (const store of this.stores) {
      const records = await this.readByBook(store, targetBook)
      const keys = records
        .filter(item => String(item.bookId) === targetBook)
        .map(item => String(item.key))
      if (!keys.length) continue
      if (!db) {
        const mem = this.memory.get(store)
        if (mem) for (const key of keys) mem.delete(key)
        continue
      }
      await new Promise((resolve, reject) => {
        const tx = db.transaction(store, 'readwrite')
        const objectStore = tx.objectStore(store)
        for (const key of keys) objectStore.delete(key)
        tx.oncomplete = () => resolve()
        tx.onerror = () => reject(tx.error)
      })
    }
  }

  async exportRejected(bookId) {
    const rejected = await this.rejected(bookId)
    return JSON.stringify({
      exportedAt: new Date().toISOString(),
      bookId,
      operations: rejected.map(item => item.operation),
      rejections: rejected.map(item => ({
        opId: item.operation?.opId || item.id,
        entityType: item.operation?.entityType,
        entityId: item.operation?.entityId,
        status: item.result?.status || 'REJECTED',
        message: item.result?.message || '',
        operation: item.operation
      }))
    }, null, 2)
  }

  storeName(entityType) {
    const normalized = singular(entityType)
    if (this.entityPrefix === 'task') {
      if (normalized === 'task-list') return 'task-lists'
      if (normalized === 'task-tag') return 'task-tags'
      if (normalized === 'habit') return 'habits'
      if (normalized === 'habit-checkin') return 'habit-checkins'
      if (normalized === 'countdown') return 'countdowns'
      return 'tasks'
    }
    if (normalized === 'category') return 'ledger-categories'
    return `ledger-${normalized}s`
  }

  async meta(key) {
    return (await this.read('meta', String(key)))?.value
  }

  async setMeta(key, value) {
    return this.write('meta', { key: String(key), id: String(key), value })
  }

  async read(store, key) {
    const db = await this.open()
    if (!db) return this.memory.get(store)?.get(String(key))
    return new Promise(resolve => {
      const request = db.transaction(store, 'readonly').objectStore(store).get(String(key))
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => resolve(undefined)
    })
  }

  async readAll(store) {
    return (await this.readAllWithOrigin(store)).rows
  }

  async readAllWithOrigin(store) {
    const db = await this.open()
    if (!db) return { rows: [...(this.memory.get(store)?.values() || [])], fresh: false }
    return new Promise(resolve => {
      const request = db.transaction(store, 'readonly').objectStore(store).getAll()
      request.onsuccess = () => resolve({ rows: request.result || [], fresh: true })
      request.onerror = () => resolve({ rows: [], fresh: true })
    })
  }

  async readByBook(store, bookId) {
    return (await this.readByBookWithOrigin(store, bookId)).rows
  }

  async readByBookWithOrigin(store, bookId) {
    const db = await this.open()
    const targetBook = String(bookId)
    if (!db) {
      const rows = []
      const map = this.memory.get(store)
      if (map) {
        for (const item of map.values()) {
          if (String(item.bookId) === targetBook) rows.push(item)
        }
      }
      return { rows, fresh: false }
    }
    return new Promise(resolve => {
      const objectStore = db.transaction(store, 'readonly').objectStore(store)
      const request = objectStore.indexNames.contains('by_book')
        ? objectStore.index('by_book').getAll(targetBook)
        : objectStore.getAll()
      request.onsuccess = () => resolve({ rows: request.result || [], fresh: true })
      request.onerror = () => resolve({ rows: [], fresh: true })
    })
  }

  async write(store, value) {
    const safeValue = cloneSerializable(value)
    const record = { ...safeValue, key: String(safeValue.key ?? safeValue.id) }
    const db = await this.open()
    if (!db) {
      if (!this.memory.has(store)) this.memory.set(store, new Map())
      this.memory.get(store).set(record.key, record)
      return record
    }
    return new Promise((resolve, reject) => {
      const tx = db.transaction(store, 'readwrite')
      tx.objectStore(store).put(record)
      tx.oncomplete = () => resolve(record)
      tx.onerror = () => reject(tx.error)
    })
  }

  /** 一个事务写多条记录，减少 IndexedDB 的事务提交次数。 */
  async writeMany(store, records) {
    if (!records?.length) return []
    const safeRecords = records.map(value => ({
      ...cloneSerializable(value),
      key: String(value.key ?? value.id)
    }))
    const db = await this.open()
    if (!db) {
      if (!this.memory.has(store)) this.memory.set(store, new Map())
      const target = this.memory.get(store)
      for (const record of safeRecords) target.set(record.key, record)
      return safeRecords
    }
    return new Promise((resolve, reject) => {
      const tx = db.transaction(store, 'readwrite')
      const objectStore = tx.objectStore(store)
      for (const record of safeRecords) objectStore.put(record)
      tx.oncomplete = () => resolve(safeRecords)
      tx.onerror = () => reject(tx.error)
    })
  }

  async removeStore(store, key) {
    const db = await this.open()
    if (!db) {
      this.memory.get(store)?.delete(String(key))
      return
    }
    return new Promise((resolve, reject) => {
      const tx = db.transaction(store, 'readwrite')
      tx.objectStore(store).delete(String(key))
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error)
      tx.onabort = () => reject(tx.error || new Error('IndexedDB transaction aborted'))
    })
  }
}

function singular(entityType) {
  let value = String(entityType || '').replace(/^ledger-/, '').toLowerCase()
  if (value.endsWith('ies')) return `${value.slice(0, -3)}y`
  if (value.endsWith('s')) value = value.slice(0, -1)
  return value
}

function entityKey(bookId, id) {
  return `${bookId}:${id}`
}

/** 合并时忽略的元字段：它们由引擎/服务端自己维护 */
const META_FIELDS = new Set(['id', 'key', 'bookId', 'updatedAt', 'revision', 'deleted', 'deletedAt'])

function sameValue(left, right) {
  if (left === right) return true
  if (left == null || right == null) return left == null && right == null
  if (typeof left !== 'object' || typeof right !== 'object') return false
  return JSON.stringify(left) === JSON.stringify(right)
}

/**
 * 三段合并：base=上次与服务端对齐的状态，local=本地快照，server=服务端新版本。
 * 只把本地真正改过、且服务端没动过的字段写回；两边都改了同一个字段就放弃（返回 null）。
 * 返回 { merged, touched }，touched=0 表示本地其实什么也没改（只是 revision 过期）。
 */
function rebasePayload(base, local, server) {
  if (!base || !server) return null
  const merged = { ...server }
  let touched = 0
  for (const [key, value] of Object.entries(local)) {
    if (META_FIELDS.has(key)) continue
    if (sameValue(value, base[key])) continue
    // 服务端把这个字段改成了第三个值 → 真冲突，交给人工
    if (!sameValue(server[key], base[key]) && !sameValue(server[key], value)) return null
    merged[key] = value
    touched += 1
  }
  return { merged, touched }
}

function compareUpdatedAtDesc(left, right) {
  const a = String(left?.updatedAt || '')
  const b = String(right?.updatedAt || '')
  return b < a ? -1 : b > a ? 1 : 0
}

function stripLocalFast(value) {
  if (!value) return value
  const { key: _key, ...rest } = value
  return rest
}

function stripLocal(value) {
  if (!value) return value
  const result = cloneSerializable(value)
  delete result.key
  return result
}

function cloneSerializable(value, seen = new WeakMap()) {
  if (value === null || value === undefined) return value
  if (typeof value === 'function' || typeof value === 'symbol') return undefined
  if (typeof value !== 'object') return value
  if (value instanceof Date) return value.toISOString()
  if (seen.has(value)) return seen.get(value)
  const result = Array.isArray(value) ? [] : {}
  seen.set(value, result)
  for (const [key, child] of Object.entries(value)) {
    const cloned = cloneSerializable(child, seen)
    if (cloned !== undefined) result[key] = cloned
  }
  return result
}

let oplogSequence = 0

function nextOplogSeq() {
  oplogSequence += 1
  return oplogSequence
}

function compareOplogOrder(left, right) {
  const leftTime = String(left?.createdAt || '')
  const rightTime = String(right?.createdAt || '')
  if (leftTime !== rightTime) return leftTime < rightTime ? -1 : 1
  return Number(left?.seq || 0) - Number(right?.seq || 0)
}

function randomId() {
  // 可选链调用：纯 HTTP 下 crypto.randomUUID 不存在，返回 undefined 后走兜底；
  // 若直接调用（不加可选链）会在非安全上下文抛 TypeError。
  return globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random().toString(16).slice(2)}`
}

export function createLedgerSyncEngine(options = {}) {
  if ('transport' in options || 'dbName' in options || 'stores' in options) return new SyncEngine(options)
  return new SyncEngine({ transport: options })
}

export function createTaskSyncEngine(options = {}) {
  return new SyncEngine({
    dbName: options.dbName || 'salary-tracker-task-sync:anonymous',
    stores: options.stores || ['task-lists', 'task-tags', 'tasks', 'habits', 'habit-checkins', 'countdowns'],
    transport: options.transport || {},
    entityPrefix: 'task'
  })
}
