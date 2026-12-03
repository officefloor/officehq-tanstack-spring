import { useFigure } from './useLocale';

/**
 * Shows a value as the signed-in user's locale shows figures: a number with two decimals is
 * shown as 1.234,56 under 'de'; any other text, and every value under 'en', is shown as it is.
 */
export function Fig({ v }: { v: string | number | null | undefined }) {
  const figure = useFigure();
  return <>{figure(v === null || v === undefined ? '' : String(v))}</>;
}
