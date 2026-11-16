package com.pricealert.dossier.ui.theme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
class Palette {
    val rose = Color(); val ink = Color(); val inkDim = Color(); val accent = Color(); val onAccent = Color()
    val hairline = Color(); val surface = Color(); val page = Color(); val bone = Color(); val bg = Color(); val red = Color(); val muted = Color()
}
class Fonts { val inter: Any = Any(); val spaceGrotesk: Any = Any(); val jetbrainsMono: Any = Any() }
object Dossier { val bento = Palette(); val colors = Palette(); val fonts = Fonts() }
fun Dossier.corner(dp: Dp) = RoundedCornerShape(dp)
