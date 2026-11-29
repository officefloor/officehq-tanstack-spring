import { ClaimCells } from '../../slots/defs/claimRow';
import { HomePage } from '../../slots/defs/homePage';
import { usePolicyOn, usePolicyVersion } from './settings';

// The sheet's current policy version: every change to a policy setting is a new version, numbered from 1.
function PolicyVersionShown({ sheet }: { sheet: string }) {
  const version = usePolicyVersion(sheet);
  return (
    <p>
      Policy version: <strong data-testid="policy-version">{version ?? ''}</strong>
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
  ClaimCells.fill({ order: 11, Component: ClaimPolicy }),
];
