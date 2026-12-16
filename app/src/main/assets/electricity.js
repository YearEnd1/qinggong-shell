// A refresh may reselect the exact room from the last verified reading.
// Never choose a new room, fill a form, or interact with checkout.
(() => {
    if (!["https://h5cloud.17wanxiao.com:18443", "https://h5cloud.17wanxiao.com"].includes(location.origin)
        || document.readyState !== "complete") return null;
    const text = document.body?.innerText || "";
    if (/Access\s+timeout|登录过期|请重新登录/i.test(text)) return "unavailable";
    if (text.includes("暂无，敬请期待") && !/预付费|宿舍购电|缴费房间/.test(text)) return "unavailable";
    if (location.pathname === "/CloudPayment/bill/type.do") {
        const label = text.includes("宿舍购电") ? "宿舍购电" : "预付费";
        if (!text.includes(label)) return null;
        const visited = window.__qinggongCategories ||= new Set();
        if (visited.has(label)) return null;
        const item = Array.from(document.querySelectorAll("li,div,span,p,a")).reverse().find(el =>
            el.innerText?.trim() === label && el.getClientRects().length &&
            !el.closest('button,form,input,[type="submit"],[role="button"]'));
        if (item) {
            visited.add(label);
            item.click();
        }
        return null;
    }
    if (location.pathname !== "/CloudPayment/bill/selectPayProject.do") return null;
    if (!text.includes("宿舍购电") && !document.title.includes("宿舍购电") && !text.includes("剩余电量")) return null;
    const selected = text.split("快捷选择历史缴费房间", 1)[0];
    if (selected.includes("请选择房间")) {
        if (typeof previousRoom !== "string" || !previousRoom || window.__campusRoomRequested) return null;
        if (!text.includes("快捷选择历史缴费房间")) return null;
        const candidates = Array.from(document.querySelectorAll("li,div,span,p")).filter(el =>
            el.innerText?.trim() === previousRoom && el.getClientRects().length &&
            !el.closest('a,button,form,input,[type="submit"],[role="button"]'));
        if (candidates.length && candidates.every(el => el.contains(candidates.at(-1)))) {
            window.__campusRoomRequested = true;
            candidates.at(-1).click();
        }
        return null;
    }
    const room = selected.match(/缴费房间\s*[:：]?\s*([^\n\r:：]{0,80}?房间\s*\d+)/)?.[1];
    if (!room) return null;
    const values = text.match(/(?:剩余电量|电费余额|(?:^|\n)[ \t]*余额)[\s:：()（）元度千瓦时kWh¥￥\d.,+-]{1,40}/gi);
    if (!values) return null;
    return "房间：" + room.trim() + "\n" + values.join("\n");
})()
