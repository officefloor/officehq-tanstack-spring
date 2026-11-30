import type { ReactNode } from 'react';
import { formatFigure, useLocale } from './locale';

/** A shown value, formatted for the signed-in user's locale when its whole text is a figure (a
 *  number with two decimals). Wrap every value a screen shows that may be a figure in this. */
export function Fig({ children }: { children?: ReactNode }) {
  const locale = useLocale();
  if (typeof children === 'string') return <>{formatFigure(children, locale)}</>;
  return <>{children}</>;
}
