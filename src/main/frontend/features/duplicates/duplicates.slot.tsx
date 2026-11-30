import { SheetBody } from '../../slots/defs/sheetBody';
import { useDuplicates } from './duplicates';

/** The duplicate claims: a button listing, for each person, date and amount with two or more
 *  claims (VOID and DELETED left out), one line `<name> <date> <amount> x<count>`. */
function Duplicates({ sheet }: { sheet: string }) {
  const dups = useDuplicates(sheet);
  return (
    <section data-testid="dups">
      <h2>Duplicate claims</h2>
      <button
        type="button"
        data-testid="dups-show"
        disabled={dups.isPending}
        onClick={() => {
          dups.reset();
          dups.mutate();
        }}
      >
        Show duplicates
      </button>
      {dups.isError && <p data-testid="dups-error">Could not list the duplicates.</p>}
      <ol data-testid="dup-lines">
        {(dups.data ?? []).map((d, i) => (
          <li key={i} data-testid="dup-line">
            {`${d.name} ${d.date} ${d.amount} x${d.count}`}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 40, Component: Duplicates });
