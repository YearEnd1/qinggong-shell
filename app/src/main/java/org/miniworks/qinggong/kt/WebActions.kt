package org.miniworks.qinggong.kt

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

// Only the official form switches mode. Never access form values or submit the form.
internal const val LOGIN_STYLE = """(() => {
    if (location.origin !== 'https://kys.zzuli.edu.cn' || location.pathname !== '/cas/login') return false;
    if (!document.getElementById('campus-login-style')) {
        const style = document.createElement('style');
        style.id = 'campus-login-style';
        style.textContent = '.announceErr,#msg:not(:empty),#phoneMsg:not(:empty){color:#fff!important;background:#711b17!important;font-size:16px!important;line-height:1.5!important;padding:6px;border-radius:6px}.announce{padding-bottom:24px!important}.loginChange li{min-height:44px;cursor:pointer}';
        document.head.appendChild(style);
    }
    return document.querySelectorAll('.loginChange > li').length >= 2;
})()"""

internal fun loginTabScript(label: String): String {
    require(label == "账号登录" || label == "手机号登录")
    return """(() => {
        if (location.origin !== 'https://kys.zzuli.edu.cn' || location.pathname !== '/cas/login') return;
        const item = Array.from(document.querySelectorAll('.loginChange > li'))
            .find(el => el.textContent.trim() === '$label');
        if (item) { item.click(); window.scrollTo(0,0); }
    })()"""
}

internal data class WalletLink(val name: String, val pkg: String, val url: String)
internal fun walletGateway(raw: String): Boolean {
    val url = raw.toHttpUrlOrNull() ?: return false
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        '\\' in raw || raw.any { it.isISOControl() }) return false
    return url.host in setOf("wx.tenpay.com", "mclient.alipay.com", "mapi.alipay.com",
        "render.alipay.com", "wappaygw.alipay.com", "openapi.alipay.com")
}

internal fun walletLink(from: String, url: String): WalletLink? {
    val page = from.toHttpUrlOrNull() ?: return null
    if (!trustedNavigation(from, true) && !(page.isHttps && page.host == "zzzh.net.cn" && page.port == 443) &&
        !walletGateway(from)) return null
    if (page.host == "kys.zzuli.edu.cn" || url.length > 16384 || url.any { it.isISOControl() }) return null
    if (page.username.isNotEmpty() || page.password.isNotEmpty() || '\\' in from) return null
    // Validate only the destination. Some providers supply unescaped JSON in the query.
    val target = runCatching { URI(url.substringBefore('?')) }.getOrNull() ?: return null
    if (target.userInfo != null || target.port != -1 || target.fragment != null ||
        url.substringAfter('?', "").isBlank()) return null
    return when {
        target.scheme == "weixin" && target.host == "wap" && target.rawPath == "/pay" ->
            WalletLink("微信", "com.tencent.mm", url)
        target.scheme in setOf("alipays", "alipay") &&
            ((target.host == "platformapi" && target.rawPath.equals("/startapp", true)) ||
                (target.host == "alipayclient" && target.rawPath in setOf("", "/"))) ->
            WalletLink("支付宝", "com.eg.android.AlipayGphone", url)
        else -> null
    }
}

internal fun accountPage(page: String): String {
    require(page == "password" || page == "userinfo")
    return "https://kys.zzuli.edu.cn/authentication/login/casLogin?toUrl=" +
        "https%3A%2F%2Fkys.zzuli.edu.cn%2Fauthentication%2Fauthentication%2Fviews%2Fuserinfo%2F$page.html"
}

// Follow only the navigation link the school provides after determining binding status.
// Never read an account field, request an SMS or submit a form.
internal const val OPEN_PHONE_FORM = """(() => {
    if (location.origin !== 'https://kys.zzuli.edu.cn' ||
        location.pathname !== '/authentication/authentication/views/userinfo/userinfo.html' ||
        window.__campusPhoneRoute) return;
    window.__campusPhoneRoute = true;
    let attempts = 0;
    const follow = () => {
        const link = document.querySelector('a#phoneBtn[href]');
        if (link && ['./changePhone.html', './bindPhone.html'].includes(link.getAttribute('href'))) {
            const next = new URL(link.getAttribute('href'), location.href);
            location.replace(next.href);
            return;
        }
        if (++attempts < 60) setTimeout(follow, 150);
    };
    follow();
})()"""

internal const val ACCOUNT_STYLE = """(() => {
    if (location.origin !== 'https://kys.zzuli.edu.cn' ||
        !/^\/authentication\/authentication\/views\/userinfo\/(password|userinfo|changePhone|bindPhone)\.html$/.test(location.pathname) ||
        document.getElementById('campus-account')) return;
    const style = document.createElement('style');
    style.id = 'campus-account';
    style.textContent = '@media(max-width:760px){' +
        'html,body,.layui-main,.layui-fluid,.layui-card,.layui-card-body,.layui-form,.layui-row{min-width:0!important;max-width:100%!important;width:auto!important;box-sizing:border-box}' +
        '.header_user .logo{font-size:14px!important;padding-left:10px!important}.header_user .layui-nav{padding:0!important}' +
        '.layui-fluid{padding:12px!important;margin:auto!important}.layui-card-body{padding:12px!important}' +
        '.layui-form-item{margin:0 0 16px!important}.layui-form-label,.layui-input-inline,.layui-input-block,.layui-form-mid{float:none!important;display:block!important;margin:0!important;width:100%!important;box-sizing:border-box;text-align:left!important}' +
        '.layui-form-label{padding:6px 0!important;height:auto!important}.layui-input,.layui-btn{min-height:44px;border-radius:10px!important}.layui-form-mid{white-space:normal!important}.layui-footer{position:static!important}' +
        '.layui-card{border-radius:14px!important;box-shadow:none!important}.layui-btn{line-height:44px!important;max-width:100%!important}.layui-input{font-size:16px!important}}' +
        'html[data-campus-dark] body,html[data-campus-dark]{background:#000!important;color:#f5f5f7!important}' +
        'html[data-campus-dark] :is(.layui-card,.layui-card-body,.layui-form,.layui-card-header,.layui-footer,.layui-layer,.layui-layer-title){background:#1c1c1e!important;color:#f5f5f7!important;border-color:#38383a!important}' +
        'html[data-campus-dark] :is(.layui-form-label,.layui-form-mid,.layui-text){color:#dedee3!important}' +
        'html[data-campus-dark] :is(.layui-input,.layui-btn-primary){background:#2c2c2e!important;color:#fff!important;border-color:#48484a!important}' +
        'html[data-campus-dark] .layui-input::placeholder{color:#ababaf!important}' +
        'html[data-campus-dark] .layui-btn:not(.layui-btn-primary,.layui-btn-disabled){background:#0a64c9!important;color:white!important}';
    document.head.appendChild(style);
})()"""

internal fun webAppearance(dark: Boolean) = """(() => {
    const root = document.documentElement;
    if (!root || location.protocol !== 'https:') return;
    const site = location.hostname;
    if (!(site.endsWith('.zzuli.edu.cn') || ['zzzh.net.cn','h5cloud.17wanxiao.com','ecardh5.17wanxiao.com'].includes(site))) return;
    root.toggleAttribute('data-campus-dark', $dark);
    root.style.colorScheme = $dark ? 'dark' : 'only light';
})()"""
