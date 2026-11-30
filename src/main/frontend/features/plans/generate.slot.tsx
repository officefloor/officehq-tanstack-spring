import { SheetBody } from '../../slots/defs/sheetBody';
import { useGeneratePlans } from './plans';
import { Fig } from '../locale/Fig';

/** The button that makes the plans' DRAFT claims due so far, with how many the last press made. */
function GeneratePlans({ sheet }: { sheet: string }) {
  const generate = useGeneratePlans(sheet);
  return (
    <section>
      <button
        type="button"
        data-testid="plan-generate"
        disabled={generate.isPending}
        onClick={() => {
          generate.reset();
          generate.mutate();
        }}
      >
        Generate plan claims
      </button>{' '}
      Made: <span data-testid="plan-generated-count"><Fig>{generate.isSuccess ? String(generate.data.made) : ''}</Fig></span>
      {generate.isError && <p data-testid="plan-generate-error">Could not generate the plans' claims.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 12.5, Component: GeneratePlans });
