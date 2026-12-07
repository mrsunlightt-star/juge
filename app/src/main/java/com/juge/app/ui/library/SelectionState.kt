package com.juge.app.ui.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 文库多选状态：只记账，不碰界面与数据库。
 *
 * 选中的是「当前筛选视图里的金句」。切换分类时不移除已选项——用户可能先选几首
 * 诗歌、再切到文学补选，最后一起归类；因此保留是刻意行为，退出选择模式才清空。
 * [active] 与 [selectedIds] 分开：全不选时仍停留在选择模式（还能继续点/全选），
 * 而不是一取消最后一个勾就整个工具条消失。
 */
@Stable
internal class SelectionState {
    var active: Boolean by mutableStateOf(false)
        private set

    var selectedIds: Set<Long> by mutableStateOf(emptySet())
        private set

    fun enter(initial: Long? = null) {
        active = true
        if (initial != null) selectedIds = selectedIds + initial
    }

    fun exit() {
        active = false
        selectedIds = emptySet()
    }

    fun toggle(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    /**
     * 全选/取消全选**当前可见列表**。
     *
     * 只动 visible 里的 id：用户在「全部」里全选不会顺带选走别的分类筛掉的条目，
     * 反之也不会把已选的其他分类项清掉。
     */
    fun toggleAll(visible: List<Long>) {
        selectedIds = if (visible.isNotEmpty() && visible.all { it in selectedIds }) {
            selectedIds - visible.toSet()
        } else {
            selectedIds + visible
        }
    }

    /** 数据库那边已经删掉/移走了，把它们从选中集里摘掉，避免计数与实际内容对不上 */
    fun retainExisting(existing: Collection<Long>) {
        val live = existing.toSet()
        val kept = selectedIds intersect live
        if (kept.size != selectedIds.size) selectedIds = kept
    }

    /** 进程重建前快照：序列化成「1|12,34,56」这样的短串，交给 rememberSaveable 存 */
    fun saveSnapshot(): String =
        "${if (active) 1 else 0}|${selectedIds.sorted().joinToString(",")}"

    /**
     * 进程重建后恢复。[raw] 为空或格式不对时回到默认的空状态——
     * 这里宁可丢一次多选，也不要因为一个坏字符串让首页起不来。
     */
    fun restore(raw: String?) {
        if (raw.isNullOrBlank()) {
            active = false
            selectedIds = emptySet()
            return
        }
        val parts = raw.split('|', limit = 2)
        // 没有分隔符 = 格式不认识（不是我们自己写出来的）：整体当作空，别猜
        if (parts.size != 2) {
            active = false
            selectedIds = emptySet()
            return
        }
        active = parts[0] == "1"
        selectedIds = parts[1].split(',').mapNotNull { it.toLongOrNull() }.toSet()
        if (!active) selectedIds = emptySet()
    }
}
