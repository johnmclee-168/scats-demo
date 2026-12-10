// Bootstrap: load runtime config, complete an OIDC callback if present, then show Login or App.
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import type { User } from 'oidc-client-ts';
import { loadConfig } from './config';
import { completeLoginIfCallback, createUserManager } from './auth/auth';
import { App } from './App';
import { Login } from './Login';
import './styles.css';

async function start() {
  const root = createRoot(document.getElementById('root')!);
  const config = await loadConfig();
  const um = createUserManager(config);
  let user: User | null = null;
  let error: string | undefined;
  try {
    user = await completeLoginIfCallback(um);
  } catch (e) {
    error = (e as Error).message;
  }
  um.events.addUserLoaded((u) => {
    user = u;
  });
  const signOut = () => {
    if (config.logoutUrl) {
      void um.removeUser().then(() => window.location.assign(config.logoutUrl!));
    } else {
      void um.signoutRedirect();
    }
  };
  root.render(
    <StrictMode>
      {user && !user.expired ? (
        <App config={config} token={() => user?.access_token} userName={user.profile.preferred_username ?? user.profile.email} onSignOut={signOut} />
      ) : (
        <Login onSignIn={() => void um.signinRedirect()} error={error} />
      )}
    </StrictMode>,
  );
}

void start();
