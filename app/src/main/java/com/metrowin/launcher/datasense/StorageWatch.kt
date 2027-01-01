package com.metrowin.launcher.datasense

import android.content.Context
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.files.FilesSupport
import java.time.YearMonth

/** The notices about the storage and the clean that runs by itself, all off until the user turns them on; called by the hourly job. */
internal object StorageWatch {
    const val LOW = "st_low_alert"
    const val LOW_GB = "st_low_gb"
    const val TRASH = "st_trash_alert"
    const val MONTHLY = "st_monthly"
    const val AUTO = "st_auto"
    private const val TRASH_BIG = 1_000_000_000L
    private const val AUTO_DAYS = 7

    fun on(context: Context): Boolean = listOf(LOW, TRASH, MONTHLY, AUTO).any { StorageStore.flag(context, it) }

    /** Whether to tell now and whether the matter is still to be remembered: told once, and again only after it got better. */
    fun edge(bad: Boolean, told: Boolean): Pair<Boolean, Boolean> = (bad && !told) to bad

    fun run(context: Context) {
        if (StorageStore.flag(context, AUTO)) {
            // Only what is safe to lose: the old trash and the caches of MetroWin.
            val day = java.time.LocalDate.now().toEpochDay().toInt()
            if (day - StorageStore.int(context, "st_auto_day", 0) >= 1) {
                StorageStore.setInt(context, "st_auto_day", day)
                runCatching { FilesSupport.trash(context).purgeOld(AUTO_DAYS) }
                listOf(OwnCache.Store, OwnCache.Maps).forEach { runCatching { StorageStore.clearCache(context, it) } }
            }
        }
        val free = StorageInfo.read()?.freeBytes ?: return
        if (StorageStore.flag(context, LOW)) {
            once(context, "st_low_told", free < StorageStore.int(context, LOW_GB, 3) * 1_000_000_000L, 0x5301, context.getString(R.string.stg_low_title), context.getString(R.string.stg_low_text, bytes(free)))
        }
        if (StorageStore.flag(context, TRASH)) {
            val trash = StorageStore.trashBytes(context)
            once(context, "st_trash_told", trash >= TRASH_BIG, 0x5302, context.getString(R.string.stg_trash_title), context.getString(R.string.stg_trash_text, bytes(trash)))
        }
        if (StorageStore.flag(context, MONTHLY)) {
            val month = YearMonth.now().let { it.year * 12 + it.monthValue }
            val told = StorageStore.int(context, "st_month_told", 0)
            if (told == 0) StorageStore.setInt(context, "st_month_told", month)
            else if (month > told && DataLimitWatch.post(context, 0x5303, context.getString(R.string.stg_month_title), context.getString(R.string.stg_month_text, bytes(free), bytes(StorageStore.freed(context))))) {
                StorageStore.setInt(context, "st_month_told", month)
            }
        }
    }

    private fun once(context: Context, key: String, bad: Boolean, id: Int, title: String, text: String) {
        val (tell, keep) = edge(bad, StorageStore.flag(context, key))
        if (tell && !DataLimitWatch.post(context, id, title, text)) return
        StorageStore.setFlag(context, key, keep)
    }
}
