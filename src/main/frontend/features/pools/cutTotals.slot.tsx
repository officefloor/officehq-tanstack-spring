import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Pool, usePools } from './pools';
import { Fig } from '../locale/Fig';

/** A two-decimal amount as hundredths. */
function hundredths(amount: string): bigint {
  const negative = amount.startsWith('-');
  const [whole, frac = ''] = (negative ? amount.slice(1) : amount).split('.');
  const n = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -n : n;
}

/** Hundredths as a two-decimal amount. */
function amount(n: bigint): string {
  const negative = n < 0n;
  const abs = negative ? -n : n;
  return `${negative ? '-' : ''}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/** Each person's cut total in hundredths: their cuts across every pool they are a member of (a pool
 *  showing no cut adds nothing). A pool that is a member of another is not a person, so adds nothing. */
function cutTotals(pools: Pool[]): Map<number, bigint> {
  const totals = new Map<number, bigint>();
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.personId === null || m.cut === '') continue;
      totals.set(m.personId, (totals.get(m.personId) ?? 0n) + hundredths(m.cut));
    }
  }
  return totals;
}

/** A person's cut total. */
function PersonCutTotal({ sheet, personId }: { sheet: string; personId: number }) {
  const pools = usePools(sheet);
  return (
    <td>
      Cut total{' '}
      <span data-testid="person-cut-total"><Fig>{pools.data ? amount(cutTotals(pools.data).get(personId) ?? 0n) : ''}</Fig></span>
    </td>
  );
}

/** The sheet's cut total: everyone's cut totals added up. */
function SheetCutTotal({ sheet }: { sheet: string }) {
  const pools = usePools(sheet);
  let total = 0n;
  for (const n of cutTotals(pools.data ?? []).values()) total += n;
  return (
    <section data-testid="rollup-cuts">
      Cut total <strong data-testid="rollup-cut-total"><Fig>{pools.data ? amount(total) : ''}</Fig></strong>
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 11, Component: PersonCutTotal }),
  SheetBody.fill({ order: 20.5, Component: SheetCutTotal }),
];
