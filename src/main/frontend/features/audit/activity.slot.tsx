import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';

// The sheet's activity: for every user and every event in the sheet's audit lines, `<user> <EVENT> <count>`,
// sorted by user then event, read when Show is pressed. It reads the file; it records nothing.
function Activity({ sheet }: { sheet: string }) {
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/audit/activity`),
  });

  return (
    <section data-testid="activity">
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
        <span data-testid="activity-error" role="alert">
          {' '}The activity could not be read.
        </span>
      )}
      {show.isSuccess && (
        <ol data-testid="activity-lines">
          {show.data.map((line) => (
            <li key={line} data-testid="activity-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomePage.fill({ order: 51, Component: Activity });
