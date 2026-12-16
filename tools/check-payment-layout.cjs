// Offline browser fixtures. No school requests, accounts or payment actions.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require("playwright-core");
const script = fs.readFileSync(path.join(__dirname, "../app/src/main/assets/payment-layout.js"), "utf8");

async function main() {
    const browser = await chromium.launch({
        executablePath: process.env.CHROME_PATH, headless: true,
        args: ["--disable-background-networking"]
    });
    try {
        const page = await browser.newPage({ viewport: { width: 360, height: 572 }, serviceWorkers: "block" });
        await page.route("**/*", route => route.fulfill({ contentType: "text/html", body: "<!doctype html><body></body>" }));
        const network = "https://zzzh.net.cn/index/pay/index";
        const card = "https://ecardh5.17wanxiao.com/";
        const payHtml = `<!doctype html><html style="font-size:192px">
            <style>body{margin:0;font-size:36px}header{height:3.7rem}
            ul{list-style:none;margin:0;padding:0;display:flex}li{width:2rem;height:1.4rem}
            section{height:9rem}footer{position:fixed;bottom:0;width:100%;height:1.2rem}</style>
            <header></header><ul><li>A</li><li>B</li><li>C</li></ul><section>Info</section><footer></footer></html>`;
        async function load(url, html) {
            await page.goto(url);
            await page.setContent(html);
            await page.evaluate(script);
            await page.evaluate(script);
        }
        await load(network, payHtml);
        assert.equal(await page.locator("#qinggong-service-layout").count(), 1);
        for (const [width, height] of [[360,572],[320,500],[640,292],[390,760],[360,572]]) {
            await page.setViewportSize({width, height});
            const result = await page.evaluate(() => {
                const tiles = [...document.querySelectorAll("li")].map(el => el.getBoundingClientRect());
                scrollTo(0,document.documentElement.scrollHeight);
                return {
                    overflow: document.documentElement.scrollWidth - innerWidth,
                    center: tiles[1].left + tiles[1].width/2,
                    separate: tiles[0].right <= tiles[1].left && tiles[1].right <= tiles[2].left,
                    inset: document.querySelector("footer").getBoundingClientRect().top -
                        document.querySelector("section").getBoundingClientRect().bottom
                };
            });
            assert.equal(result.overflow, 0);
            assert.ok(result.separate && Math.abs(result.center - width/2) < 1);
            assert.ok(result.inset >= -1);
        }
        for (const site of ["https://zzzh.net.cn/checkout", "https://example.org/index/pay/index",
            "https://kys.zzuli.edu.cn/cas/login", "https://h5cloud.17wanxiao.com:18443/CloudPayment/bill/type.do"]) {
            await load(site, payHtml);
            assert.equal(await page.locator("#qinggong-service-layout").count(), 0);
        }
        await load(network, payHtml.replace("192px","48px"));
        assert.equal(await page.locator("#qinggong-service-layout").count(), 0);
        await load(card, '<!doctype html><style>html{height:0}body,main{height:100%;margin:0}</style><main></main>');
        for (const [width,height] of [[360,572],[640,292],[360,572]]) {
            await page.setViewportSize({width, height});
            await page.waitForFunction(h => document.querySelector("main").offsetHeight === h, height, { timeout: 2000 });
        }
        await load(card, '<!doctype html><html style="height:910px"><body style="height:880px"></body></html>');
        assert.equal(await page.evaluate(() => document.body.offsetHeight), 880);
        console.log("Payment layout checks passed");
    } finally { await browser.close(); }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
