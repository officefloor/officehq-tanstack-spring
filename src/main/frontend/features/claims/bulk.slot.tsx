import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { useSheet } from '../sheet/useSheet';
import { claimsKey } from './useClaims';
import { useClaimSelection } from './useClaimSelection';
import { useVoidReasons } from '../voidReasons/useVoidReasons';

type BulkOpenResult = { opened: number; refused: number };
type BulkSettleResult = { settled: number; refused: number };
type BulkReassignResult = { reassigned: number; refused: number };
type BulkRedateResult = { redated: number; refused: number };
type BulkVoidResult = { voided: number; refused: number };

// Bulk actions on the claims ticked in the list. Open opens each ticked claim that can be opened,
// numbered in list order (people in order, newest claim first within a person), leaves the rest as
// they are, and shows how many were opened and how many refused. Settle settles each ticked claim in
// list order by the rules of settling one (one sent to PENDING counts as settled), leaves the rest as
// they are, and shows how many were settled and how many refused. Move moves each ticked claim to the
// picked person in list order by the rules of moving one, leaves the rest, and shows both counts.
// Re-date re-dates each ticked claim to the entered date in list order by the rules of re-dating one,
// leaves the rest, and shows how many were re-dated and how many refused. Void voids each ticked claim
// in list order by the rules of voiding one (with the reason picked, while the sheet has void reasons),
// leaves the rest, and shows how many were voided and how many refused. The counts go while each runs.
function BulkClaims({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const { selected, clear } = useClaimSelection(sheetId);
  const open = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkOpenResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-open`, { ids, user }),
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const settle = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkSettleResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-settle`, { ids, user }),
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const people = usePeople(sheetId);
  const lastBatch = useSheet(sheetId).data?.lastSettleBatch ?? null;
  const [moveTo, setMoveTo] = useState('');
  const reassign = useSingleFlightMutation({
    mutationFn: (ids: number[]) => {
      if (moveTo === '') return Promise.reject(new Error('no person'));
      return postJson<BulkReassignResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-reassign`,
        { ids, personId: Number(moveTo), user });
    },
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const [redateTo, setRedateTo] = useState('');
  const redate = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkRedateResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-redate`,
        { ids, date: redateTo.trim() === '' ? null : redateTo.trim(), user }),
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [voidReason, setVoidReason] = useState('');
  const voidAll = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkVoidResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-void`,
        { ids, reason: voidReason === '' ? null : voidReason, user }),
    onSuccess: () => {
      clear();
      setVoidReason('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <section data-testid="bulk-claims">
      <h2>Selected claims</h2>
      <p>
        {selected.size} selected{' '}
        <button
          type="button"
          data-testid="bulk-open"
          disabled={open.isPending}
          onClick={() => {
            open.reset();
            open.mutate([...selected]);
          }}
        >
          Open selected
        </button>{' '}
        <button
          type="button"
          data-testid="bulk-settle"
          disabled={settle.isPending}
          onClick={() => {
            settle.reset();
            settle.mutate([...selected]);
          }}
        >
          Settle selected
        </button>{' '}
        <span data-testid="bulk-settle-batch" title="Last settle batch">{lastBatch ?? ''}</span>{' '}
        <select
          data-testid="bulk-reassign-to"
          aria-label="Move selected claims to"
          value={moveTo}
          onChange={(e) => {
            setMoveTo(e.target.value);
            reassign.reset();
          }}
        >
          <option value="">Move to…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button
          type="button"
          data-testid="bulk-reassign"
          disabled={reassign.isPending}
          onClick={() => {
            reassign.reset();
            reassign.mutate([...selected]);
          }}
        >
          Move selected
        </button>{' '}
        <input
          type="date"
          data-testid="bulk-redate-date"
          aria-label="Re-date selected claims to"
          value={redateTo}
          onChange={(e) => {
            setRedateTo(e.target.value);
            redate.reset();
          }}
        />{' '}
        <button
          type="button"
          data-testid="bulk-redate"
          disabled={redate.isPending}
          onClick={() => {
            redate.reset();
            redate.mutate([...selected]);
          }}
        >
          Re-date selected
        </button>{' '}
        {voidReasons.length > 0 && (
          <>
            <select
              data-testid="bulk-void-reason"
              aria-label="Reason for voiding selected claims"
              value={voidReason}
              onChange={(e) => {
                setVoidReason(e.target.value);
                voidAll.reset();
              }}
            >
              <option value="">Void reason…</option>
              {voidReasons.map((v) => (
                <option key={v.id} value={v.reason}>
                  {v.reason}
                </option>
              ))}
            </select>{' '}
          </>
        )}
        <button
          type="button"
          data-testid="bulk-void"
          disabled={voidAll.isPending}
          onClick={() => {
            voidAll.reset();
            voidAll.mutate([...selected]);
          }}
        >
          Void selected
        </button>
      </p>
      {open.isSuccess && (
        <p>
          Opened <span data-testid="bulk-opened">{open.data.opened}</span>, refused{' '}
          <span data-testid="bulk-refused">{open.data.refused}</span>.
        </p>
      )}
      {settle.isSuccess && (
        <p>
          Settled <span data-testid="bulk-settled">{settle.data.settled}</span>, refused{' '}
          <span data-testid="bulk-settle-refused">{settle.data.refused}</span>.
        </p>
      )}
      {reassign.isSuccess && (
        <p>
          Moved <span data-testid="bulk-reassigned">{reassign.data.reassigned}</span>, refused{' '}
          <span data-testid="bulk-reassign-refused">{reassign.data.refused}</span>.
        </p>
      )}
      {redate.isSuccess && (
        <p>
          Re-dated <span data-testid="bulk-redated">{redate.data.redated}</span>, refused{' '}
          <span data-testid="bulk-redate-refused">{redate.data.refused}</span>.
        </p>
      )}
      {voidAll.isSuccess && (
        <p>
          Voided <span data-testid="bulk-voided">{voidAll.data.voided}</span>, refused{' '}
          <span data-testid="bulk-void-refused">{voidAll.data.refused}</span>.
        </p>
      )}
      {voidAll.isError && (
        <p role="alert" data-testid="bulk-void-error">
          The selected claims could not be voided.
        </p>
      )}
      {redate.isError && (
        <p role="alert" data-testid="bulk-redate-error">
          The selected claims could not be re-dated.
        </p>
      )}
      {reassign.isError && (
        <p role="alert" data-testid="bulk-reassign-error">
          The selected claims could not be moved.
        </p>
      )}
      {settle.isError && (
        <p role="alert" data-testid="bulk-settle-error">
          The selected claims could not be settled.
        </p>
      )}
      {open.isError && (
        <p role="alert" data-testid="bulk-open-error">
          The selected claims could not be opened.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 12, Component: BulkClaims });
