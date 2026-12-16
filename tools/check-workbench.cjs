// Offline DOM fixture for the read-only workbench text mask.
const assert = require("node:assert/strict");
const path = require("node:path");
const { chromium } = require("playwright-core");

async function main() {
    const browser = await chromium.launch({
        executablePath: process.env.CHROME_PATH, headless: true,
        args: ["--disable-background-networking"]
    });
    try {
        const page = await browser.newPage({ serviceWorkers: "block" });
        await page.route("**/*", route => route.abort());
        await page.setContent(`<p>123456789012 / 1234567890123</p>
            <textarea>123456789012</textarea><input value="123456789012">
            <div contenteditable>123456789012</div><a href="/123456789012">链接</a>
            <iframe srcdoc="<span>123456789012</span>"></iframe>`);
        const file = path.join(__dirname, "../app/src/main/assets/workbench.js");
        await page.addScriptTag({ path: file });
        await page.addScriptTag({ path: file });
        assert.equal(await page.textContent("p"), "1234****9012 / 1234567890123");
        assert.equal(await page.inputValue("textarea"), "123456789012");
        assert.equal(await page.inputValue("input"), "123456789012");
        assert.equal(await page.textContent("div"), "123456789012");
        assert.equal(await page.getAttribute("a", "href"), "/123456789012");
        assert.equal(await page.frameLocator("iframe").locator("span").textContent(), "1234****9012");
        await page.evaluate(() => {
            document.querySelector("p").firstChild.data = "111122223333";
            document.body.insertAdjacentHTML("beforeend", "<b>333322221111</b>");
        });
        assert.equal(await page.textContent("p"), "1111****3333");
        assert.equal(await page.textContent("b"), "3333****1111");
        console.log("Workbench masking checks passed");
    } finally {
        await browser.close();
    }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
