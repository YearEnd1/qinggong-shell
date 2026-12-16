// Adapted from the Rust client. Return only schedule fields to the active import view.
(receive => {
    if (location.origin !== "https://jwh5.zzuli.edu.cn" ||
        !location.pathname.startsWith("/kingoh5/xiqueer/")) return null;
    const isSchedule = input => {
        try {
            const url = new URL(input, document.baseURI);
            return url.origin === "https://jwgl.zzuli.edu.cn" &&
                   url.pathname === "/wap/mycourseschedule.action";
        } catch (_) { return false; }
    };
    if (!window.__campusTimetableHook) {
        const state = window.__campusTimetableHook = {clicked: false};
        const requests = new WeakSet();
        const proto = XMLHttpRequest.prototype;
        const open = proto.open, send = proto.send;
        proto.open = function(method, url) {
            requests.delete(this);
            if (isSchedule(url)) requests.add(this);
            return open.apply(this, arguments);
        };
        proto.send = function() {
            if (requests.has(this)) this.addEventListener("load", function() {
                if (this.status !== 200 || !isSchedule(this.responseURL)) return;
                if (this.responseType === "json") receive(JSON.stringify(this.response));
                else if (!this.responseType || this.responseType === "text") receive(this.responseText);
            }, {once: true});
            return send.apply(this, arguments);
        };
        if (window.fetch) {
            const fetch = window.fetch;
            window.fetch = function(input) {
                const pending = fetch.apply(this, arguments);
                if (isSchedule(input && input.url || input)) pending.then(response => {
                    if (response.ok && isSchedule(response.url))
                        return response.clone().text().then(receive);
                }).catch(() => {});
                return pending;
            };
        }
        const clickMenu = () => {
            const item = [...document.querySelectorAll("uni-view")].find(e => e.textContent.trim() === "个人课表");
            if (item && item.parentElement && !state.clicked) {
                state.clicked = true;
                item.parentElement.click();
            }
        };
        if (document.documentElement) {
            const observer = new MutationObserver(() => {
                clickMenu();
                if (state.clicked) observer.disconnect();
            });
            observer.observe(document.documentElement, {childList:true, subtree:true});
        }
        clickMenu();
    }
    return window.__campusTimetableHook.result || true;
})(raw => {
    const fields = (row, keys) => Object.fromEntries(keys
        .filter(key => typeof row[key] === "string" || typeof row[key] === "number")
        .map(key => [key, row[key]]));
    try {
        const table = JSON.parse(raw);
        const payload = fields(table, ["xn", "xq", "zc", "maxzc", "maxjc", "qssj", "jssj"]);
        for (let day = 1; day <= 7; day++) {
            const key = "week" + day;
            if (Array.isArray(table[key])) payload[key] = table[key]
                .filter(row => row && typeof row === "object")
                .map(row => fields(row, ["kcdm", "kcmc", "rkjs", "skdd", "xq", "jcdm", "jcxx", "skzs", "dsz", "beginTime"]));
        }
        if (!Object.keys(payload).some(key => /^week[1-7]$/.test(key))) throw Error();
        // Wait for the page to paint the matching period labels. Only forward
        // a number and time range when they occur together in one visible label.
        const readSections = () => {
            const sections = new Map();
            const label = /^(?:第\s*)?(\d{1,2})\s*(?:节)?\s*[（(]?\s*((?:[01]\d|2[0-3]):[0-5]\d)\s*[-~—–至]\s*((?:[01]\d|2[0-3]):[0-5]\d)\s*[)）]?$/;
            for (const node of document.querySelectorAll("th,td,uni-view,uni-text,div,span")) {
                if (node.childElementCount > 5 || !node.getClientRects().length) continue;
                const match = label.exec((node.innerText || "").trim());
                if (match && +match[1] > 0 && match[2] < match[3])
                    sections.set(+match[1], match[2] + "-" + match[3]);
            }
            return Array.from(sections, ([jc, time]) => ({jc, time}));
        };
        const send = () => { window.__campusTimetableHook.result = payload; };
        const deadline = performance.now() + 750;
        const afterRender = () => {
            let sections;
            try { sections = readSections(); } catch (_) { send(); return; }
            if (sections.length) payload.sections = sections;
            else if (performance.now() < deadline) { setTimeout(afterRender, 100); return; }
            send();
        };
        setTimeout(afterRender, 0);
    } catch (_) {
        window.__campusTimetableHook.result = {error: true};
    }
});
