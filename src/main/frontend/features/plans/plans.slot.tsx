import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { generatePlans } from './plans';

// The generate button: for every plan on the sheet, in the order they were added, a DRAFT claim for
// each plan date up to its end and the sheet's today that has none yet (a date the claim form
// refuses is skipped and tried again next time). Shows how many were made; cleared while it runs.
function GeneratePlans({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const submitOnce = useSubmitOnce();
  const run = useMutation({
    mutationFn: () => generatePlans(sheetId, user),
    // Not awaited: the count shows as soon as the generate is done, before the new rows load.
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <section data-testid="plans">
      <button
        type="button"
        data-testid="plan-generate"
        disabled={run.isPending}
        onClick={() =>
          submitOnce(() => {
            run.reset();
            return run.mutateAsync();
          })
        }
      >
        Generate plan claims
      </button>
      {run.isSuccess && (
        <>
          {' Made '}
          <span data-testid="plan-generated-count">{run.data.made}</span>
        </>
      )}
      {run.isError && (
        <span data-testid="plan-generate-error" role="alert">
          The plans’ claims could not be generated.
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9, Component: GeneratePlans });
