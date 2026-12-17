const encode = encodeURIComponent;
const dateRange = ({ from, to }) => new URLSearchParams({ from, to });

export const modules = {
  Lotes: { resource: '/lots', fields: { code: 'Código', entryDate: 'Ingreso', currentBirds: 'Aves vivas', status: 'Estado' } },
  Producción: { resource: '/daily-records', period: true, lot: true, fields: { recordDate: 'Fecha', eggsTotal: 'Huevos', goodEggs: 'Huevos buenos', feedKg: 'Alimento (kg)', mortality: 'Bajas' } },
  Inventario: { resource: '/inventory', cutoff: true, single: true, fields: { lotId: 'Lote', grade: 'Clasificación', produced: 'Producidos', sold: 'Vendidos', available: 'Disponibles' } },
  Ventas: { resource: '/sales', period: true, fields: { saleDate: 'Fecha', customerName: 'Cliente', total: 'Total', status: 'Estado' } },
  Gastos: { resource: '/expenses', period: true, fields: { expenseDate: 'Fecha', description: 'Descripción', category: 'Categoría', amount: 'Importe', status: 'Estado' } },
  Usuarios: { resource: '/members', fields: { username: 'Usuario', role: 'Rol', active: 'Acceso' } },
};

export function modulePath(farmId, module, filters) {
  const config = modules[module];
  const root = `/farms/${encode(farmId)}`;
  const lot = config.lot ? `/lots/${encode(filters.lotId)}` : '';
  if (config.period) return `${root}${lot}${config.resource}?${dateRange(filters)}`;
  if (config.cutoff) return `${root}${config.resource}?${new URLSearchParams({ asOf: filters.to })}`;
  return `${root}${config.resource}`;
}

export function actionFor(farm, module, row) {
  const root = `/farms/${encode(farm.id)}`;
  if (module === 'Lotes' && row.status === 'ACTIVE' && ['OWNER', 'ADMIN'].includes(farm.role)) {
    return { label: 'Cerrar lote', target: row.code, path: `${root}/lots/${encode(row.id)}/close` };
  }
  if (farm.role !== 'OWNER') return null;
  if (module === 'Ventas' && row.status === 'CONFIRMED') {
    return { label: 'Anular venta', target: row.customerName, path: `${root}/sales/${encode(row.id)}/void`, idempotent: true };
  }
  if (module === 'Gastos' && row.status === 'CONFIRMED') {
    return { label: 'Anular gasto', target: row.description, path: `${root}/expenses/${encode(row.id)}/void`, idempotent: true };
  }
  if (module === 'Usuarios' && row.active) {
    return { label: 'Desactivar acceso', target: row.username, path: `${root}/members/${encode(row.userId)}`,
      method: 'PUT', body: { role: row.role, active: false } };
  }
  return null;
}
