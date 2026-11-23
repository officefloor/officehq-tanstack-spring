import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { cutTotals, money, trimmedCents, usePools } from './pools';

/** The people's cut totals in cents as the pools now show them; undefined until the pools are loaded. */
function useCutTotals(sheet: string) {
  const pools = usePools(sheet);
  const people = usePeople(sheet);
  return pools.data ? cutTotals(pools.data, people.data) : undefined;
}

/** A person's cut total: their cuts across every pool they are a member of, added up. */
function PersonCutTotal({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const totals = useCutTotals(sheet);
  return <td data-testid="person-cut-total">{totals ? money(totals.get(person.id) ?? 0) : ''}</td>;
}

/**
 * The sheet's cut total: everyone's cut total (0.00 with none) added up, leaving out the single
 * highest and lowest when three or more people have one (the trim).
 */
function CutTotal({ sheet }: { user: string; sheet: string }) {
  const totals = useCutTotals(sheet);
  const people = usePeople(sheet);
  const sum =
    totals && people.data ? trimmedCents(people.data.map((p) => totals.get(p.id) ?? 0)) : undefined;
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total">{sum === undefined ? '' : money(sum)}</strong>
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 16.5, Component: () => <th>Cut total</th> }),
  PersonCells.fill({ order: 16.5, Component: PersonCutTotal }),
  SheetPanels.fill({ order: 26.2, Component: CutTotal }),
];
