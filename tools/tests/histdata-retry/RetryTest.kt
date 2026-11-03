package com.pricealert.dossier.backtest
import java.net.SocketTimeoutException
import java.io.IOException
fun main() {
 var attempts=0; var checks=0; var sleeps=0
 val result=retryHistDataTimeout({checks++},{sleeps++}) { if (++attempts < 3) throw SocketTimeoutException("slow") else "ok" }
 check(result=="ok" && attempts==3 && sleeps==12 && checks>=15)
 attempts=0
 try { retryHistDataTimeout({}, {}) { attempts++; throw SocketTimeoutException("slow") }; error("expected timeout") }
 catch (_: SocketTimeoutException) { check(attempts==3) }
 attempts=0
 try { retryHistDataTimeout({}, {}) { attempts++; throw IOException("invalid") }; error("expected error") }
 catch (_: IOException) { check(attempts==1) }
 attempts=0
 try { retryHistDataTimeout({if (attempts>0) throw IllegalStateException("cancelled")}, {}) {attempts++;throw SocketTimeoutException()} }
 catch (_: IllegalStateException) {check(attempts==1)}
 attempts=0
 retryHistDataTimeout({}, {}) { if (++attempts < 3) throw HistDataHttpException(503) else "ok" }
 check(attempts==3)
 attempts=0
 try { retryHistDataTimeout({}, {}) { attempts++; throw HistDataHttpException(403) }; error("expected error") }
 catch (_: HistDataHttpException) {check(attempts==1)}
 println("OK — timeout and transient HTTP retry, bounded attempts and cancellation")
}
