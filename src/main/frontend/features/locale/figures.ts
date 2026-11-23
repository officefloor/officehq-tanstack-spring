import type { Locale } from './locale';
import { showFigure } from './locale';

/**
 * Shows every figure on the screen in the locale. Features render their figures as plain text
 * ("1234.56"); rather than each one formatting its own, every text node whose whole text is a
 * figure is re-shown in the locale, and kept so as the screen re-renders. Each re-shown node
 * remembers its own text, so going back to 'en' (or stopping) restores exactly what was there.
 */
export function showFiguresIn(root: Node, locale: Locale): () => void {
  // Each node re-shown: the text the app put there, and what it is shown as.
  const shown = new Map<Text, { raw: string; as: string }>();

  const visit = (node: Text) => {
    const text = node.nodeValue ?? '';
    const was = shown.get(node);
    if (was && text === was.as) return; // still as we left it
    const as = showFigure(text, locale);
    if (as === text) {
      shown.delete(node);
      return;
    }
    shown.set(node, { raw: text, as });
    node.nodeValue = as;
  };

  const walk = (node: Node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      visit(node as Text);
      return;
    }
    const texts = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
    for (let t = texts.nextNode(); t; t = texts.nextNode()) visit(t as Text);
  };

  if (locale === 'en') return () => {};

  walk(root);
  const observer = new MutationObserver((records) => {
    for (const r of records) {
      if (r.type === 'characterData') visit(r.target as Text);
      else r.addedNodes.forEach(walk);
    }
    // Forget nodes that have left the screen.
    for (const node of shown.keys()) if (!node.isConnected) shown.delete(node);
  });
  observer.observe(root, { subtree: true, childList: true, characterData: true });

  return () => {
    observer.disconnect();
    for (const [node, { raw, as }] of shown) if (node.nodeValue === as) node.nodeValue = raw;
    shown.clear();
  };
}
