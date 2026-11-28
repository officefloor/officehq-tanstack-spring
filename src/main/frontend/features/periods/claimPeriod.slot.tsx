import { ClaimCells } from '../../slots/defs/claimRow';
import { periodOf, usePeriods } from './periods';

// The period a claim belongs to: the one whose dates contain the claim's date; blank when none does.
function ClaimPeriod({ sheet, date }: { sheet: string; claimId: number; date: string }) {
  const periods = usePeriods(sheet);
  return <span data-testid="claim-period">{periodOf(periods.data, date)?.name ?? ''}</span>;
}

export const contribution = ClaimCells.fill({ order: 10, Component: ClaimPeriod });
