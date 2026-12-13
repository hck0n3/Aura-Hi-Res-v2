package iad1tya.echo.music.recognition

import iad1tya.echo.music.recognition.RecognitionResolveLadder.Pick
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review 2026-12-13 of rows 1125/1126: the search ladder that finds the recognised song. A failed search is skipped, an
 * exact hit beats an earlier loose one, nothing answered is a network error (never «not found»), at most four searches.
 */
class RecognitionResolveLadderTest {

    /** Items are titles; "x" is an exact hit, "x-remix" a loose one, anything else no hit. */
    private val pick: (List<String>) -> Pick<String>? = { items ->
        items.firstOrNull { it == "x" }?.let { Pick(it, exact = true) }
            ?: items.firstOrNull { it == "x-remix" }?.let { Pick(it, exact = false) }
    }

    private class Steps(private val answers: List<Result<List<String>>>) {
        var calls = 0
        val list: List<suspend () -> Result<List<String>>> = answers.map { answer -> suspend { calls++; answer } }
    }

    @Test
    fun `a failed step is skipped and the ladder goes on`() = runBlocking {
        val steps = Steps(listOf(Result.failure(IOException("offline")), Result.success(listOf("y", "x"))))
        assertEquals("x", RecognitionResolveLadder.resolve(steps.list, pick).getOrNull())
        assertEquals(2, steps.calls)
    }

    @Test
    fun `an exact hit in a later step beats an earlier loose one`() = runBlocking {
        val steps = Steps(listOf(Result.success(listOf("x-remix")), Result.success(listOf("y")), Result.success(listOf("x"))))
        assertEquals("x", RecognitionResolveLadder.resolve(steps.list, pick).getOrNull())
    }

    @Test
    fun `an exact hit stops the ladder at once`() = runBlocking {
        val steps = Steps(listOf(Result.success(listOf("x")), Result.success(listOf("x-remix"))))
        assertEquals("x", RecognitionResolveLadder.resolve(steps.list, pick).getOrNull())
        assertEquals(1, steps.calls)
    }

    @Test
    fun `a loose hit is the answer when no exact one turns up`() = runBlocking {
        val steps = Steps(listOf(Result.success(listOf("x-remix")), Result.failure(IOException()), Result.success(emptyList())))
        assertEquals("x-remix", RecognitionResolveLadder.resolve(steps.list, pick).getOrNull())
    }

    @Test
    fun `nothing answered is a network failure, an answer without a hit is not found`() = runBlocking {
        val allFailed = RecognitionResolveLadder.resolve(
            Steps(listOf(Result.failure(IOException()), Result.failure(IOException()))).list,
            pick,
        )
        assertTrue(allFailed.isFailure)
        val notFound = RecognitionResolveLadder.resolve(
            Steps(listOf(Result.success(listOf("y")), Result.success(emptyList()))).list,
            pick,
        )
        assertTrue(notFound.isSuccess)
        assertNull(notFound.getOrNull())
    }

    /** Review 2: the song may be in the answer that never came, so a partly failed ladder is not «not found». */
    @Test
    fun `a partly failed ladder without a hit is a network failure, not not-found`() = runBlocking {
        val partly = RecognitionResolveLadder.resolve(
            Steps(
                listOf(
                    Result.success(listOf("y")),
                    Result.failure(IOException("timeout")),
                    Result.failure(IOException("timeout")),
                    Result.failure(IOException("timeout")),
                ),
            ).list,
            pick,
        )
        assertTrue(partly.isFailure)
    }

    @Test
    fun `never more than four searches`() = runBlocking {
        val steps = Steps(List(6) { Result.success(listOf("y")) })
        RecognitionResolveLadder.resolve(steps.list, pick)
        assertEquals(RecognitionResolveLadder.MAX_STEPS, steps.calls)
        assertEquals(4, steps.calls)
    }
}
