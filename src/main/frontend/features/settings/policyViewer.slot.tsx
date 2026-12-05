import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { useClaims } from '../claims/claimsQuery';
import { policyVersionOn, useSettings } from './settingsQuery';

// The policy viewer: once shown, one line per policy version, oldest first, as
// <version> <from-date, or "start" when it counts always> <key>=<value> <how many of the sheet's
// claims have it as their policy version (the version in force on the claim's date)>.
function PolicyViewer() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const settings = useSettings(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const [shown, setShown] = useState(false);

  if (!user || !sheet.data) return null;

  const versions = settings.data?.policyVersions ?? [];
  const counts = new Map<number, number>();
  for (const c of claims.data ?? []) {
    const n = policyVersionOn(versions, c.date);
    counts.set(n, (counts.get(n) ?? 0) + 1);
  }

  return (
    <section data-testid="policy-viewer">
      <h2>Policy versions</h2>
      <button
        type="button"
        data-testid="policy-show"
        onClick={() => {
          setShown(true);
          void settings.refetch();
          void claims.refetch();
        }}
      >
        Show policy versions
      </button>
      {shown && settings.data && claims.data && (
        <ol>
          {versions.map((v) => (
            <li key={v.number} data-testid="policy-line">
              {`${v.number} ${v.from ?? 'start'} ${v.key}=${v.value ?? ''} ${counts.get(v.number) ?? 0}`}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 8, Component: PolicyViewer });
