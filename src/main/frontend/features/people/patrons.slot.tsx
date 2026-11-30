import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { fromHundredths, hundredths } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { useAddPatron, usePeople } from './people';

/**
 * A person's patrons (their names, sorted, comma and space separated), their backing — the
 * patrons' settled figures added up over their SETTLED claims dated within the 90 days up to and
 * including the sheet's today (each at its frozen figure), 0.00 with none — and the picker that
 * names another patron.
 */
function PersonPatrons({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const today = useSheetToday();
  const add = useAddPatron(sheet, personId);
  const [chosen, setChosen] = useState('');
  const all = people.data ?? [];
  const person = all.find((p) => p.id === personId);
  const patrons = all.filter((p) => person?.patrons.includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => a.localeCompare(b)).join(', ');
  const from = today ? new Date(Date.parse(today) - 89 * 86_400_000).toISOString().slice(0, 10) : '';
  const patronIds = new Set(patrons.map((p) => p.id));
  let backing = 0n;
  for (const c of claims.data ?? []) {
    if (patronIds.has(c.personId) && c.status === 'SETTLED' && c.settledDue !== null && today
      && c.date >= from && c.date <= today) backing += hundredths(c.settledDue);
  }
  return (
    <td>
      Patrons <span data-testid="person-patrons">{names}</span>{' '}
      Backing <span data-testid="person-backing">{fromHundredths(backing)}</span>{' '}
      {/* every other person is offered: naming oneself or a patron twice is refused with the row's error */}
      <select
        data-testid="person-patron-select"
        value={chosen}
        onChange={(e) => {
          add.reset();
          setChosen(e.target.value);
        }}
      >
        <option value="">Patron…</option>
        {all.map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-patron-add"
        disabled={add.isPending}
        onClick={() => {
          add.reset();
          if (chosen !== '') add.mutate(Number(chosen));
        }}
      >
        Add patron
      </button>
      {add.isError && <p data-testid="person-patron-error">Could not add that patron.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 45, Component: PersonPatrons });
