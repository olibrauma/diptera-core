package com.olibrauma.dipteracore.engine.metadata

import com.olibrauma.dipteracore.engine.problem.Problem
import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataFailureTest {

    @Test
    fun `with no response, it shows unreachable without the exception message`() {
        assertEquals(Problem.Unreachable, MetadataResult.Failure("timeout").toProblem())
    }

    @Test
    fun `when refused, it shows with the body`() {
        assertEquals(Problem.Soracom("HTTP 403", 403), MetadataResult.Failure("HTTP 403", 403).toProblem())
    }
}
