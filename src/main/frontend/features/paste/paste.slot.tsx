import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey } from '../claims/claims';
import { dueKey } from '../due/due';
import { peopleKey } from '../people/people';

/**
 * The paste box: lines of name,amount,date,note each add and open a claim for the named person (a
 * blank date is the sheet's today; the note may hold commas or be absent); a line matching one of
 * the person's DRAFTs by date and note edits and opens that DRAFT instead. If any line is refused,
 * nothing changes. Shows how many lines went through.
 */
function PasteClaims({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [added, setAdded] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setAdded(null);
    setError('');
  }, [sheet]);

  const paste = useMutation({
    onSettled: once.release,
    mutationFn: (body: string) =>
      postJson<{ added: number }>(`/api/sheets/${encodeURIComponent(sheet)}/claims/paste`, { user, text: body }),
    onSuccess: async (r) => {
      setAdded(r.added);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
    },
    onError: () => setError('Those lines could not be pasted: every line needs a person on the sheet and a claim that can be opened.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setAdded(null);
    setError('');
    if (text.trim() === '') {
      setError('Paste at least one line of name,amount,date,note.');
      return;
    }
    if (!once.take()) return;
    paste.mutate(text);
  };

  return (
    <form onSubmit={submit}>
      <textarea
        data-testid="paste-claims"
        placeholder="name,amount,date,note — one claim per line"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
        Paste claims
      </button>
      {added !== null && (
        <>
          {' '}
          Pasted <span data-testid="paste-added">{added}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="paste-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = PeopleTools.fill({ order: 25, Component: PasteClaims });
