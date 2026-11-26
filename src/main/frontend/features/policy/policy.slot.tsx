import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * The sheet's policy versions: on "Show", one line per version, oldest first,
 * `<version> <from or start> <key>=<value> <count of claims whose policy version it is>`.
 * It reads the store; it records nothing.
 */
function PolicyVersions({ sheetId }: { sheetId: string; user: string }) {
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions`),
  });

  return (
    <section>
      <h2>Policy versions</h2>
      <button
        type="button"
        data-testid="policy-show"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="policy-error">
          {' '}
          The policy versions could not be read.
        </span>
      )}
      <ol>
        {(show.data ?? []).map((line) => (
          <li key={line} data-testid="policy-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 93, Component: PolicyVersions });
