import { useEffect, useState } from 'react';
import Dashboard from './dashboard/Dashboard.jsx';
import FarmWorkspace from './dashboard/FarmWorkspace.jsx';
import { request } from './dashboard/api.js';
import Reports from './reports/Reports.jsx';

const modules = ['Resumen', 'Reportes', 'Lotes', 'Producción', 'Inventario', 'Ventas', 'Gastos', 'Usuarios'];
const farmViews = { Resumen: Dashboard, Reportes: Reports };

function SignIn({ onSignedIn }) {
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setError('');
    setBusy(true);
    try {
      const data = await request('/auth/login', {
        credentials: { username: form.get('username').trim(), password: form.get('password') },
        signal: AbortSignal.timeout(12000),
      });
      if (data.tokenType !== 'Bearer' || typeof data.accessToken !== 'string' || !data.accessToken) {
        throw new Error('La API devolvió una sesión inválida.');
      }
      onSignedIn(data);
    } catch (exception) {
      setError(exception.status === 401 ? 'Revisa el usuario y la contraseña.'
        : 'No se pudo iniciar sesión. Comprueba la conexión con la API.');
    } finally {
      setBusy(false);
    }
  }

  return <form className="panel sign-in" onSubmit={submit}>
    <h2>Inicia sesión para ver tus granjas</h2>
    <label>Usuario<input name="username" autoComplete="username" maxLength={80} required /></label>
    <label>Contraseña<input name="password" type="password" autoComplete="current-password" maxLength={128} required /></label>
    {error && <p className="filter-error" role="alert">{error}</p>}
    <button className="primary" disabled={busy}>{busy ? 'Ingresando…' : 'Ingresar'}</button>
  </form>;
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

  const labels = { checking: 'Comprobando API…', offline: 'API sin conexión', online: 'API conectada' };
  const View = farmViews[selected];

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">K</span><span>KipEgg</span></div>
      <nav aria-label="Módulos">{modules.map((module) =>
        <button className={selected === module ? 'nav-item active' : 'nav-item'} key={module}
          aria-current={selected === module ? 'page' : undefined} onClick={() => setSelected(module)}>{module}</button>
      )}</nav>
      <div className="sidebar-footer">
        <span role="status"><span className={`status-dot ${apiStatus}`} />{labels[apiStatus]}</span>
        {apiStatus === 'offline' && <button className="status-retry" onClick={() => {
          setApiStatus('checking');
          setHealthAttempt((value) => value + 1);
        }}>Volver a comprobar</button>}
      </div>
    </aside>
    <main className="main-content">
      <header className="topbar">
        <h1>{selected === 'Resumen' ? 'Resumen operativo' : selected}</h1>
        {session && <button className="secondary" onClick={() => setSession(null)}>Cerrar sesión</button>}
      </header>
      {!View ? <p className="panel state-panel">Esta sección estará disponible al integrar su módulo.</p>
        : session ? <FarmWorkspace token={session.accessToken} View={View} /> : <SignIn onSignedIn={setSession} />}
    </main>
  </div>;
}
