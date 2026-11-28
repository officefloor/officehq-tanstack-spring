import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from '../people/people';
import { markAddedHere } from '../people/addedHere';
import { claimsKey } from '../claims/claims';
import type { Claim } from '../claims/claims';

// The quick-add bar over the people list: a name and an amount make a DRAFT claim dated the
// sheet's entry date (else its today) with an empty note; a name not on the sheet adds that person first (the sheet's default grade, A unless set).
function QuickAdd() {
  const [sheet] = useCurrentSheet();
  // a fresh bar (nothing typed, no old error) for each sheet loaded
  return <QuickAddBar key={sheet} />;
}

type Form = { name: string; amount: string };
const EMPTY: Form = { name: '', amount: '' };

function QuickAddBar() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);

  const add = useMutation({
    mutationFn: (v: Form) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/quick-add`, {
        name: v.name.trim(),
        amount: v.amount.trim(),
        by: user,
      }),
    onSuccess: async (claim) => {
      // a name not on the sheet added that person: this screen added them
      const known = queryClient.getQueryData<{ id: number }[]>(peopleKey(sheet));
      if (known && !known.some((p) => p.id === claim.personId)) markAddedHere(sheet, claim.personId);
      setForm(EMPTY);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheet) }),
      ]);
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    add.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(form);
  };

  return (
    <form onSubmit={submit} data-testid="quick-add">
      <input
        data-testid="quick-name"
        placeholder="Name"
        value={form.name}
        onChange={(e) => change({ name: e.target.value })}
      />
      <input
        data-testid="quick-amount"
        placeholder="Amount"
        value={form.amount}
        onChange={(e) => change({ amount: e.target.value })}
      />
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Quick add
      </button>
      {add.isError && (
        <span data-testid="quick-error">
          Enter a name and an amount (0.00 or more, up to two decimals); a claim whose due-by (its terms counted in business days after its date) falls in a closed period cannot be added.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 9, Component: QuickAdd });
