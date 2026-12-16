// Mask rendered text only. Form values and navigation URLs belong to the portal.
(() => {
    function watch(doc) {
        if (!doc.body || doc.__workbenchMask) return;
        doc.__workbenchMask = true;
        function mask(node) {
            if (node.parentElement?.closest('script,style,textarea,select,option,input,[contenteditable]')) return;
            const value = node.data.replace(/\d+/g, digits => digits.length === 12
                ? digits.slice(0, 4) + '****' + digits.slice(-4) : digits);
            if (value !== node.data) node.data = value;
        }
        function scan(root) {
            if (root.nodeType === Node.TEXT_NODE) return mask(root);
            if (root.nodeType !== Node.ELEMENT_NODE) return;
            const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT);
            while (walker.nextNode()) mask(walker.currentNode);
            const frames = root.matches('iframe') ? [root] : root.querySelectorAll('iframe');
            for (const frame of frames) {
                const loaded = () => { if (frame.contentDocument) watch(frame.contentDocument); };
                loaded();
                if (!frame.__workbenchLoad) {
                    frame.__workbenchLoad = true;
                    frame.addEventListener('load', loaded);
                }
            }
        }
        scan(doc.body);
        new MutationObserver(changes => {
            for (const change of changes) {
                if (change.type === 'characterData') mask(change.target);
                else change.addedNodes.forEach(scan);
            }
        }).observe(doc.body, { subtree: true, childList: true, characterData: true });
    }
    watch(document);
})();
