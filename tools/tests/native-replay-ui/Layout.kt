package androidx.compose.foundation.layout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
interface RowScope { fun Modifier.weight(value: Float): Modifier = this }
interface ColumnScope
object Arrangement { fun spacedBy(dp: Dp): Any = Any(); val Center: Any = Any() }
@Composable fun Row(modifier: Modifier = Modifier, horizontalArrangement: Any? = null, verticalAlignment: Any? = null, content: @Composable RowScope.() -> Unit) {}
@Composable fun Column(modifier: Modifier = Modifier, verticalArrangement: Any? = null, content: @Composable ColumnScope.() -> Unit) {}
@Composable fun Box(modifier: Modifier = Modifier, contentAlignment: Any? = null, content: @Composable () -> Unit) {}
@Composable fun Spacer(modifier: Modifier = Modifier) {}
fun Modifier.fillMaxWidth(): Modifier = this
fun Modifier.widthIn(min: Dp = 0.dp, max: Dp = 0.dp): Modifier = this
fun Modifier.heightIn(min: Dp = 0.dp, max: Dp = 0.dp): Modifier = this
fun Modifier.height(dp: Dp): Modifier = this
fun Modifier.size(dp: Dp): Modifier = this
fun Modifier.aspectRatio(value: Float): Modifier = this
fun Modifier.padding(all: Dp): Modifier = this
fun Modifier.padding(horizontal: Dp = 0.dp, vertical: Dp = 0.dp): Modifier = this
fun Modifier.padding(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = this
