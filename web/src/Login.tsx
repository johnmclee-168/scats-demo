// Sign-in screen shown before authentication, with the mandatory disclaimer.
import { DISCLAIMER } from './App';

export function Login({ onSignIn, error }: { onSignIn: () => void; error?: string }) {
  return (
    <main className="login" id="main">
      <h1>John Lee SCATS Demo</h1>
      <p>A synthetic signal network with live operating modes, alerts and traffic insights.</p>
      {error && <p role="alert">Sign-in failed: {error}</p>}
      <button type="button" onClick={onSignIn}>
        Sign in
      </button>
      <footer>
        <p>{DISCLAIMER}</p>
      </footer>
    </main>
  );
}
