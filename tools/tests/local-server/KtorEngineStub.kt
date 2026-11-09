package io.ktor.server.engine

import io.ktor.server.application.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.GlobalScope
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

interface ApplicationEngine {
    open class Configuration {
        var shutdownGracePeriod: Long = 1000
        var shutdownTimeout: Long = 5000
    }
    fun start(wait: Boolean = false): ApplicationEngine
    fun stop(gracePeriodMillis: Long = 1000, timeoutMillis: Long = 5000)
}

interface ApplicationEngineFactory<out TEngine : ApplicationEngine, TConfiguration : ApplicationEngine.Configuration> {
    fun create(
        parentCoroutineContext: CoroutineContext,
        host: String,
        port: Int,
        watchPaths: List<String>,
        configure: TConfiguration.() -> Unit,
        module: Application.() -> Unit,
    ): TEngine
}

fun <TEngine : ApplicationEngine, TConfiguration : ApplicationEngine.Configuration> embeddedServer(
    factory: ApplicationEngineFactory<TEngine, TConfiguration>,
    port: Int = 80,
    host: String = "0.0.0.0",
    watchPaths: List<String> = listOf(""),
    configure: TConfiguration.() -> Unit = {},
    module: Application.() -> Unit,
): TEngine = GlobalScope.embeddedServer(factory, port, host, watchPaths, EmptyCoroutineContext, configure, module)

fun <TEngine : ApplicationEngine, TConfiguration : ApplicationEngine.Configuration> CoroutineScope.embeddedServer(
    factory: ApplicationEngineFactory<TEngine, TConfiguration>,
    port: Int = 80,
    host: String = "0.0.0.0",
    watchPaths: List<String> = listOf(""),
    parentCoroutineContext: CoroutineContext = EmptyCoroutineContext,
    configure: TConfiguration.() -> Unit = {},
    module: Application.() -> Unit,
): TEngine = factory.create(
    coroutineContext + parentCoroutineContext,
    host,
    port,
    watchPaths,
    configure,
    module,
)
