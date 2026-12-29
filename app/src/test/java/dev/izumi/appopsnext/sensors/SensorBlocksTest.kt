package dev.izumi.appopsnext.sensors

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorBlocksTest {
    private val one = SensorTarget("org.example.one", 10101, 11L)
    private val two = SensorTarget("org.example.two", 10102, 22L)
    private val store = FakeStore()
    private val backend = FakeBackend(store)
    private val failures = mutableListOf<String>()
    private val job = SupervisorJob()
    private val blocks = SensorBlocks(store, backend, CoroutineScope(job)) { message, error ->
        failures += "$message ${error.message}"
    }

    @Test
    fun requestIsSavedBeforeTheCommandRuns() {
        run { setBlocked(one, true) }
        assertEquals(listOf(Command(one, blocked = true, savedThen = true)), backend.commands)
        assertEquals(SensorBlockState.BLOCKED, blocks.state.value[one])
    }

    @Test
    fun failedBlockIsUndoneAndForgotten() {
        backend.failBlock = true
        run { setBlocked(one, true) }
        assertEquals(listOf(true, false), backend.commands.map { it.blocked })
        assertTrue(store.saved.isEmpty())
        assertEquals(SensorBlockState.FAILED_TO_BLOCK, blocks.state.value[one])
        assertTrue(failures.single().contains("command failed"))
    }

    @Test
    fun blockThatCannotBeUndoneStaysVisibleAndRemovable() {
        backend.failBlock = true
        backend.failReset = true
        run { setBlocked(one, true) }
        assertEquals(SensorBlockState.FAILED_WITH_REQUEST, blocks.state.value[one])
        assertEquals(one.identity, store.saved[one.packageName])
        assertEquals(2, failures.size)

        backend.failReset = false
        run { setBlocked(one, false) }
        assertNull(blocks.state.value[one])
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun nothingIsSavedOrRunWhenTheAppNoLongerMatches() {
        backend.mismatched = true
        run { setBlocked(one, true) }
        assertTrue(store.saved.isEmpty() && backend.commands.isEmpty())
        assertEquals(SensorBlockState.FAILED_TO_BLOCK, blocks.state.value[one])
    }

    @Test
    fun failedResetKeepsTheRequest() {
        run { setBlocked(one, true) }
        backend.failReset = true
        run { setBlocked(one, false) }
        assertEquals(SensorBlockState.FAILED_WITH_REQUEST, blocks.state.value[one])
        assertEquals(one.identity, store.saved[one.packageName])
    }

    @Test
    fun savedRequestsShowBeforeAccessReturnsAndApplyOnceItDoes() {
        store.save(one)
        backend.installed = listOf(one)
        backend.ready = false
        run { loadSaved() }
        run { replay() }
        assertEquals(SensorBlockState.SAVED, blocks.state.value[one])
        assertTrue(backend.commands.isEmpty())

        backend.ready = true
        run { replay(onlyMissing = true) }
        run { replay(onlyMissing = true) }
        assertEquals(SensorBlockState.BLOCKED, blocks.state.value[one])
        assertEquals(1, backend.commands.size)
    }

    @Test
    fun replayDropsReinstalledAppsAndGoesOnAfterAnUnreadableOne() {
        store.save(one)
        store.save(two)
        store.saved["org.example.unreadable"] = "10103:33"
        backend.installed = listOf(one.copy(installedAt = 99L), two)
        run { loadSaved() }
        run { replay() }
        assertEquals(setOf(two.packageName, "org.example.unreadable"), store.saved.keys)
        assertEquals(listOf(two), backend.commands.map { it.target })
        assertNull(blocks.state.value[one])
        assertEquals(SensorBlockState.BLOCKED, blocks.state.value[two])
        assertEquals(1, failures.size)
    }

    @Test
    fun hiddenAppKeepsItsRequestAndIsBlockedOnceShown() {
        store.save(one)
        backend.hidden = setOf(one.packageName)
        run { loadSaved() }
        run { replay() }
        assertEquals(one.identity, store.saved[one.packageName])
        assertEquals(SensorBlockState.SAVED, blocks.state.value[one])
        assertTrue(backend.commands.isEmpty())

        backend.hidden = emptySet()
        backend.installed = listOf(one)
        run { replay(onlyMissing = true) }
        assertEquals(SensorBlockState.BLOCKED, blocks.state.value[one])
    }

    @Test
    fun removedAppLosesItsRequest() {
        store.save(one)
        run { loadSaved() }
        run { replay() }
        assertTrue(store.saved.isEmpty())
        assertNull(blocks.state.value[one])
    }

    private fun run(action: SensorBlocks.() -> Unit) = runBlocking {
        blocks.action()
        job.children.forEach { it.join() }
    }

    private data class Command(val target: SensorTarget, val blocked: Boolean, val savedThen: Boolean)

    private class FakeStore : SensorBlockStore {
        val saved = linkedMapOf<String, String>()

        override fun load(): Map<String, String> = saved.toMap()

        override fun save(target: SensorTarget) {
            saved[target.packageName] = target.identity
        }

        override fun remove(packageName: String) {
            saved.remove(packageName)
        }
    }

    private class FakeBackend(private val store: FakeStore) : SensorBlockBackend {
        val commands = mutableListOf<Command>()
        var installed = emptyList<SensorTarget>()
        var hidden = emptySet<String>()
        var ready = true
        var mismatched = false
        var failBlock = false
        var failReset = false

        override fun isReady() = ready

        override suspend fun find(packageName: String): SensorTarget? {
            check(!packageName.endsWith("unreadable")) { "unreadable" }
            return installed.firstOrNull { it.packageName == packageName }
        }

        override suspend fun isHidden(packageName: String) = packageName in hidden

        override fun verify(target: SensorTarget) = check(!mismatched) { "mismatched" }

        override fun setBlocked(target: SensorTarget, blocked: Boolean) {
            commands += Command(target, blocked, savedThen = target.packageName in store.saved)
            check(!(if (blocked) failBlock else failReset)) { "command failed" }
        }
    }
}
