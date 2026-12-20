'use strict';
/* Banane Client Launcher – übersetzt die Oberfläche automatisch. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. */
(function () {
  const ATTRS = ['placeholder', 'title', 'aria-label'];
  const SKIP = '[data-no-i18n], script, style, svg';
  const textRec = new WeakMap();
  const attrRec = new WeakMap();

  function skipped(el) {
    return !el || (el.closest && el.closest(SKIP));
  }

  function text(node) {
    if (skipped(node.parentElement)) return;
    let rec = textRec.get(node);
    if (!rec || node.data !== rec.out) rec = { orig: node.data };
    rec.out = I18N.tr(rec.orig);
    textRec.set(node, rec);
    if (node.data !== rec.out) node.data = rec.out;
  }

  function attrs(el) {
    if (skipped(el)) return;
    let recs = attrRec.get(el);
    for (const a of ATTRS) {
      if (!el.hasAttribute(a)) continue;
      const cur = el.getAttribute(a);
      if (!recs) recs = {};
      let rec = recs[a];
      if (!rec || cur !== rec.out) rec = { orig: cur };
      rec.out = I18N.tr(rec.orig);
      recs[a] = rec;
      if (cur !== rec.out) el.setAttribute(a, rec.out);
    }
    if (recs) attrRec.set(el, recs);
  }

  function walk(root) {
    if (root.nodeType === Node.TEXT_NODE) return text(root);
    if (root.nodeType !== Node.ELEMENT_NODE) return;
    attrs(root);
    const tw = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    let n;
    while ((n = tw.nextNode())) {
      if (n.nodeType === Node.TEXT_NODE) text(n);
      else attrs(n);
    }
  }

  let titleOrig = document.title;
  function translateTitle() {
    document.title = I18N.tr(titleOrig);
  }

  const observer = new MutationObserver((list) => {
    for (const m of list) {
      if (m.type === 'characterData') text(m.target);
      else if (m.type === 'attributes') attrs(m.target);
      else m.addedNodes.forEach(walk);
    }
  });

  window.applyLanguage = (code) => {
    I18N.setLang(code);
    document.documentElement.lang = code;
    walk(document.body);
    translateTitle();
  };
  window.setDocTitle = (t) => {
    titleOrig = t;
    translateTitle();
  };
  observer.observe(document.body, { subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ATTRS });
})();
