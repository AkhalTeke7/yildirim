package androidx.compose.foundation
import androidx.compose.ui.Modifier
class ScrollState
fun rememberScrollState()=ScrollState()
fun Modifier.verticalScroll(s:ScrollState)=this
fun Modifier.background(color:Any)=this

fun Modifier.horizontalScroll(s:ScrollState)=this
