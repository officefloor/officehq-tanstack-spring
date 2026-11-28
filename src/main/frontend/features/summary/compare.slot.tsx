import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { GRADES, gradeOn, useGrades, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { ratesOn, useRateByGrade, useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { lateOf, useSheetFloor, useSheetLate } from '../sheet/sheet';
import type { SheetInfo } from '../sheet/sheet';
import { useFig } from '../locale/locale';
import { gradeDueTotal } from './summary.slot';

// Compare this sheet with another by its id: per grade of this sheet, this sheet's summary
// due-total for the grade and the other sheet's (0.00 when no one is on it there). A sheet id never
// used gives no lines (and is not started by the comparison).

type Other = { dues: Map<string, string> } | null;

async function readOther(id: string): Promise<Other> {
  const enc = encodeURIComponent(id);
  if (!(await getJson<boolean>(`/api/sheets/${enc}/exists`))) return null;
  const [info, people, claims, rates] = await Promise.all([
    getJson<SheetInfo>(`/api/sheets/${enc}`),
    getJson<Person[]>(`/api/sheets/${enc}/people`),
    getJson<Claim[]>(`/api/sheets/${enc}/claims`),
    getJson<Rate[]>(`/api/sheets/${enc}/rates`),
  ]);
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  return {
    dues: new Map([...new Set([...GRADES, ...people.map((p) => gradeOn(p, late.today) ?? '').filter((g) => g !== '')])].map((g) => [g, gradeDueTotal(g, people, claims, rates, byGrade, info.floor, late)])),
  };
}

function CompareSheet() {
  const grades = useGrades();
  const fig = useFig();
  const [id, setId] = useState('');
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const compare = useMutation({ mutationFn: (other: string) => readOther(other.trim()) });
  const submitCompare = useSubmitOnce(compare);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitCompare(id);
  };

  const ready = people.isSuccess && claims.isSuccess && rates.isSuccess && floor !== '' && late !== undefined;
  const other = compare.isSuccess ? compare.data : null;

  return (
    <section data-testid="compare-section">
      <h2>Compare sheets</h2>
      <form onSubmit={submit}>
        <input
          data-testid="compare-sheet"
          placeholder="Other sheet id"
          value={id}
          onChange={(e) => {
            setId(e.target.value);
            compare.reset();
          }}
        />
        <button type="submit" data-testid="compare" disabled={compare.isPending}>
          Compare
        </button>
        {compare.isError && <span data-testid="compare-error">Could not compare with that sheet.</span>}
      </form>
      {other && ready && (
        <ul data-testid="compare-lines">
          {grades.map((g) => (
            <li key={g} data-testid="compare-line">
              {`${g} ${fig(gradeDueTotal(g, people.data, claims.data, rates.data, byGrade, floor, late))} ${fig(other.dues.get(g) ?? '0.00')}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 32, Component: CompareSheet });
