package androidx.compose.material3
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
@Composable fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color(), fontSize: TextUnit? = null,
    fontWeight: FontWeight? = null, fontFamily: Any? = null, textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE) {}
@Composable fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, color: Color = Color(), trackColor: Color = Color()) {}
