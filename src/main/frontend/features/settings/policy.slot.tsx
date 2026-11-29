import { ClaimCells } from '../../slots/defs/claimRow';
import { HomePage } from '../../slots/defs/homePage';
import { useState } from 'react';
import { useClaims } from '../claims/claims';
import { gradesOf, usePeople } from '../people/people';
import { csvValue } from '../people/export.slot';
import { claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate, usePolicyOn, usePolicyVersion, usePolicyVersions } from './settings';

// The sheet's current policy version: every change to a policy setting is a new version, numbered from 1.
function PolicyVersionShown({ sheet }: { sheet: string }) {
  const version = usePolicyVersion(sheet);
  return (
    <p>
      Policy version: <strong data-testid="policy-version">{version ?? ''}</strong>
    </p>
  );
}

// The policy versions, oldest first, shown on request: one line each — its number, its from-date (or "start" when it
// has none), the setting it changed with the value it set, and how many claims it is the policy version of (a claim's
// policy version is the one in force on its date; a deleted claim is counted nowhere).
function PolicyViewer({ sheet }: { sheet: string }) {
  const [shown, setShown] = useState(false);
  const versions = usePolicyVersions(sheet);
  const on = usePolicyOn(sheet);
  const claims = useClaims(sheet).data;
  const counts = new Map<number, number>();
  if (on !== undefined) {
    for (const c of claims ?? []) {
      if (c.status === 'DELETED') continue;
      const n = on(c.date);
      counts.set(n, (counts.get(n) ?? 0) + 1);
    }
  }
  return (
    <section>
      <button type="button" data-testid="policy-show" onClick={() => setShown(true)}>
        Show policy versions
      </button>
      {shown && versions !== undefined && claims !== undefined && (
        <ul>
          {versions.map((v) => (
            <li key={v.number} data-testid="policy-line">
              {`${v.number} ${v.from ?? 'start'} ${v.key}=${v.value ?? ''} ${counts.get(v.number) ?? 0}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

// Downloads the policy versions as a CSV file, oldest first: its number, its from-date (blank when it has none), the
// setting it changed with the value it set, how many claims it is the policy version of (a deleted claim is counted
// nowhere) and the dues of those claims as their rows show them, added up (a due that is n/a adds nothing).
function ExportPolicy({ sheet }: { sheet: string }) {
  const versions = usePolicyVersions(sheet);
  const on = usePolicyOn(sheet);
  const claims = useClaims(sheet).data;
  const people = usePeople(sheet).data;
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);

  const download = () => {
    const counts = new Map<number, number>();
    const dues = new Map<number, bigint>();
    if (on !== undefined) {
      for (const c of claims ?? []) {
        if (c.status === 'DELETED') continue;
        const n = on(c.date);
        counts.set(n, (counts.get(n) ?? 0) + 1);
        const grade = gradesOf(people?.find((p) => p.id === c.personId));
        const due = claimDue(c, grade, rates, floor, late);
        dues.set(n, (dues.get(n) ?? 0n) + (due ?? 0n));
      }
    }
    const lines = ['version,from,key,value,claims,due-total'];
    for (const v of versions ?? []) {
      lines.push([String(v.number), v.from ?? '', v.key, v.value ?? '', String(counts.get(v.number) ?? 0),
        format(dues.get(v.number) ?? 0n)].map(csvValue).join(','));
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `policy-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-policy" onClick={download}>
        Export policy versions (CSV)
      </button>
    </p>
  );
}

// The policy version in force on a claim's date.
function ClaimPolicy({ sheet, date }: { sheet: string; claimId: number; date: string; dueBy: string }) {
  const on = usePolicyOn(sheet);
  return <span data-testid="claim-policy">{on === undefined ? '' : String(on(date))}</span>;
}

export const contributions = [
  HomePage.fill({ order: 6.5, Component: PolicyVersionShown }),
  HomePage.fill({ order: 6.6, Component: PolicyViewer }),
  HomePage.fill({ order: 6.7, Component: ExportPolicy }),
  ClaimCells.fill({ order: 11, Component: ClaimPolicy }),
];
