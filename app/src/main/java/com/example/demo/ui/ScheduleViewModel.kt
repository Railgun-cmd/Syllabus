package com.example.demo.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaStore
import com.example.demo.data.Course
import com.example.demo.data.DateUtil
import com.example.demo.data.PdfScheduleParser
import com.example.demo.data.ScheduleMeta
import com.example.demo.data.ScheduleStore
import com.example.demo.data.withUniqueAgendaIds
import com.example.demo.data.withUniqueIds
import com.example.demo.notify.AgendaScheduler
import com.example.demo.notify.ReminderScheduler
import com.example.demo.widget.ScheduleWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface ImportState {
    data object Idle : ImportState
    data object Parsing : ImportState
    data class Done(val count: Int) : ImportState
    data class Error(val message: String) : ImportState
}

class ScheduleViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ScheduleStore(app)
    private val agendaStore = AgendaStore(app)
    private val scheduleMutex = Mutex()
    private val agendaMutex = Mutex()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded

    private val _meta = MutableStateFlow<ScheduleMeta?>(null)
    val meta: StateFlow<ScheduleMeta?> = _meta

    private val _courses = MutableStateFlow<List<Course>>(emptyList())
    val courses: StateFlow<List<Course>> = _courses

    private val _agenda = MutableStateFlow<List<AgendaItem>>(emptyList())
    val agenda: StateFlow<List<AgendaItem>> = _agenda

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState

    init {
        viewModelScope.launch(Dispatchers.IO) {
            scheduleMutex.withLock {
                store.load()?.let { snap ->
                    val fixed = snap.courses.withUniqueIds()
                    _meta.value = snap.meta
                    _courses.value = fixed
                    if (fixed != snap.courses) store.save(snap.meta, fixed)
                }
            }
            agendaMutex.withLock {
                val loadedAgenda = runCatching { agendaStore.load() }.getOrDefault(emptyList())
                val fixedAgenda = loadedAgenda.withUniqueAgendaIds()
                if (fixedAgenda != loadedAgenda) agendaStore.save(fixedAgenda)
                _agenda.value = fixedAgenda
            }
            _loaded.value = true
            syncSystemIntegrationsLocked()
        }
    }

    /** 通知权限授权后或数据变更后在后台统一刷新提醒、闹钟与桌面小组件 */
    fun refreshSystemIntegrations() {
        viewModelScope.launch(Dispatchers.IO) {
            syncSystemIntegrationsLocked()
        }
    }

    private fun syncSystemIntegrationsLocked() {
        val ctx = getApplication<Application>()
        runCatching { ReminderScheduler.reschedule(ctx) }
        runCatching { ScheduleWidgetProvider.refresh(ctx) }
    }

    /** 消费导入状态，防止旋转屏幕重复弹出 Snackbar 或提示框 */
    fun consumeImportState() {
        if (_importState.value is ImportState.Done || _importState.value is ImportState.Error) {
            _importState.value = ImportState.Idle
        }
    }

    /** 从系统文件选择器拿到的 PDF Uri 导入课表（保留已设置的开学日期） */
    fun importPdf(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportState.Parsing
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val input = getApplication<Application>()
                        .contentResolver.openInputStream(uri)
                        ?: throw IOException("无法打开所选文件")
                    input.use { PdfScheduleParser.parse(it) }
                }
                val fixed = parsed.courses.withUniqueIds()
                withContext(Dispatchers.IO) {
                    scheduleMutex.withLock {
                        val preservedStart = _meta.value?.termStartEpochDay
                        val mergedMeta = parsed.meta.copy(termStartEpochDay = preservedStart)
                        store.save(mergedMeta, fixed)
                        _meta.value = mergedMeta
                        _courses.value = fixed
                    }
                    syncSystemIntegrationsLocked()
                }
                _importState.value = ImportState.Done(fixed.size)
            } catch (e: Exception) {
                _importState.value = ImportState.Error(
                    e.message ?: "解析失败，请确认这是正方教务导出的课表 PDF"
                )
            }
        }
    }

    /** 设置开学日期（自动规整到所在周周一；空课表也可保存，并同步刷新提醒与小组件） */
    fun setTermStart(epochDay: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val monday = DateUtil.mondayOf(epochDay)
            scheduleMutex.withLock {
                val baseMeta = _meta.value ?: store.load()?.meta ?: ScheduleMeta()
                val currentCourses = _courses.value.withUniqueIds()
                val newMeta = baseMeta.copy(termStartEpochDay = monday)
                store.save(newMeta, currentCourses)
                _meta.value = newMeta
            }
            syncSystemIntegrationsLocked()
        }
    }

    /** 新增或更新一门课程（id 为 0 表示新增） */
    fun saveCourse(course: Course) {
        viewModelScope.launch(Dispatchers.IO) {
            scheduleMutex.withLock {
                val list = _courses.value.withUniqueIds().toMutableList()
                fun nextId(): Long = (list.maxOfOrNull { it.id } ?: 0L) + 1

                if (course.id == 0L) {
                    list.add(course.copy(id = nextId()))
                } else {
                    var idx = list.indexOfFirst { it.id == course.id }
                    if (idx < 0) {
                        idx = list.indexOfFirst {
                            it.name == course.name && it.day == course.day &&
                                it.periodStart == course.periodStart
                        }
                    }
                    if (idx >= 0) {
                        list[idx] = course.copy(id = list[idx].id)
                    } else {
                        list.add(course.copy(id = nextId()))
                    }
                }
                val m = _meta.value ?: ScheduleMeta()
                store.save(m, list)
                _meta.value = m
                _courses.value = list
            }
            syncSystemIntegrationsLocked()
        }
    }

    /** 删除一门课程（只删这一门，绝不牵连其它课程） */
    fun deleteCourse(course: Course) {
        viewModelScope.launch(Dispatchers.IO) {
            scheduleMutex.withLock {
                val list = _courses.value.withUniqueIds().toMutableList()
                val byId = if (course.id > 0L) list.indexOfFirst { it.id == course.id } else -1
                val target = if (byId >= 0) {
                    byId
                } else {
                    list.indexOfFirst {
                        it.name == course.name && it.day == course.day &&
                            it.periodStart == course.periodStart
                    }
                }
                if (target >= 0) list.removeAt(target)
                val m = _meta.value ?: ScheduleMeta()
                store.save(m, list)
                _meta.value = m
                _courses.value = list
            }
            syncSystemIntegrationsLocked()
        }
    }

    /** 清空已导入的课表（日程是独立的，不删除；保留开学日期设置以便继续使用） */
    fun clearAll() {
        viewModelScope.launch(Dispatchers.IO) {
            scheduleMutex.withLock {
                val preservedStart = _meta.value?.termStartEpochDay
                store.clear()
                val newMeta = ScheduleMeta(
                    termStartEpochDay = preservedStart,
                    importedAt = System.currentTimeMillis(),
                )
                if (preservedStart != null) {
                    store.save(newMeta, emptyList())
                }
                _meta.value = newMeta
                _courses.value = emptyList()
            }
            syncSystemIntegrationsLocked()
        }
    }

    // ---------------- 自定义日程 ----------------

    /** 新增或更新一条日程（id 为 0 表示新增） */
    fun saveAgenda(item: AgendaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            agendaMutex.withLock {
                val list = _agenda.value.withUniqueAgendaIds().toMutableList()
                if (item.id == 0L) {
                    val nextId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
                    list.add(item.copy(id = nextId))
                } else {
                    val idx = list.indexOfFirst { it.id == item.id }
                    if (idx >= 0) {
                        list[idx] = item
                    } else {
                        val nextId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
                        list.add(item.copy(id = nextId))
                    }
                }
                agendaStore.save(list)
                _agenda.value = list
            }
            runCatching { AgendaScheduler.reschedule(getApplication()) }
            runCatching { ScheduleWidgetProvider.refresh(getApplication()) }
        }
    }

    /** 删除一条日程，并立即取消它的闹钟 */
    fun deleteAgenda(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            agendaMutex.withLock {
                val list = _agenda.value.filterNot { it.id == id }
                agendaStore.save(list)
                _agenda.value = list
            }
            runCatching { AgendaScheduler.cancel(getApplication(), id) }
            runCatching { AgendaScheduler.reschedule(getApplication()) }
            runCatching { ScheduleWidgetProvider.refresh(getApplication()) }
        }
    }

    /** 启用 / 暂停一条日程 */
    fun toggleAgenda(id: Long, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            agendaMutex.withLock {
                val list = _agenda.value.map {
                    if (it.id == id) it.copy(enabled = enabled) else it
                }
                agendaStore.save(list)
                _agenda.value = list
            }
            runCatching { AgendaScheduler.reschedule(getApplication()) }
            runCatching { ScheduleWidgetProvider.refresh(getApplication()) }
        }
    }
}
