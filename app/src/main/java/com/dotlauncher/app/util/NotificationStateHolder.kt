package com.dotlauncher.app.util

import com.dotlauncher.app.model.NotificationSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NotificationStateHolder {
    private val mutable = MutableStateFlow<Map<String, NotificationSummary>>(emptyMap())
    val state: StateFlow<Map<String, NotificationSummary>> = mutable.asStateFlow()

    @Synchronized
    fun update(packageName: String, summary: NotificationSummary?) {
        mutable.value = mutable.value.toMutableMap().apply {
            if (summary == null || summary.count == 0) remove(packageName) else put(packageName, summary)
        }
    }
}
