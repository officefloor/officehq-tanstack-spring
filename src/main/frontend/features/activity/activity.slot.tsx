import { SheetView } from '../../slots/defs/sheetView';
import { useActivity } from './useActivity';

/**
 * The sheet's activity: how many of each event every user has in the audit file, sorted by user
 * then event. The old list is gone while the file is read again.
 */
function Activity({ sheetId }: { sheetId: string }) {
  const show = useActivity(sheetId);

  const press = () => {
    show.reset();
    show.mutate();
  };

  return (
    <section data-testid="activity">
      <h2>Activity</h2>
      <button type="button" data-testid="activity-show" disabled={show.isPending} onClick={press}>
        Show
      </button>
      {show.isError && (
        <p role="alert" data-testid="activity-error">
          The activity could not be read.
        </p>
      )}
      <ol data-testid="activity-list">
        {(show.data ?? []).map((line) => (
          <li key={line} data-testid="activity-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 9.95, Component: Activity });
