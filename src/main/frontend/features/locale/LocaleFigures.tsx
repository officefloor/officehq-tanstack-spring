import { useEffect } from 'react';
import type { Locale } from './locale';
import { formatFigure, isFigure } from './locale';

// Figures reach the screen as the server writes them (1234.56) from many features. Rather than
// every feature formatting its own, the whole screen is watched: any element whose whole text is a
// figure is shown in the user's locale. Inputs keep their typed value (a dot), and exports and
// audit lines never pass through here.

/** What each re-written text node held, so switching back restores it. */
const originals = new WeakMap<Text, { source: string; shown: string }>();

function rewrite(node: Text, locale: Locale) {
  const value = node.nodeValue ?? '';
  const seen = originals.get(node);
  // A node already shown in the locale (and untouched since) needs nothing.
  if (seen && seen.shown === value) {
    if (locale === 'en') {
      node.nodeValue = seen.source;
      originals.delete(node);
    }
    return;
  }
  if (seen) originals.delete(node);
  if (locale === 'en' || !isFigure(value)) return;
  const parent = node.parentElement;
  // The cell's whole text must be the figure, not a figure inside a longer text.
  if (!parent || parent.textContent?.trim() !== value.trim()) return;
  if (parent.closest('textarea, script, style')) return;
  const shown = formatFigure(value, locale);
  if (shown === value) return;
  originals.set(node, { source: value, shown });
  node.nodeValue = shown;
}

function walk(root: Node, locale: Locale) {
  if (root.nodeType === Node.TEXT_NODE) {
    rewrite(root as Text, locale);
    return;
  }
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walker.nextNode(); n; n = walker.nextNode()) rewrite(n as Text, locale);
}

/** Shows every figure on the screen in the locale; renders nothing itself. */
export function LocaleFigures({ locale }: { locale: Locale }) {
  useEffect(() => {
    const root = document.body;
    walk(root, locale);
    if (locale === 'en') return;
    const observer = new MutationObserver((records) => {
      for (const r of records) {
        if (r.type === 'characterData') rewrite(r.target as Text, locale);
        else {
          r.addedNodes.forEach((n) => walk(n, locale));
          // A child added or removed changes its parent's whole text.
          walk(r.target, locale);
        }
      }
    });
    observer.observe(root, { subtree: true, childList: true, characterData: true });
    return () => {
      observer.disconnect();
      walk(root, 'en');
    };
  }, [locale]);
  return null;
}
