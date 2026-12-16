// Layout only. Do not inspect form fields, change page actions or alter zoom.
(() => {
    const root = document.documentElement;
    const body = document.body;
    const id = "qinggong-service-layout";
    if (!root || !body || !document.head || document.getElementById(id)) return;
    let css;
    if (location.origin === "https://zzzh.net.cn" && /^\/index\/pay\/index\/?$/.test(location.pathname)) {
        // This mobile page is 7.5 rem wide. On MuMu it sets a 192px rem on a 360px viewport.
        const width = root.clientWidth;
        if (!width || parseFloat(getComputedStyle(root).fontSize) <= width / 7.5 * 1.25) return;
        // Leave room for the fixed footer. Keep the final instructions scrollable above it.
        css = "html { font-size: 13.333333vw !important; " +
            "font-size: min(13.333333vw, max(44px, 8vh), 64px) !important; " +
            "padding-bottom: 1.25rem; scroll-padding-bottom: 1.25rem; }";
        // Distribute the three plan tiles across a wide viewport.
        css += "ul:has(> li:nth-child(3):last-child) { display: flex; justify-content: space-around; }";
        if (parseFloat(getComputedStyle(body).fontSize) > 24) {
            css += "body { font-size: 0.25rem !important; }";
        }
    } else if (location.origin === "https://ecardh5.17wanxiao.com") {
        // The card app uses percentage heights all the way down from the root.
        if (root.offsetHeight && body.offsetHeight) return;
        const resize = () => {
            const h = window.innerHeight;
            if (h > 0 && (root.offsetHeight !== h || body.offsetHeight !== h)) {
                root.style.height = h + "px";
                body.style.height = h + "px";
            }
        };
        resize();
        if (!window.__qinggongCardResize) {
            window.__qinggongCardResize = resize;
            window.addEventListener("resize", resize);
        }
        return;
    } else return;
    const style = document.createElement("style");
    style.id = id;
    style.textContent = css;
    document.head.appendChild(style);
})();
