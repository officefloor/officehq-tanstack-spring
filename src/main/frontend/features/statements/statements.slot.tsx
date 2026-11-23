import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { NA } from '../rates/rates';
import { statementsKey, useStatements } from './statements';
import { useRowError } from '../people/rowError';

function StatementsHead() {
  return <th>Statements</th>;
}

/** A person's statement count, the last statement's due-total and date, and the button that takes one. */
function PersonStatements({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const summary = (useStatements(sheetId).data ?? []).find((s) => s.personId === person.id);
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const take = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
    onError: () => setError('That statement could not be taken.'),
  });
  return (
    <td>
      <span data-testid="person-statement-count">{summary?.count ?? 0}</span> stated{' '}
      <span data-testid="person-stated-total">{summary ? (summary.lastDueTotal ?? NA) : ''}</span> on{' '}
      <span data-testid="person-statement-date">{summary?.lastDate ?? ''}</span>{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          act();
          once(() => take.mutateAsync());
        }}
      >
        Statement
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

/** Whether the person's last statement bound the claim. */
function ClaimStated({ claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  return (
    <span>
      stated <span data-testid="claim-stated">{claim.stated ? 'yes' : 'no'}</span>
    </span>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: StatementsHead }),
  PersonRow.fill({ order: 40, Component: PersonStatements }),
  ClaimRow.fill({ order: 20, Component: ClaimStated }),
];
