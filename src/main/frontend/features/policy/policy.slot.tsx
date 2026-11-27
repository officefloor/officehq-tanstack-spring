import { useMutation } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { fetchPolicyVersions, policyLine } from './usePolicyVersions';

// The policy viewer: pressing "Show" reads the sheet's policy versions afresh from the store and lists
// them, one line per version, oldest first. While it reads, the old lines are gone.
function PolicyViewer({ sheetId }: { sheetId: string; user: string }) {
  const show = useMutation({ mutationFn: () => fetchPolicyVersions(sheetId) });

  return (
    <section data-testid="policy-panel">
      <h2>Policy versions</h2>
      <button
        type="button"
        data-testid="policy-show"
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="policy-error">
          {' '}The policy versions could not be read.
        </span>
      )}
      <ul data-testid="policy-list">
        {(show.data ?? []).map((v) => (
          <li key={v.number} data-testid="policy-line">
            {policyLine(v)}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.66, Component: PolicyViewer });
