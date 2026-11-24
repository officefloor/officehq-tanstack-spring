import { SheetMain } from '../../slots/defs/sheetMain';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { usePeople } from '../people/people';
import { showHundredths, trimmedSum } from '../rates/rates';
import { personCutTotal, usePools } from './pools';

export { personCutTotal };
import type { Pool } from './pools';

function CutHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const pools = usePools(sheetId).data ?? [];
  return <td data-testid="person-cut-total">{showHundredths(personCutTotal(person.id, pools))}</td>;
}

/** The sheet's cut total: everyone's cut total added up, trimmed (see trimmedSum). */
function CutTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const pools = usePools(sheetId).data ?? [];
  const total = trimmedSum(people.map((p) => personCutTotal(p.id, pools)));
  return (
    <section data-testid="cut-rollup">
      <p>
        Cut total: <strong data-testid="rollup-cut-total">{showHundredths(total)}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 36, Component: CutHead }),
  PersonRow.fill({ order: 36, Component: PersonCutTotal }),
  SheetMain.fill({ order: 27, Component: CutTotal }),
];
