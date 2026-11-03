package io.ktor.http
class HttpStatusCode(val value:Int) { companion object { val BadRequest=HttpStatusCode(400); val BadGateway=HttpStatusCode(502); val Unauthorized=HttpStatusCode(401) } }
