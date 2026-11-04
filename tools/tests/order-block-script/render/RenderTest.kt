package test
import com.pricealert.dossier.pine.PineBox

data class Offset(val x: Float,val y: Float)
data class Size(val width: Float,val height: Float)
data class Color(val value: Int)
class Stroke(val width: Float,val pathEffect: Any?)
fun dashes(width: Float): Any = width
class Paint {
    enum class Align { LEFT, RIGHT }
    var textSize=12f
    var color=7
    var textAlign=Align.LEFT
}
class NativeCanvas {
    val strings = mutableListOf<String>()
    fun save()=1
    fun clipRect(l:Float,t:Float,r:Float,b:Float) { check(r>l && b>t) }
    fun drawText(text:String,x:Float,y:Float,paint:Paint) { check(x.isFinite() && y.isFinite() && paint.textAlign==Paint.Align.RIGHT); strings.add(text) }
    fun restoreToCount(n:Int) { check(n==1) }
}
class Canvas(val nativeCanvas:NativeCanvas=NativeCanvas())
class DrawContext(val canvas:Canvas=Canvas())
class DrawScope {
    val drawContext=DrawContext()
    fun drawRect(color:Color,topLeft:Offset,size:Size,style:Stroke?=null) { check(size.width>0 && size.height>0); check(topLeft.x.isFinite() && color.value != 0); style?.width }
}
class PlotGeometry {
    val left=0f; val right=500f; val barWidth=10f
    fun xOfTime(time:Long):Float?=time.toFloat()
    fun yOfPrice(price:Double):Float=price.toFloat()
}
fun main(){
    val box=PineBox(1,10,200,80.0,10.0,0x80ABCDEF,0xFFFFFFFF, text="Bull OB B | 75\nfresh",textColor=0xFFFFFFFF)
    val p=Paint();val scope=DrawScope();scope.testDrawBox(box,PlotGeometry(),p)
    check(scope.drawContext.canvas.nativeCanvas.strings==listOf("Bull OB B | 75","fresh"))
    check(p.color==7 && p.textAlign==Paint.Align.LEFT)
    println("OK — native Pine box text, clip, multiline and paint restoration")
}
