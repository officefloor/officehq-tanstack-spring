import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useSignIn } from './useSession';

/** The sign-in form: type a name and sign in. */
export function SignIn() {
  const [name, setName] = useState('');
  const signIn = useSignIn();
  const submitOnce = useSubmitOnce(signIn);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(name.trim());
  };

  return (
    <form data-testid="signin-form" onSubmit={submit}>
      <label>
        Name{' '}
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
