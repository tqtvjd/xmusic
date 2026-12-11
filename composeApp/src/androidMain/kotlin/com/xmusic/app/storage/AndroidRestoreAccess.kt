package com.xmusic.app.storage

import com.xmusic.app.sync.RestoreJournalEntry

/** 仅在 [lock] 内读写。磁盘回滚失败时，以恢复前的数据继续读取，并等候重启重试。 */
class AndroidRestoreAccess {
    internal val lock = Any()
    internal var blocked = false
    internal var old: RestoreJournalEntry? = null
    internal var snapshotInFlight = false
}
