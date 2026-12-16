// Run only inside the school confirmation page. Return a status, never the reply or request body.
(() => {
    if (location.origin !== "https://kys.zzuli.edu.cn" || location.pathname !== "/cas/openAuth") return null;
    if (window.__qinggongQrStatus) return window.__qinggongQrStatus();

    let result = null;
    let observing = false;
    function completed(event, xhr, options) {
        if (result) return;
        let url;
        try { url = new URL(options.url, location.href); } catch (_) { return; }
        if (url.origin !== location.origin ||
            url.pathname !== "/cas/casSweepCodeLoginAuthorizationController") return;
        const action = new URLSearchParams(options.data).get("code") || url.searchParams.get("code");
        if (action !== "alreadyAuthorized" && action !== "cancel") return;
        if (xhr.status !== 200) { result = "unknown"; return; }
        let reply = xhr.responseJSON ?? xhr.responseText;
        try {
            for (let n = 0; n < 2 && typeof reply === "string"; n++) reply = JSON.parse(reply);
        } catch (_) { result = "unknown"; return; }
        if (reply?.success === true) result = action === "cancel" ? "cancelled" : "authorized";
        else result = reply?.success === false ? "rejected" : "unknown";
    }
    window.__qinggongQrStatus = () => {
        if (result) return result;
        if (!observing && typeof window.jQuery === "function") {
            window.jQuery(document).on("ajaxComplete.qinggongQr", completed);
            observing = true;
        }
        // Some CAS versions show a result in place without sending a jQuery event.
        const text = document.body?.innerText || "";
        if (/已取消授权|已取消登录|取消授权成功|取消登录成功/.test(text)) return "cancelled";
        if (/二维码.{0,8}(失效|过期)/.test(text)) return "expired";
        if (/授权失败|登录失败|登陆失败/.test(text)) return "rejected";
        if (text.split(/\n/).some(line => /^(?:授权成功|已授权|已允许登录|登[录陆]成功)[！!。]?$/.test(line.trim())))
            return "authorized";
        return "pending";
    };
    return window.__qinggongQrStatus();
})()
