package app.sleepnt

import android.annotation.SuppressLint
import android.content.Context
import app.sleepnt.data.AlarmRepository
import app.sleepnt.data.SettingsStore
import app.sleepnt.data.SleepntDatabase
import app.sleepnt.scheduling.AlarmController
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.scheduling.SessionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Hand-rolled DI: this app has ~6 singletons, and receivers/services need them from a cold process
 * start, so a framework would add build weight for no benefit.
 */
@SuppressLint("StaticFieldLeak") // holds the *application* context only
object ServiceLocator {
    private lateinit var app: Context
    private var graph: Graph? = null

    /** Work that must outlive any screen (a snooze tap must finish even if the activity is gone). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    /** Forget everything and rebuild lazily, with the (possibly new) application context. For tests. */
    internal fun reset(context: Context) {
        graph?.db?.close()
        graph = null
        app = context.applicationContext
    }

    private val g: Graph get() = graph ?: Graph(app).also { graph = it }

    val db get() = g.db
    val repo get() = g.repo
    val settings get() = g.settings
    val scheduler get() = g.scheduler
    val controller get() = g.controller
    val coordinator get() = g.coordinator
    val context: Context get() = app

    private class Graph(app: Context) {
        val db by lazy { SleepntDatabase.create(app) }
        val repo by lazy { AlarmRepository(db) }
        val settings by lazy { SettingsStore(app) }
        val scheduler by lazy { AlarmScheduler(app) }
        val controller by lazy { AlarmController(repo, scheduler) }
        val coordinator by lazy { SessionCoordinator(app, repo, scheduler, controller) }
    }
}
