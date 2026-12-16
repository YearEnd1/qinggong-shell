package org.miniworks.qinggong.kt

internal const val DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
    "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

val loginTarget = WebTarget("统一身份认证", CAS, login = true)
