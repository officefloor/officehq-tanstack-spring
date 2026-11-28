import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Duplicate claims: for each person, date and amount with two or more claims (VOID and DELETED left
// out), one line "<name> <date> <amount> x<count>", people in list order, then by date, then amount.
// Read from the store on each show.

function Duplicates() {
  const [sheet] = useCurrentSheet();
  // nothing shown for each sheet loaded
  return <DuplicatesPanel key={sheet} />;
}

function DuplicatesPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/duplicate-claims`),
  });

  if (!user || !sheet) return null;

  return (
    <section data-testid="dups">
      <h2>Duplicate claims</h2>
      <button
        type="button"
        data-testid="dups-show"
        disabled={show.isPending}
        onClick={() => {
          // the old lines go as soon as show is pressed again
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && <span data-testid="dups-error">The duplicate claims could not be read.</span>}
      {show.isSuccess && (
        <ol data-testid="dup-lines">
          {show.data.map((line) => (
            <li key={line} data-testid="dup-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 97, Component: Duplicates });
