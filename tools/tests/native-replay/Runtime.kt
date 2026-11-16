package androidx.compose.runtime
import kotlin.reflect.KProperty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
@Target(AnnotationTarget.FUNCTION,AnnotationTarget.TYPE) annotation class Composable
@Target(AnnotationTarget.CLASS) annotation class Stable
class MutableState<T>(@Volatile var value:T)
operator fun <T> MutableState<T>.getValue(a:Any?, p:KProperty<*>):T = value
operator fun <T> MutableState<T>.setValue(a:Any?,p:KProperty<*>,v:T) { value = v }
fun <T> mutableStateOf(v:T)=MutableState(v)
@Composable inline fun <T> remember(calculation:()->T):T=calculation()
@Composable inline fun <T> remember(key:Any?, calculation:()->T):T=calculation()
@Composable inline fun <T> remember(key1:Any?, key2:Any?, calculation:()->T):T=calculation()
@Composable fun rememberCoroutineScope()=CoroutineScope(Dispatchers.Default)
class DisposableEffectScope { fun onDispose(f:()->Unit)=Any() }
@Composable fun DisposableEffect(vararg keys:Any?, block:DisposableEffectScope.()->Any){}
@Composable fun LaunchedEffect(vararg keys:Any?, block:suspend CoroutineScope.()->Unit){}
