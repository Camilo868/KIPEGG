import { useState } from 'react';
import { ConnectionError } from './Dashboard.jsx';
import { useQuery } from './useQuery.js';

export default function FarmWorkspace({ token, View, module }) {
  const [farms, retryFarms] = useQuery('/farms', token, true);
  const [farmId, setFarmId] = useState('');
  if (farms.loading) return <p className="state-panel panel" role="status">Cargando granjas…</p>;
  if (farms.error) return <ConnectionError error={farms.error} retry={retryFarms} />;
  const authorized = farms.data.filter(({ role }) => role === 'OWNER' || role === 'ADMIN');
  if (!authorized.length) return <p className="state-panel panel" role="status">
    Tu cuenta necesita acceso de dueño o administrador a una granja.
  </p>;

  const farm = authorized.find(({ id }) => id === farmId) ?? authorized[0];
  return <>
    <label className="farm-selector">Granja<select value={farm.id} onChange={(event) => setFarmId(event.target.value)}>
      {authorized.map(({ id, name }) => <option key={id} value={id}>{name}</option>)}
    </select></label>
    <View key={`${farm.id}:${module}`} farm={farm} token={token} module={module} />
  </>;
}
