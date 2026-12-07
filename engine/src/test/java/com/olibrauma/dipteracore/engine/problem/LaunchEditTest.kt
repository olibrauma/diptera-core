package com.olibrauma.dipteracore.engine.problem

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LaunchEditTest {

    @Test
    fun `an exception fails it and accepts the next edit`() = runTest {
        val state = MutableStateFlow<EditState>(EditState.Idle)
        state.launchEdit(backgroundScope, work = { error("boom") }, stateOf = { EditState.Success })
        runCurrent()
        assertEquals(EditState.Failure(Problem.Unexpected), state.value)

        state.launchEdit(backgroundScope, work = { }, stateOf = { EditState.Success })
        runCurrent()
        assertEquals(EditState.Success, state.value)
    }

    @Test
    fun `when cancelled, it does not stay running`() = runTest {
        val state = MutableStateFlow<EditState>(EditState.Idle)
        val never = CompletableDeferred<Unit>()
        state.launchEdit(backgroundScope, work = { never.await() }, stateOf = { EditState.Success })
        runCurrent()
        assertEquals(EditState.Running, state.value)

        backgroundScope.coroutineContext.cancelChildren()
        runCurrent()
        assertEquals(EditState.Idle, state.value)
    }
}
