package com.pricealert.dossier.remote

import java.util.Collections
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun main() = runBlocking {
    repeat(5) {
        val source = MutableSharedFlow<Int>(extraBufferCapacity = 256)
        val received = Collections.synchronizedList(mutableListOf<Int>())
        val collecting = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            source.coalesced(15).collect { received.add(it) }
        }
        source.subscriptionCount.first { it > 0 }
        repeat(100) { source.emit(it); delay(2) }
        delay(100)
        collecting.cancelAndJoin()
        val events = received.toList()
        check(events.isNotEmpty() && events.first() == 0 && events.last() == 99) { "missing leading/trailing values: $events" }
        check(events.zipWithNext().all { (a, b) -> a < b }) { "stale event followed a newer update: $events" }
    }
    println("OK — coalesced live updates stay ordered and deliver latest value")
}
