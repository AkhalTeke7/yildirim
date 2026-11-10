// A composition small enough to read in one sitting.
//
// The production file uses three things from the Compose runtime: `remember`,
// `mutableStateOf` and a keyed `LaunchedEffect`. Their contract is short, and it
// is the whole of the bug this harness exists for:
//
//   * `remember { }` keeps its value across recompositions;
//   * `LaunchedEffect(key) { }` starts its block on the first composition, and
//     cancels and restarts it when — and only when — the key is not equal to the
//     one from the previous composition;
//   * leaving the composition cancels the effect.
//
// Slots are addressed by call order, which is how the real slot table addresses
// them for a function without branches around its remembered values.
package androidx.compose.runtime

import kotlin.reflect.KProperty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE, AnnotationTarget.PROPERTY_GETTER)
annotation class Composable

interface State<out T> { val value: T }

interface MutableState<T> : State<T> { override var value: T }

fun <T> mutableStateOf(value: T): MutableState<T> = object : MutableState<T> {
    override var value: T = value
}

operator fun <T> State<T>.getValue(thisObj: Any?, property: KProperty<*>): T = value

operator fun <T> MutableState<T>.setValue(thisObj: Any?, property: KProperty<*>, value: T) {
    this.value = value
}

class Composition(private val scope: CoroutineScope) {
    private class Effect {
        var started = false
        var key: Any? = null
        var job: Job? = null
    }

    private val slots = ArrayList<Any?>()
    private var cursor = 0

    /** How many times an effect block was started — one per (re)start, never per recomposition. */
    var launches = 0
        private set

    /** One (re)composition pass. Effects run on the caller's own thread, as they do on the main thread. */
    fun <T> compose(content: @Composable () -> T): T {
        check(current == null) { "compositions do not nest here" }
        current = this
        cursor = 0
        try {
            return content()
        } finally {
            current = null
        }
    }

    /** The composable left the screen. */
    fun dispose() {
        slots.filterIsInstance<Effect>().forEach { it.job?.cancel() }
        slots.clear()
    }

    fun <T> slot(create: () -> T): T {
        if (cursor == slots.size) slots += create()
        @Suppress("UNCHECKED_CAST")
        return slots[cursor++] as T
    }

    fun effect(key: Any?, block: suspend CoroutineScope.() -> Unit) {
        val effect = slot { Effect() }
        if (effect.started && effect.key == key) return
        effect.job?.cancel()
        effect.started = true
        effect.key = key
        launches += 1
        effect.job = scope.launch(block = block)
    }

    companion object {
        var current: Composition? = null
            private set

        fun require(): Composition = checkNotNull(current) { "called outside Composition.compose { }" }
    }
}

@Composable
fun <T> remember(calculation: () -> T): T = Composition.require().slot(calculation)

@Composable
fun LaunchedEffect(key1: Any?, block: suspend CoroutineScope.() -> Unit) {
    Composition.require().effect(key1, block)
}
