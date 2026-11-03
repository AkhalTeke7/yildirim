package io.ktor.server.routing
import io.ktor.server.application.ApplicationCall
class Route {
    val gets=mutableMapOf<String,suspend Handler.()->Unit>()
    val posts=mutableMapOf<String,suspend Handler.()->Unit>()
}
class Handler(val call:ApplicationCall)
fun Route.get(path:String, block:suspend Handler.()->Unit){gets[path]=block}
fun Route.post(path:String, block:suspend Handler.()->Unit){posts[path]=block}
