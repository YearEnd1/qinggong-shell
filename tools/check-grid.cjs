const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const script = new vm.Script(fs.readFileSync(path.join(__dirname, "../app/src/main/assets/grid.js"), "utf8"));

function element(offsetHeight) {
    const node = {offsetHeight, dataset: {}};
    node.style = {setProperty(key, value, priority) {
        assert.equal(key, "height");
        assert.equal(priority, "important");
        node.offsetHeight = parseInt(value, 10);
    }};
    return node;
}
const listeners = {};
const callbacks = [];
const containers = [];
const context = vm.createContext({
    location: {origin: "https://example.org"},
    window: {
        innerHeight: 520,
        addEventListener(name, fn) {listeners[name] = fn;},
        removeEventListener(name) {delete listeners[name];}
    },
    document: {
        documentElement: element(0),
        body: element(900),
        getElementById: () => null,
        querySelector: () => containers[0],
        querySelectorAll: () => containers
    },
    setTimeout(fn) {callbacks.push(fn);}
});
script.runInContext(context);
assert.equal(context.document.documentElement.offsetHeight, 0);
context.location.origin = "https://grid.zzuli.edu.cn";
script.runInContext(context);
script.runInContext(context);
assert.equal(context.document.documentElement.offsetHeight, 520);
assert.equal(callbacks.length, 3);
containers.push(element(0), element(840));
callbacks[0]();
assert.equal(containers[0].offsetHeight, 520);
context.window.innerHeight = 320;
listeners.resize();
assert.equal(containers[0].offsetHeight, 320);
assert.equal(containers[1].offsetHeight, 840);
assert.equal(context.document.body.offsetHeight, 900);
console.log("Grid host, late render and resize checks passed");
