package kr.co.lgcns.dotori

import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RailResponseTest {
    @Test fun cancellationHidesButtonBeforeSlowRequestReturns() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val hidden = CompletableDeferred<Unit>()
        val guide = launch {
            coroutineScope {
                val request = async {
                    withContext(NonCancellable) {
                        started.complete(Unit)
                        release.await()
                    }
                }
                awaitRailResponse(request, { true }) { hidden.complete(Unit) }
            }
        }
        try {
            withTimeout(2000) {
                started.await()
                guide.cancel()
                hidden.await()
                assertFalse(guide.isCompleted)
            }
        } finally {
            release.complete(Unit)
            guide.join()
        }
    }

    @Test fun successHidesButtonOnceAndReturnsReply() = runBlocking {
        var removed = 0
        val reply = awaitRailResponse(CompletableDeferred("OK"), { true }) { removed++ }
        assertEquals("OK", reply)
        assertEquals(1, removed)
    }
}
