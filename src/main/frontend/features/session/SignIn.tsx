import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { useCurrentUser } from './useSession';

// Sign in by typing a name; there is no password.
export function SignIn() {
  const [, setUser] = useCurrentUser();
  const [name, setName] = useState('');
  const signIn = useSingleFlightMutation({
    mutationFn: (n: string) => postJson<{ name: string }>('/api/session/signin', { name: n }),
    onSuccess: (res) => setUser(res.name),
  });

  return (
    <form
      data-testid="signin-form"
      onSubmit={(e) => {
        e.preventDefault();
        signIn.reset();
        signIn.mutate(name.trim()); // a blank name is refused by the server
      }}
    >
      <label>
        Your name{' '}
        <input
          data-testid="signin-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            signIn.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="signin-submit" disabled={signIn.isPending}>
        Sign in
      </button>
      {signIn.isError && (
        <p role="alert" data-testid="signin-error">
          Enter a name to sign in.
        </p>
      )}
    </form>
  );
}
