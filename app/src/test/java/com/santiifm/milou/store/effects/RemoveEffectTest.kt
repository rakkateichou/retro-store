package com.santiifm.milou.store.effects

import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.RemoveCardModel
import com.santiifm.milou.store.state.RemoveFixtures
import com.santiifm.milou.store.state.RemoveInput
import com.santiifm.milou.store.state.RemoveText
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The controller's side of removals (#24): it plans and removes through the backend, and the answers reach the card. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class) // the failures are logged
@Config(sdk = [35])
class RemoveEffectTest {
    private val backend = FakeBackend()
    private val apotris = StoreItem.OfFile(StoreFixtures.apotris())
    private val scope = RemovalScope.Local(StoreFixtures.GBA, StoreFixtures.apotris().path)
    private var state = StoreState()
    private val inputs = ArrayList<StoreInput>()

    /** Apotris's page, Remove asked: the controller runs what the reducer asks for, as the store's view model does. */
    private fun TestScope.asked() {
        var s = StoreReducer.open(StoreFixtures.loaded(), apotris).state
        s = StoreReducer.reduce(s, StoreInput.Press(Button.RIGHT)).state
        val r = StoreReducer.reduce(s, StoreInput.Press(Button.A))
        state = r.state
        val controller = StoreController(backend, backgroundScope, { state }, ::dispatch)
        this@RemoveEffectTest.controller = controller
        r.effects.forEach(controller::run)
        runCurrent()
    }

    private lateinit var controller: StoreController

    private fun dispatch(input: StoreInput) {
        inputs += input
        val r = StoreReducer.reduce(state, input)
        state = r.state
        r.effects.forEach(controller::run)
    }

    private fun TestScope.press(b: Button) {
        dispatch(StoreInput.Press(b))
        runCurrent()
    }

    @Test
    fun `Remove plans the item's removal and shows what the confirmation says of it`() = runTest {
        backend.cocoon = true
        asked()
        assertEquals(listOf<RemovalScope>(scope), backend.planned)
        val ask = state.remove!!
        assertEquals(RemoveFixtures.plan(scope), ask.plan)
        assertEquals(RemoveFixtures.summary(ask.plan!!, cocoon = true), ask.summary)
        assertTrue(RemoveCardModel.of(ask).lines.any { it.text == "Cocoon keeps listing it until you run Rescan games there." })
        assertTrue("nothing removed before it is confirmed", backend.removed.isEmpty())
    }

    @Test
    fun `a confirmed removal removes the plan shown, and the card goes`() = runTest {
        asked()
        press(Button.RIGHT)
        press(Button.A)
        assertEquals(listOf(RemoveFixtures.plan(scope)), backend.removed)
        assertEquals(RemoveInput.Finished(scope), inputs.last())
        assertNull(state.remove)
        assertTrue("a library file's page closes", state.stack.isEmpty())
    }

    @Test
    fun `a Changed result is the new plan to confirm again`() = runTest {
        val grown = RemoveFixtures.plan(scope, mapOf("gba/Apotris.gba" to 600_000L, "gba/Apotris (Rev 1).gba" to 1L))
        backend.removal = { RemovalResult.Changed(grown) }
        asked()
        press(Button.RIGHT)
        press(Button.A)
        val ask = state.remove!!
        assertEquals(grown, ask.plan)
        assertTrue(ask.changed)
        assertFalse(ask.busy)
        assertEquals(RemoveFixtures.summary(grown), ask.summary)
        assertEquals("only what was confirmed was tried", 1, backend.removed.size)
    }

    @Test
    fun `a partial removal is a message, a failure its reason, a crash a failure too`() = runTest {
        backend.removal = { RemovalResult.Partial(listOf("/x"), "Couldn't delete 1 files: busy") }
        asked()
        press(Button.RIGHT)
        press(Button.A)
        assertEquals(RemoveText.partial("Couldn't delete 1 files: busy"), state.remove!!.partial)
        press(Button.A)
        assertNull(state.remove)

        backend.removal = { RemovalResult.Failed("No access to all files") }
        asked()
        press(Button.RIGHT)
        press(Button.A)
        assertEquals("No access to all files", state.remove!!.error)
        assertFalse(state.remove!!.busy)

        backend.removal = { throw IllegalStateException("disk gone") }
        press(Button.RIGHT)
        press(Button.A)
        assertEquals("disk gone", state.remove!!.error)
        assertFalse(state.remove!!.busy)
    }

    @Test
    fun `a plan that can't be made is a failure to show, not a card waiting for ever`() = runTest {
        backend.planOf = { throw IllegalStateException("no database") }
        asked()
        val ask = state.remove!!
        assertEquals("no database", ask.error)
        assertFalse(ask.canRemove)
        assertFalse("no Remove waiting for a plan", RemoveCardModel.of(ask).planning)
        press(Button.B)
        assertNull(state.remove)
    }
}
