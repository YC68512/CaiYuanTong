package com.caityuantong.app.core

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 全 App 统一的 HTTP 客户端。
 *
 * 之前 7 个数据层 Client 各自 `OkHttpClient.Builder()` 并各写一套超时，档位散落、口径不一；
 * 这里按「访问对象的响应特性」收成五档，数值就是原来各 Client 的取值（行为不变）。
 * 新增服务直接复用对应档位，不再自己拼超时；同一档共享一个实例，也就共用连接池与线程池。
 *
 * 注意：调用方仍可用 `client.newBuilder()...build()` 派生（例如教务按次覆盖超时、一卡通/教务挂 CookieJar），
 * 派生实例沿用这里的连接池，不会多开线程。
 */
object CampusHttp {
    /** 常规校园接口（一卡通、洗衣、直饮水）：连接 10s / 读 15s / 整体 22s。 */
    val standard: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    /** 校园公告列表：连接 8s / 读 8s / 整体 14s。 */
    val notices: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(14, TimeUnit.SECONDS)
        .build()

    /** 天气（第三方公开接口）：连接 8s / 读 8s，不设整体超时。 */
    val weather: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /** 学习通：连接 12s / 读 15s / 写 12s，跟随重定向。 */
    val xuexitong: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * 教务：连接 15s / 读 20s / 写 15s。
     * 禁止 HTTPS 被降级重定向到 HTTP（防登录密码走明文）；HTTP→HTTPS 仍跟随。
     */
    val jwxt: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()
}
