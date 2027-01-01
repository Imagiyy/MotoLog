package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.data.routing.HttpResponse
import com.abrar.motolog.data.routing.HttpTransport

/** Records requests and answers Overpass (POST) and Open-Meteo (GET) with canned replies. */
class RouteInfoFakeTransport : HttpTransport {
    data class Call(val method: String, val url: String, val headers: Map<String, String>, val form: Map<String, String> = emptyMap())

    val calls = mutableListOf<Call>()
    var postResponse: HttpResponse = HttpResponse(200, """{"elements":[]}""")
    var getResponse: HttpResponse = HttpResponse(200, "[]")
    var postError: Throwable? = null
    var getError: Throwable? = null

    override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
        calls += Call("GET", url, headers)
        getError?.let { throw it }
        return getResponse
    }

    override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
        calls += Call("POST", url, headers, form)
        postError?.let { throw it }
        return postResponse
    }
}
