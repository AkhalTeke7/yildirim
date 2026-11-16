package androidx.compose.ui.semantics
import androidx.compose.ui.Modifier
class Role { companion object { val Button = Role() } }
class SemanticsPropertyReceiver
var SemanticsPropertyReceiver.contentDescription: String get() = ""; set(value) {}
var SemanticsPropertyReceiver.selected: Boolean get() = false; set(value) {}
fun Modifier.semantics(block: SemanticsPropertyReceiver.() -> Unit): Modifier = this
