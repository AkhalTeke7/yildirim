package test

data class Candle(val time: Long)
fun main() {
    val g = PlotGeometry(0f,0f,500f,500f,0f,10f,
        listOf(Candle(0L), Candle(900_000L), Candle(259_200_000L)),900_000L,{it.toFloat()})
    check(g.xOfTime(259_200_000L) == 25f)
    check(g.xOfTime(259_200_000L + 30*900_000L) == 325f)
    check(g.xOfTime(-900_000L) == -5f)
    check(g.xOfTime(900_000L + (259_200_000L-900_000L)/2)!! in 19.9f..20.1f)
    println("OK — native Pine geometry aligns bars, weekend gaps and future bar extension")
}
