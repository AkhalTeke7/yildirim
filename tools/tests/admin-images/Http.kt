package okhttp3
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.InputStream
import java.util.concurrent.TimeUnit

object FakeNetwork {
    val urls = mutableListOf<String>()
    var reads = 0
    var redirectsEnabled = true
    var sslRedirectsEnabled = true
}
class Request(val url: String) {
    class Builder {
        private var url = ""
        fun url(value: String) = apply { url = value }
        fun build() = Request(url)
    }
}
class ResponseBody(private val size: Int, private val known: Boolean = false) {
    fun contentLength(): Long = if (known) size.toLong() else -1
    fun byteStream(): InputStream = object : ByteArrayInputStream(ByteArray(size) { 1 }) {
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) FakeNetwork.reads += count
            return count
        }
    }
}
class Response(val isSuccessful: Boolean, val body: ResponseBody?) : Closeable { override fun close() = Unit }
class Call(private val request: Request, private val follow: Boolean) {
    fun execute(): Response {
        FakeNetwork.urls.add(request.url)
        if (request.url.endsWith("/redirect")) {
            if (!follow) return Response(false, null)
            FakeNetwork.urls.add("https://evil.example/tracker")
        }
        return Response(true, if (request.url.endsWith("/huge")) ResponseBody(4 * 1024 * 1024) else ResponseBody(24))
    }
}
class OkHttpClient(private val follow: Boolean = true) {
    fun newBuilder() = Builder()
    fun newCall(request: Request) = Call(request, follow)
    class Builder {
        private var follow = true
        fun callTimeout(value: Long, unit: TimeUnit) = apply { }
        fun followRedirects(value: Boolean) = apply { follow = value; FakeNetwork.redirectsEnabled = value }
        fun followSslRedirects(value: Boolean) = apply { FakeNetwork.sslRedirectsEnabled = value }
        fun build() = OkHttpClient(follow)
    }
}
