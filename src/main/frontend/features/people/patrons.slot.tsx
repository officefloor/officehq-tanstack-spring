import { useState } from 'react';
import { useColumnShown } from './columns';
import { PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { fromHundredths, hundredths } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { nameWithGrade, useAddPatron, usePeople } from './people';
import { Fig } from '../locale/Fig';

/**
 * A person's patrons (each as "<name> <share>", sorted by name, comma and space separated), their
 * backing — each patron's figure (their settled figures over their SETTLED claims dated within the
 * 90 days up to and including the sheet's today, each at its frozen figure) times their share / 100,
 * added up and rounded half to even, 0.00 with none — and the picker that names another patron.
 */
/** n / d rounded half to even. */
function roundHalfEven(n: bigint, d: bigint): bigint {
  if (n < 0n) return -roundHalfEven(-n, d);
  const q = n / d;
  const r = (n % d) * 2n;
  return r > d || (r === d && q % 2n === 1n) ? q + 1n : q;
}

/** 100.00 split equally among `n` patrons (in hundredths), each rounded half to even, the
 *  remainder going to the first. */
export function sharesOf(n: number): bigint[] {
  if (n === 0) return [];
  const each = roundHalfEven(10000n, BigInt(n));
  const shares = Array.from({ length: n }, () => each);
  shares[0] += 10000n - each * BigInt(n);
  return shares;
}

function PersonPatrons({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const today = useSheetToday();
  const add = useAddPatron(sheet, personId);
  const [chosen, setChosen] = useState('');
  const all = people.data ?? [];
  const person = all.find((p) => p.id === personId);
  // patrons in the order they were named, each with their share of 100.00 (in hundredths)
  const named = (person?.patrons ?? []).map((id) => all.find((p) => p.id === id)).filter((p) => p !== undefined);
  const shares = sharesOf(named.length);
  const names = named
    .map((p, i) => ({ name: p.name, grade: p.grade, share: shares[i] }))
    .sort((a, b) => a.name.localeCompare(b.name))
    .map((p) => `${nameWithGrade(p.name, p.grade)} ${fromHundredths(p.share)}`)
    .join(', ');
  const from = today ? new Date(Date.parse(today) - 89 * 86_400_000).toISOString().slice(0, 10) : '';
  const figures = new Map<number, bigint>(named.map((p) => [p.id, 0n]));
  for (const c of claims.data ?? []) {
    const f = figures.get(c.personId);
    if (f !== undefined && c.status === 'SETTLED' && c.settledDue !== null && today
      && c.date >= from && c.date <= today) figures.set(c.personId, f + hundredths(c.settledDue));
  }
  // each figure times its share / 100, added up exactly (in ten-thousandths of a hundredth), then rounded
  let exact = 0n;
  named.forEach((p, i) => { exact += (figures.get(p.id) ?? 0n) * shares[i]; });
  const backing = roundHalfEven(exact, 10000n);
  const shown = useColumnShown();
  return (
    <td>
      {shown('patrons') && <>Patrons <span data-testid="person-patrons">{names}</span>{' '}</>}
      {shown('backing') && <>Backing <span data-testid="person-backing"><Fig>{fromHundredths(backing)}</Fig></span>{' '}</>}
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
