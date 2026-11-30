import { SheetBody } from '../../slots/defs/sheetBody';
import { useActivity } from './activity';

/** The sheet's activity: per user and event, how many audit lines it has, sorted by user then event. */
function Activity({ sheet }: { sheet: string }) {
  const view = useActivity(sheet);
  return (
    <section data-testid="activity">
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={view.isPending}
        onClick={() => {
          view.reset();
          view.mutate();
        }}
      >
        Show
      </button>
      {view.isError && <p data-testid="activity-error">Could not read the activity.</p>}
      <ol data-testid="activity-lines">
        {(view.data ?? []).map((line) => (
          <li key={line} data-testid="activity-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 41, Component: Activity });
