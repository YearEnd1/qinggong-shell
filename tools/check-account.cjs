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
const attrs = {};
const root = {style:{}, toggleAttribute(k, v) { attrs[k] = v; }};
for (const dark of [true,false]) {
    const js = script("fun webAppearance").replaceAll("$dark", String(dark));
    vm.runInNewContext(js, {location:new URL(home), document:{documentElement:root}});
    assert.equal(attrs["data-campus-dark"], dark);
    assert.equal(root.style.colorScheme, dark ? "dark" : "only light");
    vm.runInNewContext(js, {location:new URL("https://other.example/"), document:{documentElement:{}}});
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
    } finally { await browser.close(); }
}
checkMobile().then(() => console.log("Account navigation, mobile layout and theme checks passed"))
    .catch(error => { console.error(error); process.exitCode = 1; });
