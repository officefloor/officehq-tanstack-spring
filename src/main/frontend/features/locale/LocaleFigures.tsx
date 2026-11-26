import { useLayoutEffect, useRef, type ReactNode } from 'react';
import type { Locale } from './useLocale';

// How figures are shown to the signed-in user. A figure is any cell whose whole text is a number
// with two decimals (an amount, a due figure, a total, a rate, a share, a cut). Under en it is
// shown as the app works it out (1234.56); under de with a dot every three digits and a comma
// before the decimals (1.234,56). Only what is shown changes: entries are typed with a dot, and
// exports and audit lines are made by the server, as before.
//
// The rule is about what a cell shows, whichever feature renders it, so it is applied once, to
// the rendered screen, rather than by every feature: under de each text node that is the whole
// text of its element and reads as a figure is re-written, and every later render is watched so a
// changed figure is re-written too. React only writes a text node when its value changes, so a
// re-written figure stays as it is until its value does.

const FIGURE = /^(\s*)(-?)(\d+)\.(\d{2})(\s*)$/;
const SKIP = new Set(['OPTION', 'TEXTAREA', 'SCRIPT', 'STYLE']);

/** 1234567.89 -> 1.234.567,89; undefined when the text is not a figure. */
export function toDe(text: string): string | undefined {
  const m = FIGURE.exec(text);
  if (!m) return undefined;
  const [, lead, sign, int, dec, trail] = m;
  return `${lead}${sign}${int.replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${dec}${trail}`;
}

/** The en text of each text node re-written, to put back when the user goes back to en. */
const shownAsEn = new WeakMap<Text, string>();

function rewrite(root: Element): void {
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walker.nextNode(); n; n = walker.nextNode()) {
    const text = n as Text;
    const parent = text.parentElement;
    if (!parent || SKIP.has(parent.tagName)) continue;
    const value = text.nodeValue ?? '';
    const de = toDe(value);
    if (de === undefined || (parent.textContent ?? '') !== value) continue;
    shownAsEn.set(text, value);
    text.nodeValue = de;
  }
}

function restore(root: Element): void {
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walker.nextNode(); n; n = walker.nextNode()) {
    const text = n as Text;
    const en = shownAsEn.get(text);
    if (en === undefined) continue;
    shownAsEn.delete(text);
    if (text.nodeValue === toDe(en)) text.nodeValue = en;
  }
}

export function LocaleFigures({ locale, children }: { locale: Locale | undefined; children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const root = ref.current;
    if (!root) return;
    if (locale !== 'de') {
      restore(root);
      return;
    }
    rewrite(root);
    // Our own re-writes come back here too, and change nothing more (a de figure is not an en one).
    const observer = new MutationObserver(() => rewrite(root));
    observer.observe(root, { subtree: true, childList: true, characterData: true });
    return () => observer.disconnect();
  }, [locale]);
  return <div ref={ref}>{children}</div>;
}
