// 충전소 목록 화면
// 규칙: JavaScript 변수는 camelCase, API JSON 키는 snake_case 그대로 사용한다.

const messageEl = document.getElementById('message');
const stationListEl = document.getElementById('station-list');

function showMessage(text) {
  messageEl.textContent = text;
  messageEl.hidden = false;
}

function hideMessage() {
  messageEl.hidden = true;
}

function renderChargers(chargerListEl, chargers) {
  chargerListEl.replaceChildren();
  chargers.forEach((charger) => {
    const item = createElement('li', 'charger-item');
    item.appendChild(createElement('span', 'charger-name', charger.charger_name));
    item.appendChild(
      createElement('span', 'charger-type', chargerTypeLabel(charger))
    );
    item.appendChild(createStatusBadge(charger.charger_status));
    chargerListEl.appendChild(item);
  });
}

async function toggleChargers(station, chargerListEl) {
  // 이미 펼쳐져 있으면 접는다.
  if (!chargerListEl.hidden) {
    chargerListEl.hidden = true;
    return;
  }
  try {
    const chargers = await fetchApi(`/api/stations/${station.station_id}/chargers`);
    renderChargers(chargerListEl, chargers);
    chargerListEl.hidden = false;
    hideMessage();
  } catch (error) {
    showMessage(`충전기 목록을 불러오지 못했어요: ${error.message}`);
  }
}

function renderStations(stations) {
  stationListEl.replaceChildren();
  if (stations.length === 0) {
    showMessage('등록된 충전소가 없어요.');
    return;
  }
  stations.forEach((station) => {
    const card = createElement('li', 'station-card');

    const button = createElement('button', 'station-button');
    button.type = 'button';
    button.appendChild(createElement('span', 'station-name', station.station_name));
    button.appendChild(createElement('span', 'station-address', station.station_address));
    button.appendChild(
      createElement(
        'span',
        'station-count',
        `이용 가능 ${station.available_chargers} / 전체 ${station.total_chargers}`
      )
    );

    const chargerListEl = createElement('ul', 'charger-list');
    chargerListEl.hidden = true;

    button.addEventListener('click', () => toggleChargers(station, chargerListEl));

    card.appendChild(button);
    card.appendChild(chargerListEl);
    stationListEl.appendChild(card);
  });
}

async function loadStations() {
  try {
    const stations = await fetchApi('/api/stations');
    hideMessage();
    renderStations(stations);
  } catch (error) {
    showMessage(`충전소 목록을 불러오지 못했어요: ${error.message}`);
  }
}

loadStations();
