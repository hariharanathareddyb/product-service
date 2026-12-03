import React, { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { WebStorageStateStore } from 'oidc-client-ts';
import { AuthProvider, useAuth } from 'react-oidc-context';
import './styles.css';

const { VITE_COGNITO_ISSUER: issuer, VITE_COGNITO_CLIENT_ID: clientId,
  VITE_COGNITO_LOGIN_ORIGIN: loginOrigin, VITE_API_ORIGIN: apiOrigin } = import.meta.env;
const frontendUrl = `${window.location.origin}/`;
const readScope = 'openid products/read';
const isMvcApi = import.meta.env.VITE_PRODUCT_API_MODE === 'mvc';
const showSqsLab = isMvcApi && import.meta.env.VITE_ENABLE_SQS_LAB === 'true';
const productPath = '/api/products/1';
const queueStatusPath = '/api/product-events/status';

function ProductLab() {
  const auth = useAuth();
  const [price, setPrice] = useState('53.00');
  const [name, setName] = useState('Practice Keyboard');
  const [result, setResult] = useState('');
  const [busy, setBusy] = useState(false);

  async function callApi(method, authenticated, path = productPath) {
    const headers = {};
    if (authenticated) {
      const token = auth.user?.access_token;
      if (!token || auth.user.expired) {
        setResult('Sign in again to get a fresh access token.');
        return;
      }
      headers.Authorization = `Bearer ${token}`;
    }

    const request = { method, headers };
    if (method === 'PUT') {
      headers['Content-Type'] = 'application/json';
      request.body = JSON.stringify(isMvcApi ? { name: name.trim(), price: Number(price) } : { price: Number(price) });
    }

    setBusy(true);
    setResult('Sending request…');
    try {
      const response = await fetch(`${apiOrigin}${path}`, request);
      const body = await response.text();
      setResult(`${method} ${path} → HTTP ${response.status}${body ? `\n${body}` : ''}`);
    } catch {
      setResult(`Could not reach the Product API. Check that the backend is running at ${apiOrigin}.`);
    } finally {
      setBusy(false);
    }
  }

  function signIn(scope) {
    void auth.signinRedirect({ scope }).catch(error => setResult(error.message));
  }

  async function signOut() {
    try {
      await auth.removeUser();
      const url = new URL('/logout', loginOrigin);
      url.search = new URLSearchParams({ client_id: clientId, logout_uri: frontendUrl });
      window.location.assign(url);
    } catch (error) {
      setResult(error.message);
    }
  }

  return (
    <main>
      <h1>Product API Security Lab</h1>
      {auth.error && <p role="alert">Sign-in error: {auth.error.message}</p>}
      <section aria-labelledby="account-heading">
        <h2 id="account-heading">Cognito sign-in</h2>
        {auth.isLoading ? <p>Checking sign-in…</p> : auth.isAuthenticated ? (
          <>
            <p>Active scopes: {auth.user?.scope || 'Unavailable'}</p>
            <button type="button" onClick={signOut}>Sign out</button>
          </>
        ) : (
          <div className="actions">
            <button type="button" onClick={() => signIn(readScope)}>Sign in with read access</button>
            <button type="button" onClick={() => signIn(`${readScope} products/write`)}>Sign in with read and write access</button>
          </div>
        )}
      </section>
      <section aria-labelledby="product-heading">
        <h2 id="product-heading">Practice Keyboard</h2>
        <div className="actions">
          <button type="button" disabled={busy} onClick={() => callApi('GET', false)}>Read without a token</button>
          <button type="button" disabled={busy || !auth.isAuthenticated} onClick={() => callApi('GET', true)}>Read with a token</button>
        </div>
        <form onSubmit={event => { event.preventDefault(); void callApi('PUT', true); }}>
          {isMvcApi && <>
            <label htmlFor="name">Product name</label>
            <input id="name" type="text" maxLength={120} required value={name}
              onChange={event => setName(event.target.value)} />
          </>}
          <label htmlFor="price">New price</label>
          <input id="price" type="number" min="0" step="0.01" required value={price}
            onChange={event => setPrice(event.target.value)} />
          <button type="submit" disabled={busy || !auth.isAuthenticated || (isMvcApi && !name.trim())}>
            {isMvcApi ? 'Update product' : 'Update price'}
          </button>
        </form>
      </section>
      {showSqsLab && <section aria-labelledby="queue-heading">
        <h2 id="queue-heading">SQS circuit breaker</h2>
        <div className="actions">
          <button type="button" disabled={busy || !auth.isAuthenticated}
            onClick={() => callApi('GET', true, queueStatusPath)}>Check queue status</button>
          <button type="button" disabled={busy || !auth.isAuthenticated}
            onClick={() => callApi('GET', true, `${queueStatusPath}?simulateFailure=true`)}>Simulate SQS failure</button>
        </div>
      </section>}
      <pre aria-live="polite">{result || 'The API response will appear here.'}</pre>
    </main>
  );
}

const oidcConfig = {
  authority: issuer,
  client_id: clientId,
  redirect_uri: `${frontendUrl}callback`,
  response_type: 'code',
  scope: readScope,
  automaticSilentRenew: false,
  userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  onSigninCallback: () => window.history.replaceState({}, document.title, '/'),
};

createRoot(document.getElementById('root')).render(
  issuer && clientId && loginOrigin && apiOrigin ? (
    <AuthProvider {...oidcConfig}><ProductLab /></AuthProvider>
  ) : (
    <main><h1>Product API Security Lab</h1><p>Complete the Cognito and API settings in <code>.env.local</code>, then restart Vite.</p></main>
  ),
);
