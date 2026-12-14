import { useEffect, useState } from 'react';

const modules = ['Resumen', 'Lotes', 'Producción', 'Inventario', 'Ventas', 'Gastos', 'Usuarios'];

export default function App() {
  const [selected, setSelected] = useState('Resumen');
  const [apiStatus, setApiStatus] = useState('Comprobando API…');

  useEffect(() => {
    fetch('/api/v1/health').then((response) => response.ok ? response.json() : Promise.reject()).then(() => setApiStatus('API conectada')).catch(() => setApiStatus('API pendiente'));
  }, []);

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">K</span><span>KipEgg</span></div>
      <p className="muted">Panel administrativo</p>
      <nav aria-label="Módulos">{modules.map((module) => <button className={selected === module ? 'nav-item active' : 'nav-item'} key={module} onClick={() => setSelected(module)}>{module}</button>)}</nav>
      <div className="sidebar-footer"><span className="status-dot" /> {apiStatus}</div>
    </aside>
    <main className="main-content">
      <header className="topbar"><div><span className="eyebrow">GRANJA DEMO</span><h1>{selected}</h1></div><button className="profile">Dueño ▾</button></header>
      <section className="hero"><div><span className="eyebrow">CONTROL OPERATIVO</span><h2>Decisiones claras para cada jornada.</h2><p>La base del panel está lista para conectar lotes, producción, inventario y rentabilidad.</p></div><button className="primary">Registrar jornada</button></section>
      <section className="metrics" aria-label="Indicadores principales">{['Producción hoy','Aves activas','Inventario','Margen del mes'].map((label) => <article key={label}><span className="muted">{label}</span><strong>—</strong><small>Se habilita al registrar datos</small></article>)}</section>
      <section className="work-area"><div className="panel"><div className="panel-heading"><h3>Próximos pasos</h3><span className="badge">MVP</span></div><ol><li>Crear la granja y el primer lote.</li><li>Registrar aves iniciales.</li><li>Capturar la primera jornada desde Flutter.</li><li>Revisar indicadores e inventario.</li></ol></div><div className="panel assistant"><div className="panel-heading"><h3>Asistente KipEgg</h3><span className="badge muted-badge">P2</span></div><p>El asistente analizará producción, mortalidad, consumo y costos cuando exista historial suficiente.</p><button className="secondary">Ver contrato del asistente</button></div></section>
    </main>
  </div>;
}
