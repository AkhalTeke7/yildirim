import com.pricealert.dossier.data.CandleAppearance
fun main() {
    val old = CandleAppearance.decode(null, 0xff123456, 0xff654321)
    check(old.bodyUp == 0xff123456 && old.borderUp == old.bodyUp && old.wickDown == old.bodyDown)
    check(old.showBody && old.showBorder && old.showWick && !old.previousClose)
    val custom = old.copy(bodyUp = 0xff112233, borderUp = 0xffabcdef, wickDown = 0xff246810, showWick = false, previousClose = true)
    check(CandleAppearance.decode(custom.encode()) == custom)
    val preset = custom.withColors(0xffaaaaaa, 0xffbbbbbb)
    check(preset.bodyUp == preset.borderUp && preset.bodyUp == preset.wickUp)
    check(!preset.showWick && preset.previousClose)
    check(CandleAppearance.decode("bad", 1, 2).bodyUp == 1L)
    println("OK — candle legacy defaults, independent colors, toggles and presets")
}
