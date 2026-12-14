package com.sonido.mobile

import android.app.Application
import android.util.Log
import coil3.EventListener
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import com.sonido.mobile.data.SonidoRepository
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

class SonidoApp : Application(), SingletonImageLoader.Factory {
    val repository: SonidoRepository by lazy { SonidoRepository(this) }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val okHttp = sharedHttpClient

        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttp }))
            }
            .eventListener(object : EventListener() {
                override fun onError(request: ImageRequest, result: ErrorResult) {
                    Log.w("SonidoCoil", "Cover load failed: ${request.data} -> ${result.throwable.message}")
                }
            })
            .build()
    }

    companion object {
        val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(ResilientDns)
                .build()
        }
    }
}

object ResilientDns : Dns {
    private val cache = ConcurrentHashMap<String, Pair<List<InetAddress>, Long>>()
    private val cacheTtlMs = 10 * 60 * 1000L

    override fun lookup(hostname: String): List<InetAddress> {
        runCatching {
            val sys = Dns.SYSTEM.lookup(hostname)
            if (sys.isNotEmpty()) {
                cache[hostname] = sys to System.currentTimeMillis()
                return sys
            }
        }

        cache[hostname]?.let { (cached, ts) ->
            if (System.currentTimeMillis() - ts < cacheTtlMs && cached.isNotEmpty()) {
                return cached
            }
        }

        val resolved = resolveViaDoh(hostname)
        if (resolved.isNotEmpty()) {
            cache[hostname] = resolved to System.currentTimeMillis()
            return resolved
        }

        throw UnknownHostException("Unable to resolve $hostname via system DNS or DoH")
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://8.8.8.8/resolve?name=$encoded&type=A"
        )
        for (endpoint in endpoints) {
            val addrs = runCatching {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("Accept", "application/dns-json")
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching emptyList()
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val answers = JSONObject(body).optJSONArray("Answer") ?: return@runCatching emptyList()
                    val out = ArrayList<InetAddress>(answers.length())
                    for (i in 0 until answers.length()) {
                        val obj = answers.optJSONObject(i) ?: continue
                        val rrType = obj.optInt("type", 0)
                        if (rrType == 1 || rrType == 28) {
                            val data = obj.optString("data").trim()
                            if (data.isNotEmpty()) {
                                runCatching { InetAddress.getByName(data) }.getOrNull()?.let { out.add(it) }
                            }
                        }
                    }
                    out
                } finally {
                    conn.disconnect()
                }
            }.getOrNull().orEmpty()
            if (addrs.isNotEmpty()) return addrs
        }
        return emptyList()
    }
}
