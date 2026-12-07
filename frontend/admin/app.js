// 관리자 화면: 오늘 현황, 충전기 점검, 예약 취소, 충전 현황, 패널티 기록. 5초마다 갱신.

const el = (id) => document.getElementById(id);
const RESERVATION_LABELS = {
  CONFIRMED: '예약 확정', CHECKED_IN: '방문 확인', IN_PROGRESS: '이용 중',
  COMPLETED: '이용 완료', CANCELLED: '취소됨', NO_SHOW: '미방문',
};
const WAITING_LABELS = { WAITING: '대기 중', ASSIGNED: '자동 배정됨', CANCELLED: '취소됨', EXPIRED: '만료됨' };
const SESSION_LABELS = { CHARGING: '충전 중', COMPLETED: '이동 대기', OVERSTAYED: '차량 미이동', FINISHED: '이용 종료' };

const chargerNames = new Map();
const userNames = new Map();
const rendered = {};

function time(iso) {
  return iso ? new Date(iso).toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', hour12: false }) : '-';
}

function dateTime(iso) {
  return iso ? `${new Date(iso).toLocaleDateString('ko-KR', { timeZone: 'Asia/Seoul', month: 'numeric', day: 'numeric' })} ${time(iso)}` : '-';
}

function left(iso) {
  const sec = Math.ceil((new Date(iso) - Date.now()) / 1000);
  if (sec <= 0) return '곧 완료';
  return sec >= 60 ? `${Math.floor(sec / 60)}분 ${sec % 60}초 남음` : `${sec}초 남음`;
}

function showMessage(text) {
  el('message').textContent = text;
  el('message').hidden = !text;
}

// 관리자 로그인이 풀렸으면 로그인 화면으로
async function api(path, options) {
  try {
    return await fetchApi(path, options);
  } catch (error) {
    if (error.status === 401) location.replace('/admin/login.html');
    throw error;
  }
}

function badge(text, cls) {
  return createElement('span', `status-badge status-${cls.toLowerCase()}`, text);
}

function row(cells) {
  const tr = createElement('tr');
  cells.forEach((cell) => {
    const td = createElement('td');
    if (cell instanceof Node) td.appendChild(cell); else td.textContent = cell ?? '-';
    tr.appendChild(td);
  });
  return tr;
}

// 바뀐 표만 다시 그린다 (누르려던 버튼이 사라지지 않게)
function fill(id, items, toRow, emptyText, cols) {
  const snapshot = JSON.stringify(items);
  if (rendered[id] === snapshot) return;
  rendered[id] = snapshot;
  if (items.length === 0) {
    const td = createElement('td', 'empty', emptyText);
    td.colSpan = cols;
    const tr = createElement('tr');
    tr.appendChild(td);
    el(id).replaceChildren(tr);
    return;
  }
  el(id).replaceChildren(...items.map(toRow));
}

function actionButton(label, className, onClick, disabled) {
  const b = createElement('button', `button ${className}`, label);
  b.type = 'button';
  b.disabled = Boolean(disabled);
  b.addEventListener('click', () => onClick(b));
  return b;
}

async function run(button, question, okLabel, request, done) {
  if (question && !(await askConfirm(question, okLabel))) return;
  button.disabled = true;
  try {
    await request();
    showMessage(done);
  } catch (error) {
    showMessage(error.message);
  }
  await refresh().catch(() => { /* 다음 주기 */ });
}

/* ---- 표 ---- */
function chargerRow(c) {
  const inUse = !['AVAILABLE', 'MAINTENANCE'].includes(c.charger_status);
  const toMaintenance = c.charger_status !== 'MAINTENANCE';
  const button = actionButton(toMaintenance ? '점검 시작' : '점검 끝', toMaintenance ? '' : 'primary', (b) => run(b,
    toMaintenance ? `${c.station_name} ${c.charger_name}을 점검 중으로 바꿀까요?` : null, '점검 시작',
    () => fetchApi(`/api/admin/chargers/${c.charger_id}/status`, {
      method: 'PATCH', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ charger_status: toMaintenance ? 'MAINTENANCE' : 'AVAILABLE' }),
    }), toMaintenance ? '점검 중으로 바꿨어요.' : '이용 가능으로 바꿨어요.'), inUse);
  if (inUse) button.title = '차가 있는 충전기는 바꿀 수 없어요';
  return row([c.charger_id, c.station_name, c.charger_name, chargerTypeLabel(c), createStatusBadge(c.charger_status), button]);
}

function reservationRow(r) {
  const cancellable = ['CONFIRMED', 'CHECKED_IN'].includes(r.reservation_status) && new Date(r.end_time) > new Date();
  const cell = cancellable
    ? actionButton('취소', 'danger', (b) => run(b, `${r.user_name}님의 ${time(r.start_time)} 예약을 취소할까요?`, '예약 취소',
      () => fetchApi(`/api/admin/reservations/${r.reservation_id}/cancel`, { method: 'POST' }), '예약을 취소했어요.'))
    : '-';
  return row([`${time(r.start_time)}~${time(r.end_time)}`, chargerNames.get(r.charger_id) || r.charger_id,
    `${r.user_name} (${r.username})`, badge(RESERVATION_LABELS[r.reservation_status], r.reservation_status), cell]);
}

function waitingRow(w) {
  const text = w.waiting_status === 'WAITING' ? `대기 ${w.waiting_position}번` : WAITING_LABELS[w.waiting_status];
  return row([time(w.start_time), chargerNames.get(w.charger_id) || w.charger_id, w.user_name,
    badge(text, w.waiting_status)]);
}

function sessionRow(s) {
  const status = badge(SESSION_LABELS[s.charging_status], s.charging_status);
  return row([chargerNames.get(s.charger_id) || s.charger_name, userNames.get(s.user_id) || `#${s.user_id}`,
    s.charging_status === 'CHARGING'
      ? `${s.initial_battery_level}% → ${s.battery_level}% (진행 ${s.charging_progress}%, ${left(s.estimated_completion_at)})`
      : `${s.initial_battery_level}% → ${s.battery_level}%`,
    s.charge_cost == null ? '-' : `${s.charge_cost.toLocaleString('ko-KR')}원 (${s.charged_kwh}kWh)`, s.has_warning ? (() => {
      const box = createElement('span');
      box.append(status, ' ', badge('경고', 'OVERSTAYED'));
      return box;
    })() : status, dateTime(s.charging_started_at), dateTime(s.charging_completed_at), dateTime(s.vehicle_moved_at)]);
}

const REPORT_LABELS = { BROKEN: '고장', CABLE: '케이블 손상', BLOCKED: '주차 방해', OTHER: '기타' };
let chargerById = new Map();

function reportRow(r) {
  const open = r.report_status === 'OPEN';
  const actions = createElement('span', 'actions');
  if (open) {
    const charger = chargerById.get(r.charger_id);
    if (charger && charger.charger_status === 'AVAILABLE') {
      actions.appendChild(actionButton('점검 시작', '', (b) => run(b, `${chargerNames.get(r.charger_id)}을 점검 중으로 바꿀까요?`,
        '점검 시작', () => fetchApi(`/api/admin/chargers/${r.charger_id}/status`, {
          method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ charger_status: 'MAINTENANCE' }),
        }), '점검 중으로 바꿨어요.')));
    }
    actions.appendChild(actionButton('처리 완료', 'primary', (b) => run(b, '이 신고를 처리 완료로 바꿀까요? 신고자에게 알림이 가요.',
      '처리 완료', () => fetchApi(`/api/admin/charger-reports/${r.report_id}/resolve`, { method: 'POST' }),
      '처리 완료로 바꾸고 신고자에게 알렸어요.')));
  }
  return row([dateTime(r.created_at), chargerNames.get(r.charger_id) || r.charger_name,
    userNames.get(r.user_id) || `#${r.user_id}`, REPORT_LABELS[r.report_type] || r.report_type, r.message || '-',
    badge(open ? '확인 중' : '처리 완료', open ? 'WAITING' : 'FINISHED'), open ? actions : '-']);
}

function renderSummary(chargers, summary) {
  const count = (status) => chargers.filter((c) => c.charger_status === status).length;
  const items = [
    ['전체 충전기', chargers.length], ['이용 가능', count('AVAILABLE')], ['충전 중', count('CHARGING')],
    ['이동 대기·미이동', count('COMPLETED') + count('OVERSTAYED')], ['점검 중', count('MAINTENANCE')],
    ['오늘 예약', summary.today_reservations], ['방문 중', summary.checked_in], ['대기', summary.active_waitings],
    ['오늘 미방문', summary.today_no_shows],
  ];
  el('summary').replaceChildren(...items.map(([label, value]) => {
    const box = createElement('div', 'summary-item');
    box.append(createElement('dt', '', label), createElement('dd', '', value));
    return box;
  }));
}

async function loadChargers() {
  const stations = await api('/api/stations');
  const groups = await Promise.all(stations.map(async (station) => {
    const chargers = await api(`/api/stations/${station.station_id}/chargers`);
    return chargers.map((c) => ({ ...c, station_name: station.station_name }));
  }));
  const chargers = groups.flat();
  chargers.forEach((c) => chargerNames.set(c.charger_id, `${c.station_name} ${c.charger_name}`));
  return chargers;
}

async function refresh() {
  const [chargers, summary, users, reservations, waitings, sessions, warnings, noShows] = await Promise.all([
    loadChargers(), api('/api/admin/summary'), api('/api/admin/users'), api('/api/admin/reservations'),
    api('/api/admin/waiting-list'), api('/api/admin/charging-sessions').catch(() => null),
    api('/api/admin/vehicle-warnings').catch(() => null), api('/api/admin/no-shows'),
  ]);
  const reports = await api('/api/admin/charger-reports').catch(() => null);
  chargerById = new Map(chargers.map((c) => [c.charger_id, c]));
  users.forEach((u) => userNames.set(u.user_id, u.user_name));
  renderSummary(chargers, summary);
  fill('charger-rows', chargers, chargerRow, '충전기가 없어요.', 6);
  fill('reservation-rows', reservations, reservationRow, '오늘 예약이 없어요.', 5);
  fill('waiting-rows', waitings, waitingRow, '오늘 대기가 없어요.', 4);
  fill('session-rows', sessions || [], sessionRow, sessions ? '충전 기록이 없어요.' : '충전 서비스에 연결할 수 없어요.', 8);
  fill('report-rows', reports || [], reportRow, reports ? '고장 신고가 없어요.' : '충전 서비스에 연결할 수 없어요.', 7);
  const warnCount = new Map();
  (warnings || []).forEach((w) => warnCount.set(w.user_id, (warnCount.get(w.user_id) || 0) + 1));
  fill('penalty-rows', users.map((u) => ({ ...u, warnings: warnCount.get(u.user_id) || 0 })),
    (u) => row([u.user_name, u.username, `${u.no_show_count}회`, `${u.warnings}회`]), '회원이 없어요.', 4);
  fill('noshow-rows', noShows, (r) => row([dateTime(r.start_time), chargerNames.get(r.charger_id) || r.charger_id,
    `${r.user_name} (${r.username})`]), '미방문 기록이 없어요.', 3);
  fill('warning-rows', warnings || [], (w) => row([dateTime(w.created_at), chargerNames.get(w.charger_id) || w.charger_name,
    userNames.get(w.user_id) || `#${w.user_id}`, w.message]), '미이동 경고가 없어요.', 4);
}

(async () => {
  try {
    const me = await fetchApi('/api/admin/auth/me');
    el('admin-name').textContent = `${me.admin} 관리자`;
  } catch {
    location.replace('/admin/login.html');
    return;
  }
  el('logout').addEventListener('click', async () => {
    await fetchApi('/api/admin/auth/logout', { method: 'POST' }).catch(() => { /* 이미 풀림 */ });
    location.replace('/admin/login.html');
  });
  await refresh().catch((error) => showMessage(error.message));
  setInterval(() => { if (!document.hidden) refresh().catch((error) => showMessage(error.message)); }, 5000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh().catch(() => {}); });
})();
