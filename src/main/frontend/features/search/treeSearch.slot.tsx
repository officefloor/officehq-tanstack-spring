import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJsonLive } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { nameKey, shownName } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import { lateOf } from '../sheet/sheet';
import type { SheetInfo } from '../sheet/sheet';

// Tree search: every person, over this sheet and every other sheet of its tree (its ancestors and
// descendants), whose name or an alias contains the typed text (case ignored; blank matches
// everyone) — one line per person, "<sheet id> <name> <due-total>", this sheet's people first in
// list order, then the other sheets' by sheet id. Each due-total is as that sheet shows it now
// (its own today, settings and rates).

type Line = { key: string; text: string };

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

const matches = (p: Person, text: string) =>
  [p.name, ...(p.aliases ?? [])].some((n) => nameKey(n).includes(text));

/** One sheet's matching people, read and computed exactly as that sheet's screen computes them. */
async function linesOf(id: string, text: string): Promise<Line[]> {
  const [info, people, claims, rates] = await Promise.all([
    getJsonLive<SheetInfo>(sheetPath(id)),
    getJsonLive<Person[]>(`${sheetPath(id)}/people`),
    getJsonLive<Claim[]>(`${sheetPath(id)}/claims`),
    getJsonLive<Rate[]>(`${sheetPath(id)}/rates`),
  ]);
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  return people
    .filter((p) => matches(p, text))
    .map((p) => ({ key: `${id}/${p.id}`, text: `${id} ${shownName(p, info.today)} ${personDueTotal(p, claims, rates, byGrade, info.floor, late)}` }));
}

function TreeSearch() {
  const [sheet] = useCurrentSheet();
  // a fresh search (nothing typed, no old result) for each sheet loaded
  return <TreeSearchBox key={sheet} />;
}

function TreeSearchBox() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const [text, setText] = useState('');

  const search = useMutation({
    mutationFn: async (typed: string) => {
      const others = await getJsonLive<string[]>(`${sheetPath(sheet)}/tree`);
      const needle = nameKey(typed.trim());
      const all = await Promise.all([sheet, ...others].map((id) => linesOf(id, needle)));
      return all.flat();
    },
  });

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    search.reset();
    search.mutate(text);
  };

  return (
    <section data-testid="tree-search">
      <form onSubmit={submit}>
        <input
          data-testid="search-name"
          placeholder="Search the tree"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            search.reset();
          }}
        />
        <button type="submit" data-testid="search" disabled={search.isPending}>
          Search
        </button>
        {search.isSuccess && (
          <>
            {' '}found <strong data-testid="search-count">{String(search.data.length)}</strong>
          </>
        )}
        {search.isError && <span data-testid="search-error">The search could not be run.</span>}
      </form>
      {search.isSuccess && (
        <ul>
          {search.data.map((l) => (
            <li key={l.key} data-testid="search-line">
              {l.text}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 32, Component: TreeSearch });
