package dev.izumi.appopsnext.privilege

import dev.izumi.appopsnext.root.RootAccess
import dev.izumi.appopsnext.shizuku.model.ShizukuState
import kotlinx.coroutines.flow.StateFlow

/** What the connection screen needs from Shizuku or root: a state and a way to ask again. */
interface AccessController {
    val state: StateFlow<ShizukuState>

    fun start()

    fun stop()

    fun refresh()

    fun requestPermission()
}

/** Root needs no listeners of its own here: [RootAccess] lives as long as the process. */
class RootAccessController : AccessController {
    override val state: StateFlow<ShizukuState> = RootAccess.state

    override fun start() = RootAccess.start()

    override fun stop() = Unit

    override fun refresh() = RootAccess.request()

    override fun requestPermission() = RootAccess.request()
}
