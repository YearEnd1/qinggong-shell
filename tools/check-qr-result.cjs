// Exercise the shipped page observer with a local event source. No network requests.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const script = new vm.Script(fs.readFileSync(
    require("node:path").join(__dirname, "../app/src/main/assets/qr-result.js"), "utf8"));
const endpoint = "/cas/casSweepCodeLoginAuthorizationController";
function fixture(text = "允许登录\n取消", path = "/cas/openAuth") {
    const location = new URL(path, "https://kys.zzuli.edu.cn");
    const listeners = [];
    const document = {body: {innerText: text}};
    const window = {jQuery: () => ({on: (event, fn) => listeners.push(fn)})};
    const context = vm.createContext({window, location, document, URL, URLSearchParams});
    function read() { return script.runInContext(context); }
    function emit(reply, code = "alreadyAuthorized", status = 200, url = endpoint) {
        for (const fn of listeners) fn({}, {status, ...reply}, {url, data: "code=" + code});
        return read();
    }
    return {read, emit, listeners};
}
const f = fixture();
assert.equal(f.read(), "pending");
assert.equal(f.read(), "pending");
assert.equal(f.listeners.length, 1);
assert.equal(f.emit({responseJSON:{success:true}}, "scan"), "pending");
assert.equal(f.emit({responseJSON:{success:true}}, "alreadyAuthorized", 200, "https://example.org"+endpoint), "pending");
assert.equal(f.emit({responseJSON:{success:true}}, "alreadyAuthorized", 200, "/cas/other"), "pending");
assert.equal(f.emit({responseText: JSON.stringify(JSON.stringify({success:true}))}), "authorized");
assert.equal(f.emit({responseJSON:{success:false}}), "authorized");
for (const [reply, code, status, expected] of [
    [{responseJSON:{success:true}}, "alreadyAuthorized", 200, "authorized"],
    [{responseJSON:{success:false}}, "alreadyAuthorized", 200, "rejected"],
    [{responseJSON:{success:true}}, "cancel", 200, "cancelled"],
    [{responseJSON:{success:"true"}}, "alreadyAuthorized", 200, "unknown"],
    [{responseText:"not-json"}, "alreadyAuthorized", 200, "unknown"],
    [{responseJSON:{success:true}}, "alreadyAuthorized", 500, "unknown"],
]) {
    const page = fixture();
    page.read();
    assert.equal(page.emit(reply, code, status), expected);
}
assert.equal(fixture("二维码已过期").read(), "expired");
assert.equal(fixture("已授权").read(), "authorized");
assert.equal(fixture("取消登录成功").read(), "cancelled");
assert.equal(fixture("登录成功", "/cas/login").read(), null);
console.log("QR observer checks passed");
