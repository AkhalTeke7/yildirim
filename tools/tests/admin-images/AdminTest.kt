package com.pricealert.dossier.data.admin

import android.content.Context
import kotlinx.coroutines.runBlocking
import okhttp3.FakeNetwork
import okhttp3.OkHttpClient

fun main() = runBlocking {
    val base = AdminConfig.BASE_URL
    check(AdminImages.absolute("/api/img/a_B-9") == "$base/api/img/a_B-9")
    check(AdminImages.absolute("$base/api/img/a_B-9") == "$base/api/img/a_B-9")
    val invalid = listOf("", "https://evil.example/api/img/a", "$base.evil.example/api/img/a", "//evil.example/api/img/a",
        "/api/img/../a", "/api/img/a?next=https://evil.example", "$base/api/img/a#x", "$base/api/redirect/a",
        "http://admin.akhal-teke.ir/api/img/a", "$base/api/img/a/b")
    invalid.forEach { check(AdminImages.absolute(it).isEmpty()) { "accepted $it" } }
    check(AdminImages.load("/api/img/a") == null) // before init
    AdminImages.init(OkHttpClient())
    check(!FakeNetwork.redirectsEnabled && !FakeNetwork.sslRedirectsEnabled)
    invalid.forEach { check(AdminImages.load(it) == null) }
    check(FakeNetwork.urls.isEmpty())
    check(AdminImages.load("/api/img/redirect") == null)
    check(FakeNetwork.urls.none { it.contains("evil.example") })
    check(AdminImages.load("/api/img/good", 256) != null)
    val n = FakeNetwork.urls.size
    check(AdminImages.load("$base/api/img/good", 256) != null && FakeNetwork.urls.size == n)
    check(AdminImages.load("/api/img/good", 1280) != null && FakeNetwork.urls.size == n + 1)
    FakeNetwork.reads = 0
    check(AdminImages.load("/api/img/huge") == null)
    check(FakeNetwork.reads in (2 * 1024 * 1024 + 1)..(2 * 1024 * 1024 + 8192))
    println("OK - native Worker URL allowlist, redirects disabled, per-size cache and bounded chunked reads (stubbed HTTP/Android)")

    val context = Context()
    (1L..120L).forEach { InboxStore.queueReceipt(context, "clicked", listOf(it)) }
    InboxStore.queueReceipt(context, "opened", listOf(3, 4))
    val sent = mutableListOf<List<Long>>()
    val sync = ReceiptSync(context) { body ->
        fun bucket(name: String): List<Long> = body.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty()
        val clicked = bucket("clicked")
        check(clicked.size <= 50)
        sent.add(clicked)
        if (sent.size == 1) InboxStore.queueReceipt(context, "clicked", listOf(999)) // arrives in-flight
        true
    }
    sync.flush()
    check(sent.size == 3)
    check(sent.flatten().toSet() == ((1L..120L).toSet() + 999L))
    check(InboxStore.pendingReceipts(context).toList().all { it.isEmpty() })
    InboxStore.queueReceipt(context, "clicked", listOf(500))
    ReceiptSync(context) { false }.flush()
    check(InboxStore.pendingReceipts(context).third == listOf(500L))
    ReceiptSync(context) { true }.flush()
    check(InboxStore.pendingReceipts(context).third.isEmpty())
    println("OK - receipt batches respect Worker's 50-id limit, preserve in-flight additions and retry failures")
}
