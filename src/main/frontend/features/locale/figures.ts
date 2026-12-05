import type { Locale } from './localeQuery';

// Figures (amounts, dues, totals, rates, shares, cuts) are computed and kept as plain strings with a
// dot and two decimals ("1234.56"); entries, exports and audit lines all use that form. Only what
// the screen shows a user is localised: under 'de' any element whose whole text is such a figure
// shows it as "1.234,56". This is done once here, at the display layer, so every figure cell —
// present and future — follows the user's locale without each feature formatting its own.

const FIGURE = /^(-?)(\d+)\.(\d{2})$/;
const SKIP = 'input, textarea, select, option, script, style';

/** A plain figure ("1234.56") as the locale shows it; anything else unchanged. */
export function formatFigure(text: string, locale: Locale): string {
  const m = FIGURE.exec(text);
  if (!m || locale === 'en') return text;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+$)/g, '.')},${m[3]}`;
}

/** The plain text each localised text node was given, and what it was shown as. */
const shownAs = new WeakMap<Text, { plain: string; shown: string }>();

function localise(node: Text, locale: Locale): void {
  const parent = node.parentElement;
  const value = node.nodeValue ?? '';
  if (!parent || parent.closest(SKIP)) return;
  const trimmed = value.trim();
  // Only a cell whose whole text is the figure.
  if (trimmed === '' || (parent.textContent ?? '').trim() !== trimmed) return;
  const shown = formatFigure(trimmed, locale);
  if (shown === trimmed) return;
  const next = value.replace(trimmed, shown);
  shownAs.set(node, { plain: value, shown: next });
  node.nodeValue = next;
}

function textNodes(root: Node): Text[] {
  if (root.nodeType === Node.TEXT_NODE) return [root as Text];
  const out: Text[] = [];
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walker.nextNode(); n; n = walker.nextNode()) out.push(n as Text);
  return out;
}

/** Put back the plain figures this module localised under root. */
function restore(root: Node): void {
  for (const node of textNodes(root)) {
    const s = shownAs.get(node);
    if (s && node.nodeValue === s.shown) node.nodeValue = s.plain;
    shownAs.delete(node);
  }
}

/**
 * Show the figures under root in the locale, keeping them so as the screen re-renders. Returns the
 * function that stops and puts the plain figures back.
 */
export function localiseFigures(root: Node, locale: Locale): () => void {
  if (locale === 'en') return () => {};
  for (const n of textNodes(root)) localise(n, locale);
  const observer = new MutationObserver((mutations) => {
    for (const m of mutations) {
      if (m.type === 'characterData') {
        localise(m.target as Text, locale);
      } else {
        // An added or removed child can make its parent's whole text a figure.
        for (const n of textNodes(m.target)) localise(n, locale);
      }
    }
  });
  observer.observe(root, { subtree: true, childList: true, characterData: true });
  return () => {
    observer.disconnect();
    restore(root);
  };
}
