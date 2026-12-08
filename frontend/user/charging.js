// 충전 화면: 방문 확인 → 충전 시작 → (진행률) → 충전 종료 → 차량 이동 완료
// 2초마다 서버 상태를 다시 읽고, 같은 단계면 숫자만 바꿔서 입력 중인 값이 지워지지 않게 한다.

const CHARGING_LABELS = {
  CHARGING: '충전 중',
  COMPLETED: '충전 완료 · 차량 이동 대기',
  OVERSTAYED: '차량 미이동',
  FINISHED: '이용 종료',
};

let currentKey = '';
let state = null; // { active, session }
let slotMinutes = null; // 연장 단위 = 예약 칸 길이 (설정값. 시연 모드면 짧아진다)

function extendLabel() {
  return slotMinutes ? `${formatMinutes(slotMinutes)} 연장` : '연장';
}

function formatClock(iso) {
  return new Date(iso).toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
}

function button(label, className, onClick) {
  const b = createElement('button', `button ${className}`, label);
  b.type = 'button';
  b.addEventListener('click', onClick);
  return b;
}

async function act(path, body, okText, btn) {
  btn.disabled = true;
  try {
    await apiPost(path, body);
    showMessage(el('message'), okText, 'success');
  } catch (error) {
    showMessage(el('message'), error.message, 'error');
  }
  await refreshCharging().catch(() => { /* 다음 주기 */ });
  btn.disabled = false;
}

/* ---- 단계별 화면 ---- */
function viewSession(s) {
  const card = createElement('div', 'charge-view');
  card.append(
    createElement('p', 'charge-title', `${chargerNames.get(s.charger_id) || s.charger_name}`),
    createElement('span', `status-badge status-${s.charging_status.toLowerCase()}`, CHARGING_LABELS[s.charging_status]),
  );
  const big = createElement('p', 'battery-big');
  big.dataset.field = 'battery';
  const bar = createElement('div', 'progress');
  bar.setAttribute('role', 'progressbar');
  bar.setAttribute('aria-label', '충전 진행률');
  bar.setAttribute('aria-valuemin', '0');
  bar.setAttribute('aria-valuemax', '100');
  bar.dataset.field = 'bar';
  bar.appendChild(createElement('span', 'progress-fill'));
  const info = createElement('dl', 'charge-info');
  info.dataset.field = 'info';
  card.append(big, bar, info);

  if (s.charging_status === 'CHARGING') {
    const actions = createElement('div', 'charge-actions');
    actions.append(
      button(extendLabel(), '', (e) => act(`/api/charging-sessions/${s.session_id}/extend`, null,
        `${extendLabel()}했어요.`, e.currentTarget)),
      button('충전 종료', 'primary', (e) => act(`/api/charging-sessions/${s.session_id}/stop`, null,
        '충전을 종료했어요. 차량을 이동해 주세요.', e.currentTarget)),
    );
    card.appendChild(actions);
  } else {
    const warn = createElement('p', s.charging_status === 'OVERSTAYED' ? 'warn-box danger' : 'warn-box');
    warn.dataset.field = 'warn';
    card.append(warn, button('차량 이동 완료', 'primary wide', (e) => act(`/api/charging-sessions/${s.session_id}/move`, null,
      '차량 이동을 확인했어요. 이용해 주셔서 감사합니다!', e.currentTarget)));
  }
  return card;
}

function updateSession(s) {
  const card = el('charging-card');
  const q = (f) => card.querySelector(`[data-field="${f}"]`);
  q('battery').textContent = `${s.battery_level}%`;
  q('bar').setAttribute('aria-valuenow', String(s.charging_progress));
  q('bar').firstChild.style.width = `${s.battery_level}%`;
  const rows = [
    ['시작 배터리', `${s.initial_battery_level}%`],
    ['충전한 양', chargedAmount(s)],
    [s.charging_status === 'CHARGING' ? '요금 (지금까지)' : '충전 요금', `${formatWon(s.charge_cost)} (${s.price_per_kwh}원/kWh)`],
    ['진행률', `${s.charging_progress}% (100%까지)`],
    ['충전 시작', formatClock(s.charging_started_at)],
    [s.charging_status === 'CHARGING' ? '경과 시간' : '충전 시간', chargingElapsed(s)],
  ];
  if (s.charging_status === 'CHARGING') {
    rows.push(['예상 완료', `${formatClock(s.estimated_completion_at)} (${remaining(s.estimated_completion_at) || '곧 완료'})`]);
    rows.push(['예약 종료', `${formatClock(s.reservation_end_at)} (${remaining(s.reservation_end_at) || '곧 종료'}) · 이때 충전이 멈춰요`]);
  } else {
    rows.push(['충전 완료', formatClock(s.charging_completed_at)]);
    rows.push(['이동 마감', formatClock(s.move_deadline_at)]);
  }
  q('info').replaceChildren(...rows.map(([k, v]) => {
    const row = createElement('div');
    row.append(createElement('dt', '', k), createElement('dd', '', v));
    return row;
  }));
  const warn = q('warn');
  if (warn) {
    const left = remaining(s.move_deadline_at);
    warn.textContent = s.charging_status === 'OVERSTAYED' || !left
      ? '⚠ 차량 이동 시간이 지났어요. 미이동 경고가 기록됐고 과태료가 부과될 수 있어요. 바로 이동해 주세요.'
      : `충전이 끝났어요. ${left} 안에 차량을 이동하고 아래 버튼을 눌러 주세요.`;
  }
}

function viewReservation(a) {
  const r = a.reservation;
  const card = createElement('div', 'charge-view');
  card.append(
    createElement('p', 'charge-title', slotLabel(r)),
    createElement('span', `status-badge status-${r.reservation_status.toLowerCase()}`, RESERVATION_LABELS[r.reservation_status]),
  );
  const note = createElement('p', 'charge-note');
  note.dataset.field = 'note';
  card.appendChild(note);

  if (r.reservation_status === 'CONFIRMED') {
    const checkIn = button('방문 확인', 'primary wide', (e) => act(`/api/reservations/${r.reservation_id}/check-in`, null,
      '방문 확인됐어요. 현재 배터리를 입력하고 충전을 시작하세요.', e.currentTarget));
    checkIn.dataset.field = 'checkin';
    card.appendChild(checkIn);
  } else if (r.reservation_status === 'CHECKED_IN') {
    const label = createElement('label', 'level-label');
    const value = createElement('strong', '', '20%');
    const range = createElement('input');
    Object.assign(range, { type: 'range', min: 0, max: 95, step: 5, value: 20 });
    range.addEventListener('input', () => { value.textContent = `${range.value}%`; });
    label.append('지금 배터리 ', value, range);
    const startButton = button('충전 시작', 'primary wide', (e) => act('/api/charging-sessions',
      { reservation_id: r.reservation_id, initial_battery_level: Number(range.value) },
      '충전을 시작했어요.', e.currentTarget));
    startButton.dataset.field = 'start';
    card.append(label, startButton);
  }
  return card;
}

function updateReservation(a) {
  const r = a.reservation;
  const card = el('charging-card');
  const note = card.querySelector('[data-field="note"]');
  if (r.reservation_status === 'CONFIRMED') {
    const early = new Date(a.check_in_from) > new Date();
    note.textContent = early
      ? `${formatClock(a.check_in_from)}부터 방문 확인할 수 있어요.`
      : `${formatClock(a.no_show_at)}까지 방문 확인하지 않으면 미방문으로 자동 취소돼요. (${remaining(a.no_show_at) || '곧 처리'})`;
    card.querySelector('[data-field="checkin"]').disabled = early;
  } else if (r.reservation_status === 'CHECKED_IN') {
    const early = new Date(r.start_time) > new Date();
    note.textContent = early
      ? `방문 확인됐어요. 충전은 예약 시작 ${formatClock(r.start_time)}부터 할 수 있어요. (${remaining(r.start_time)})`
      : '충전기에 연결한 뒤 현재 배터리를 고르고 충전을 시작하세요.';
    card.querySelector('[data-field="start"]').disabled = early;
  } else {
    note.textContent = '충전 정보를 불러오는 중이에요.';
  }
}

function viewEmpty() {
  const box = createElement('div', 'charge-view');
  const link = createElement('a', 'button primary', '충전기 예약하러 가기');
  link.href = '/user/stations.html';
  box.append(createElement('p', 'empty', '지금 이용할 예약이 없어요.'), link);
  return box;
}

async function refreshCharging() {
  const [active, session] = await Promise.all([
    api('/api/reservations/active'),
    api('/api/charging-sessions/current').catch((error) => {
      showMessage(el('message'), `충전 정보를 불러오지 못했어요: ${error.message}`, 'error');
      return null;
    }),
  ]);
  state = { active, session };
  const key = session ? `s${session.session_id}-${session.charging_status}`
    : active ? `r${active.reservation.reservation_id}-${active.reservation.reservation_status}` : 'none';
  if (key !== currentKey) {
    currentKey = key;
    el('charging-card').replaceChildren(session ? viewSession(session) : active ? viewReservation(active) : viewEmpty());
  }
  if (session) updateSession(session);
  else if (active) updateReservation(active);
  renderSteps(active, session);
}

/** 지금 단계 표시: 끝난 단계는 ✓, 지금 단계는 강조, 차량 미이동이면 빨강 */
function renderSteps(active, session) {
  const order = ['visit', 'charge', 'move'];
  let current = null;
  let warn = false;
  if (session) {
    current = session.charging_status === 'CHARGING' ? 'charge' : 'move';
    warn = session.charging_status === 'OVERSTAYED';
    if (session.charging_status === 'FINISHED') current = 'done';
  } else if (active) {
    current = active.reservation.reservation_status === 'CONFIRMED' ? 'visit' : 'charge';
  }
  el('steps').hidden = !current;
  const at = current === 'done' ? order.length : order.indexOf(current);
  el('steps').querySelectorAll('.step').forEach((step, i) => {
    step.className = `step${i < at ? ' done' : ''}${i === at ? (warn ? ' current warn' : ' current') : ''}`;
    if (i === at) step.setAttribute('aria-current', 'step'); else step.removeAttribute('aria-current');
  });
}

(async () => {
  await loadChargerNames().catch(() => { /* 이름 대신 번호로 표시 */ });
  // 로그인 전이면 401이 나지만 startPage가 로그인 화면으로 보내므로 여기서는 무시한다
  slotMinutes = await fetchApi('/api/reservations/policy').then((p) => p.slot_minutes).catch(() => null);
  const me = await startPage(refreshCharging);
  if (!me) return;
  // 충전 화면은 2초마다 갱신 (진행률·남은 시간)
  setInterval(() => { if (!document.hidden) refreshCharging().catch(() => { /* 다음 주기 */ }); }, 2000);
})();
