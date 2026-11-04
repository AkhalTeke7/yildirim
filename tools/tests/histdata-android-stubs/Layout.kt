package androidx.compose.foundation.layout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
class ColumnScope
class RowScope
object Arrangement { fun spacedBy(d:Dp)=Any() }
@Composable fun Column(modifier:Modifier=Modifier, verticalArrangement:Any?=null, content:@Composable ColumnScope.()->Unit){}
@Composable fun Row(modifier:Modifier=Modifier, horizontalArrangement:Any?=null, content:@Composable RowScope.()->Unit){}
fun Modifier.fillMaxSize():Modifier=this
fun Modifier.fillMaxWidth():Modifier=this
fun Modifier.height(d:Dp):Modifier=this
fun Modifier.padding(d:Dp):Modifier=this
fun Modifier.imePadding():Modifier=this
fun RowScope.weight(m:Float):Modifier=Modifier
fun Modifier.weight(m:Float):Modifier=this
