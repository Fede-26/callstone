package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineTest {
    @Test
    fun `is idle when the app starts`() {
        assertEquals(Engine.State.IDLE, Engine().state)
    }
}
