import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { deleteJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { sessionKey, useSession, type Session } from './session';

// Sign-in by typing a name (no password); once signed in, the name shows in the bar.
function SignIn() {
  const qc = useQueryClient();
  const session = useSession();
  const [name, setName] = useState('');
  const submitOnce = useSubmitOnce();
  const signIn = useMutation({
    mutationFn: (n: string) => postJson<Session>('/api/session', { name: n }),
    onSuccess: (s) => {
      qc.setQueryData(sessionKey, s);
      void qc.invalidateQueries({ predicate: (q) => q.queryKey[0] !== sessionKey[0] });
    },
  });
  const signOut = useMutation({
    mutationFn: () => deleteJson<Session>('/api/session'),
    onSuccess: (s) => {
      qc.setQueryData(sessionKey, s);
      setName('');
    },
  });

  if (session.isPending) return null;
  const user = session.data?.user ?? null;

  if (user !== null) {
    return (
      <span data-testid="session">
        Signed in as <strong data-testid="current-user">{user}</strong>{' '}
        <button type="button" data-testid="signout" onClick={() => signOut.mutate()}>
          Sign out
        </button>
      </span>
    );
  }

  return (
    <form
      data-testid="signin-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          signIn.reset();
          return signIn.mutateAsync(name.trim());
        });
      }}
    >
      <input
        data-testid="signin-name"
        placeholder="Your name"
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          signIn.reset();
        }}
      />
      <button type="submit" data-testid="signin-submit" disabled={signIn.isPending}>
        Sign in
      </button>
      {signIn.isError && (
        <span data-testid="signin-error" role="alert">
          Enter a name to sign in.
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 0, Component: SignIn });
