import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * The sheet's activity: on "Show", for every user and every event in the sheet's audit lines, one
 * line `<user> <EVENT> <count>`, sorted by user then event. It reads the file; it records nothing.
 */
function Activity({ sheetId }: { sheetId: string; user: string }) {
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit/activity`),
  });

  return (
    <section>
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="activity-error">
          {' '}
          The activity could not be read.
        </span>
      )}
      <ol>
        {(show.data ?? []).map((line) => (
          <li key={line} data-testid="activity-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 91, Component: Activity });
