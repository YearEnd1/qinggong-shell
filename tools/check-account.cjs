// Test the exact WebView scripts offline. No real account, login or text message.
const fs = require("node:fs");
const vm = require("node:vm");
const assert = require("node:assert/strict");
const path = require("node:path");
const code = fs.readFileSync(path.join(__dirname, "../app/src/main/java/org/miniworks/qinggong/kt/WebActions.kt"), "utf8");
function script(name) {
    const start = code.indexOf('"""', code.indexOf(name)) + 3;
    assert.ok(start > 2);
    return code.slice(start, code.indexOf('"""', start));
}
const origin = "https://kys.zzuli.edu.cn";
const base = "/authentication/authentication/views/userinfo/";
const home = origin + base + "userinfo.html";
function route(url, href, delay = 0) {
    let calls = 0;
    const changes = [];
    const location = new URL(url);
    location.replace = next => changes.push(next);
    const document = {
        querySelector(selector) {
            assert.equal(selector, 'a#phoneBtn[href]');
            if (++calls <= delay) return null;
            return {getAttribute: () => href};
        }
    };
    const context = vm.createContext({document, location, URL, window:{}, setTimeout: fn => fn()});
    const js = script("OPEN_PHONE_FORM");
    vm.runInContext(js, context);
    vm.runInContext(js, context);
    return changes;
}
for (const action of ["changePhone.html","bindPhone.html"]) {
    assert.deepEqual(route(home, "./" + action, 3), [origin + base + action]);
}
for (const unsafe of ["javascript:alert(1)", "https://other.example/changePhone.html", "./password.html", "./changePhone.html?next=x"]) {
    assert.deepEqual(route(home, unsafe), []);
}
assert.deepEqual(route(home.replace("kys.", "fake."), "./changePhone.html"), []);
assert.deepEqual(route(home.replace("userinfo.html","changePhone.html"), "./changePhone.html"), []);
assert.deepEqual(route(home, "./changePhone.html", 61), []);
async function checkPalette(page) {
    // Test the raw HTTP guard without a browser automatically upgrading to HTTPS.
    vm.runInNewContext(script("fun webAppearance").replaceAll("$dark","true"), {
        location:new URL("http://info.zzuli.edu.cn/"), document:{documentElement:{}}
    });
    const theme = dark => page.evaluate(script("fun webAppearance").replaceAll("$dark", String(dark)));
    const css = (target, prop) => page.locator(target).evaluate((el, name) => getComputedStyle(el)[name], prop);
    const flush = () => page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(done))));
    for (const url of ["https://kys.zzuli.edu.cn/cas/login", "https://zzzh.net.cn/index/pay/index",
        "https://h5cloud.17wanxiao.com:18443/", "https://ecardh5.17wanxiao.com/", "https://info.zzuli.edu.cn/"]) {
        await page.goto(url);
        await page.setContent(`<style>body{background:white;color:#333}
            .card{background:white;color:#222}.selected{background:#0575df;color:white}</style>
            <header style="background-image:url(data:,);height:30px"><strong>校园</strong></header>
            <div class="card"><input value="sample"><img><canvas></canvas><span style="color:#777">内容</span></div>`);
        await theme(true);
        await theme(true);
        assert.equal(await page.locator("#campus-web-palette").count(), 1);
        if (url.includes("zzzh.net.cn")) {
            await page.evaluate(() => document.querySelector("header").style.height = "120px");
            await flush();
            assert.equal(await css("strong","color"), "rgb(18, 25, 35)");
        }
        assert.equal(await css(".card","backgroundColor"), "rgb(28, 28, 30)");
        assert.equal(await css(".card","color"), "rgb(245, 245, 247)");
        assert.equal(await css("span","color"), "rgb(182, 182, 187)");
        assert.equal(await page.locator("img[data-campus-ui],canvas[data-campus-ui]").count(), 0);
        await page.evaluate(() => {
            document.querySelector(".card").classList.add("selected");
            document.body.insertAdjacentHTML("beforeend", '<section class="card">异步内容</section>');
        });
        await flush();
        assert.equal(await css(".selected","backgroundColor"), "rgb(5, 117, 223)");
        assert.equal(await css("section","backgroundColor"), "rgb(28, 28, 30)");
        await theme(false);
        await page.evaluate(() => document.body.insertAdjacentHTML("beforeend", '<article class="card"></article>'));
        await flush();
        assert.equal(await page.locator("[data-campus-ui],[data-campus-banner],[data-campus-dark],#campus-web-palette").count(), 0);
        assert.equal(await css("section","backgroundColor"), "rgb(255, 255, 255)");
        assert.equal(await page.locator("input").inputValue(), "sample");
    }
    for (const url of ["https://wx.tenpay.com/", "https://mclient.alipay.com/",
        "https://kys.zzuli.edu.cn.example.org/", "https://zzzh.net.cn:8443/"]) {
        await page.goto(url);
        await theme(true);
        assert.equal(await page.locator("[data-campus-dark],#campus-web-palette").count(), 0, page.url());
    }
}
async function checkMobile() {
    const {chromium} = require("playwright-core");
    const browser = await chromium.launch({executablePath: process.env.CHROME_PATH, headless: true});
    try {
        const page = await browser.newPage({serviceWorkers:"block"});
        const requests = [];
        await page.route("**/*", route => {
            requests.push(route.request().url());
            return route.fulfill({contentType:"text/html; charset=utf-8", body:
                route.request().url() === home ? '<a id="phoneBtn">更换手机号码</a>' :
                '<style>body{min-width:980px}.layui-input-block{margin-left:140px;width:500px}</style>' +
                '<div class="layui-card"><div class="layui-input-block"><input class="layui-input" style="width:100%"></div>' +
                '<button class="layui-btn">获取验证码</button></div>'});
        });
        await page.goto(home);
        await page.evaluate(script("OPEN_PHONE_FORM"));
        await page.evaluate(() => document.querySelector("#phoneBtn").setAttribute("href","./changePhone.html"));
        await page.waitForURL(origin + base + "changePhone.html", {timeout:4000});
        await page.evaluate(script("ACCOUNT_STYLE"));
        await page.evaluate(script("ACCOUNT_STYLE"));
        assert.equal(await page.locator("#campus-account").count(), 1);
        for (const width of [320,360,430]) {
            await page.setViewportSize({width,height:640});
            for (const dark of [true,false]) {
                await page.evaluate(script("fun webAppearance").replaceAll("$dark", String(dark)));
                const state = await page.evaluate(() => ({
                    bg: getComputedStyle(document.querySelector(".layui-card")).backgroundColor,
                    fits: document.documentElement.scrollWidth <= innerWidth,
                    height: document.querySelector("button").offsetHeight
                }));
                assert.equal(state.bg === "rgb(28, 28, 30)", dark);
                assert.ok(state.fits && state.height >= 44);
            }
        }
        assert.deepEqual(requests, [home, origin + base + "changePhone.html"]);
        await checkPalette(page);
    } finally { await browser.close(); }
}
checkMobile().then(() => console.log("Account navigation, mobile layout and theme checks passed"))
    .catch(error => { console.error(error); process.exitCode = 1; });
