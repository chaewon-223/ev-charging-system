const messageEl = document.getElementById('message');
const summaryEl = document.getElementById('summary');
const rowsEl = document.getElementById('charger-rows');

function renderSummary(stations, chargers) {
  const count = (status) => chargers.filter((c) => c.charger_status === status).length;
  const items = [
    ['충전소', stations.length],
    ['전체 충전기', chargers.length],
    ['이용 가능', count('AVAILABLE')],
    ['충전 중', count('CHARGING')],
    ['점검 중', count('MAINTENANCE')],
  ];
  summaryEl.replaceChildren(...items.map(([label, value]) => {
    const box = createElement('div', 'summary-item');
    box.append(createElement('dt', '', label), createElement('dd', '', value));
    return box;
  }));
}

function renderRows(chargers) {
  rowsEl.replaceChildren(...chargers.map((charger) => {
    const row = createElement('tr');
    [charger.charger_id, charger.station_name, charger.charger_name, chargerTypeLabel(charger)]
      .forEach((value) => row.appendChild(createElement('td', '', value)));
    const statusCell = createElement('td');
    statusCell.appendChild(createStatusBadge(charger.charger_status));
    row.appendChild(statusCell);
    return row;
  }));
  document.getElementById('table-wrap').hidden = false;
}

async function loadDashboard() {
  try {
    const stations = await fetchApi('/api/stations');
    const groups = await Promise.all(stations.map(async (station) => {
      const chargers = await fetchApi(`/api/stations/${station.station_id}/chargers`);
      return chargers.map((c) => ({ ...c, station_name: station.station_name }));
    }));
    const chargers = groups.flat();
    renderSummary(stations, chargers);
    renderRows(chargers);
  } catch (error) {
    messageEl.textContent = `충전기 현황을 불러오지 못했어요: ${error.message}`;
    messageEl.hidden = false;
  }
}

loadDashboard();
