import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * The sheet's duplicate claims: on "Show", for each person, date and amount with two or more claims
 * (VOID and DELETED claims left out), one line `<name> <date> <amount> x<count>`, people in list
 * order, then by date, then by amount. It reads the store; it records nothing.
 */
function DuplicateClaims({ sheetId }: { sheetId: string; user: string }) {
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/duplicates`),
  });

  return (
    <section>
      <h2>Duplicate claims</h2>
      <button
        type="button"
        data-testid="dups-show"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="dups-error">
          {' '}
          The duplicate claims could not be read.
        </span>
      )}
      <ol>
        {(show.data ?? []).map((line) => (
          <li key={line} data-testid="dup-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 92, Component: DuplicateClaims });
