import { useEffect, useState } from 'react';
import Dashboard from './dashboard/Dashboard.jsx';
import FarmWorkspace from './dashboard/FarmWorkspace.jsx';
import { request } from './dashboard/api.js';
import Operations from './operations/Operations.jsx';
import Reports from './reports/Reports.jsx';

const modules = ['Resumen', 'Reportes', 'Lotes', 'Producción', 'Inventario', 'Ventas', 'Gastos', 'Usuarios'];
const farmViews = { Resumen: Dashboard, Reportes: Reports };
const apiStatusLabels = {
  checking: 'Comprobando API…',
  offline: 'API sin conexión',
  online: 'API conectada',
};

function ApiStatus({ apiStatus, onRetry }) {
  return (
    <div className="api-status">
      <span role="status" aria-live="polite" className="api-status-label">
        <span className={`status-dot ${apiStatus}`} aria-hidden="true" />
        {apiStatusLabels[apiStatus]}
      </span>
      {apiStatus === 'offline' && (
        <button type="button" className="status-retry" onClick={onRetry}>
          Volver a comprobar
        </button>
      )}
    </div>
  );
}

function SignIn({ onSignedIn, apiStatus, onRetryHealth }) {
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setError('');
    setBusy(true);
    try {
      const data = await request('/auth/login', {
        credentials: { username: String(form.get('username') ?? '').trim(), password: form.get('password') },
        signal: AbortSignal.timeout(12000),
      });
      if (data.tokenType !== 'Bearer' || typeof data.accessToken !== 'string' || !data.accessToken) {
        throw new Error('La API devolvió una sesión inválida.');
      }
      onSignedIn(data);
    } catch (exception) {
      setError(exception.status === 401
        ? 'Revisa el usuario y la contraseña e inténtalo de nuevo.'
        : 'No se pudo iniciar sesión. Comprueba la conexión con la API.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="sign-in-page">
      <div className="sign-in-card">
        <img
          src="/brand/logo-claro.png"
          alt="KipEgg"
          width="154"
          height="200"
          className="sign-in-logo"
          fetchPriority="high"
        />
        <form className="sign-in-form" onSubmit={submit}>
          <div className="sign-in-heading">
            <h1>Iniciar sesión</h1>
            <p>Acceso al panel administrativo para dueños y administradores.</p>
          </div>
          <label>
            <span>Usuario</span>
            <input
              name="username"
              autoComplete="username"
              spellCheck={false}
              maxLength={80}
              required
            />
          </label>
          <label>
            <span>Contraseña</span>
            <input
              name="password"
              type="password"
              autoComplete="current-password"
              maxLength={128}
              required
            />
          </label>
          {error && <p className="filter-error" role="alert" aria-live="polite">{error}</p>}
          <button type="submit" className="primary sign-in-submit" disabled={busy}>
            {busy ? 'Ingresando…' : 'Ingresar'}
          </button>
        </form>
        <div className="sign-in-footer">
          <ApiStatus apiStatus={apiStatus} onRetry={onRetryHealth} />
        </div>
      </div>
    </main>
  );
}

export default function App() {
  const [selected, setSelected] = useState('Resumen');
  const [apiStatus, setApiStatus] = useState('checking');
  const [healthAttempt, setHealthAttempt] = useState(0);
  const [session, setSession] = useState(null);

  useEffect(() => {
    const controller = new AbortController();
    const timeout = setTimeout(() => {
      controller.abort();
      setApiStatus('offline');
    }, 5000);
    request('/health', { signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted) setApiStatus(data.status === 'ok' ? 'online' : 'offline');
      })
      .catch(() => {
        if (!controller.signal.aborted) setApiStatus('offline');
      })
      .finally(() => clearTimeout(timeout));
    return () => {
      clearTimeout(timeout);
      controller.abort();
    };
  }, [healthAttempt]);

  function retryHealth() {
    setApiStatus('checking');
    setHealthAttempt((value) => value + 1);
  }

  if (!session) {
    return <SignIn onSignedIn={setSession} apiStatus={apiStatus} onRetryHealth={retryHealth} />;
  }

  const View = farmViews[selected] ?? Operations;

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">Saltar al contenido principal</a>
      <aside className="sidebar">
        <div className="sidebar-header">
          <div className="brand">
            <span className="brand-mark">
              <img src="/brand/isotipo-64.png" width="30" height="30" alt="" aria-hidden="true" />
            </span>
            <span translate="no">KipEgg</span>
          </div>
          <div className="mobile-status">
            <ApiStatus apiStatus={apiStatus} onRetry={retryHealth} />
          </div>
        </div>
        <nav aria-label="Módulos">
          {modules.map((module) => (
            <button
              type="button"
              className={selected === module ? 'nav-item active' : 'nav-item'}
              key={module}
              aria-current={selected === module ? 'page' : undefined}
              onClick={() => setSelected(module)}
            >
              {module}
            </button>
          ))}
        </nav>
        <div className="sidebar-footer">
          <ApiStatus apiStatus={apiStatus} onRetry={retryHealth} />
        </div>
      </aside>
      <main id="main-content" className="main-content">
        <header className="topbar">
          <h1>{selected === 'Resumen' ? 'Resumen operativo' : selected}</h1>
          <button type="button" className="secondary" onClick={() => setSession(null)}>
            Cerrar sesión
          </button>
        </header>
        <FarmWorkspace token={session.accessToken} View={View} module={selected} />
      </main>
    </div>
  );
}
