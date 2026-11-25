import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { fromCents } from '../rates/rates';
import { claimed } from './claims';
import { trimmedSum, useSheetTotals } from './totals';
import { usePeople } from '../people/people';
import { personCutCents, usePools } from '../pools/pools';

// The sheet's totals: everyone's claims added up, and everyone's due-total added up (a person whose
// due-total is n/a is skipped), and everyone's cut total added up.
function ClaimsRollup({ sheetId }: { sheetId: string }) {
  const totals = useSheetTotals(sheetId);
  // Everyone's cut totals added up, trimmed (see trimmedSum).
  const pools = usePools(sheetId).data ?? [];
  const cutCents = trimmedSum((usePeople(sheetId).data ?? []).map((p) => personCutCents(pools, p.id)));
  return (
    <section data-testid="rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total"><Fig v={claimed(totals.claimedClaims)} /></strong>
      </p>
      <p>
        Cut total: <strong data-testid="rollup-cut-total"><Fig v={fromCents(cutCents)} /></strong>
      </p>
      <p>
        Due total: <strong data-testid="rollup-due-total"><Fig v={fromCents(totals.dueCents)} /></strong>
      </p>
      <p>
        Overdue: <strong data-testid="rollup-overdue-count">{totals.overdueCount}</strong>, totalling{' '}
        <strong data-testid="rollup-overdue-total"><Fig v={fromCents(totals.overdueCents)} /></strong>
      </p>
      <p>
        Settled total: <strong data-testid="rollup-settled-total"><Fig v={fromCents(totals.settledCents)} /></strong>
        {' · '}Open total: <strong data-testid="rollup-open-total"><Fig v={fromCents(totals.openCents)} /></strong>
      </p>
      <p>
        Aged 0–30: <strong data-testid="rollup-aged-0-30"><Fig v={fromCents(totals.agedCents[0])} /></strong>
        {' · '}31–60: <strong data-testid="rollup-aged-31-60"><Fig v={fromCents(totals.agedCents[1])} /></strong>
        {' · '}61+: <strong data-testid="rollup-aged-61"><Fig v={fromCents(totals.agedCents[2])} /></strong>
      </p>
      <ul data-testid="tag-totals">
        {totals.tagDues.map((t) => (
          <li key={t.tag}>
            Tag {t.tag}: <strong data-testid={`tag-${t.tag}-due-total`}><Fig v={fromCents(t.cents)} /></strong>
          </li>
        ))}
      </ul>
      <ul data-testid="month-totals">
        {totals.monthDues.map((m) => (
          <li key={m.month}>
            Month {m.month}: <strong data-testid={`month-${m.month}-due-total`}><Fig v={fromCents(m.cents)} /></strong>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimsRollup });
