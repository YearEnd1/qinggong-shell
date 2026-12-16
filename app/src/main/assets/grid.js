// Restore collapsed uni-app containers without changing any form controls.
(() => {
    if (location.origin !== "https://grid.zzuli.edu.cn" || window.__campusGrid) return;
    const fit = () => {
        const height = window.innerHeight;
        if (height < 1) return;
        const page = document.querySelector("uni-page");
        const containers = [document.documentElement, document.body, document.getElementById("app"),
            ...document.querySelectorAll("uni-app,uni-page,uni-page-wrapper,uni-page-body")];
        for (const element of containers) {
            if (!element) continue;
            if (element.offsetHeight < 2 || element.dataset.campusHeight) {
                element.style.setProperty("height", height + "px", "important");
                element.dataset.campusHeight = "true";
            }
        }
        if (page) window.removeEventListener("load", fit);
    };
    window.__campusGrid = true;
    fit();
    window.addEventListener("load", fit);
    window.addEventListener("resize", fit);
    [250, 950, 2500].forEach(ms => setTimeout(fit, ms));
})();
