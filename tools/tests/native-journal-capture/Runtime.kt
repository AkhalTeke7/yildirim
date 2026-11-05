// kotlinx.coroutines is not on this classpath; the two calls the service makes are
// suspend boundaries, so a direct pass-through is faithful enough to run it.
package kotlinx.coroutines

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn

object Dispatchers { val IO: CoroutineContext = EmptyCoroutineContext }

suspend fun <T> withContext(context: CoroutineContext, block: suspend () -> T): T = block()

/**
 * Enough of runBlocking for a straight-line suspend call.
 *
 * The only suspension point the service has is the pass-through `withContext`
 * above, which returns before the block does, so `startCoroutineUninterceptedOrReturn`
 * already holds the value and no dispatcher is needed.
 */
@Suppress("UNCHECKED_CAST")
fun <T> runBlocking(block: suspend () -> T): T {
    var outcome: Result<T>? = null
    val immediate = block.startCoroutineUninterceptedOrReturn(
        object : kotlin.coroutines.Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) { outcome = result }
        }
    )
    // A completed call returns the value directly (or COROUTINE_SUSPENDED for Unit,
    // which is why the resumption is checked first).
    outcome?.let { return it.getOrThrow() }
    if (immediate != null) return immediate as T
    return Unit as T
}
