// 관리자 화면: 오늘 현황, 충전기 점검, 예약 취소, 충전 현황, 패널티 기록. 5초마다 갱신.

const el = (id) => document.getElementById(id);
const RESERVATION_LABELS = {
  CONFIRMED: '예약 확정', CHECKED_IN: '방문 확인', IN_PROGRESS: '이용 중',
  COMPLETED: '이용 완료', CANCELLED: '취소됨', NO_SHOW: '미방문',
};
const WAITING_LABELS = { WAITING: '대기 중', ASSIGNED: '자동 배정됨', CANCELLED: '취소됨', EXPIRED: '만료됨' };
const SESSION_LABELS = { CHARGING: '충전 중', COMPLETED: '이동 대기', OVERSTAYED: '차량 미이동', FINISHED: '이용 종료' };

const chargerNames = new Map();
const stationNames = new Map(); // station_id → 충전소 이름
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

/** 안내 상자. kind: 'info' | 'success'(6초 뒤 사라짐) | 'error' */
function showMessage(text, kind = 'info') {
  const box = el('message');
  clearTimeout(box.hideTimer);
  box.textContent = text;
  box.hidden = !text;
  box.classList.remove('success', 'error');
  if (kind !== 'info') box.classList.add(kind);
  if (text && kind === 'success') box.hideTimer = setTimeout(() => { box.hidden = true; }, 6000);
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

// done: 완료 문구, 또는 서버 응답(data)을 받아 문구([문구, 종류]도 가능)를 만드는 함수
async function run(button, question, okLabel, request, done) {
  if (question && !(await askConfirm(question, okLabel))) return;
  button.disabled = true;
  try {
    const result = await request();
    const out = typeof done === 'function' ? done(result) : done;
    if (Array.isArray(out)) showMessage(...out); else showMessage(out, 'success');
  } catch (error) {
    showMessage(error.message, 'error');
  }
  await refresh().catch(() => { /* 다음 주기 */ });
}

/* ---- 점검 ---- */
let todayReservations = [];

function changeChargerStatus(chargerId, status) {
  return fetchApi(`/api/admin/chargers/${chargerId}/status`, {
    method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ charger_status: status }),
  });
}

/** 이 충전기의 아직 충전을 시작하지 않은 남은 예약 (점검하면 옮기거나 취소된다) */
function pendingReservations(chargerId) {
  const now = new Date();
  return todayReservations.filter((r) => r.charger_id === chargerId
    && ['CONFIRMED', 'CHECKED_IN'].includes(r.reservation_status) && new Date(r.end_time) > now);
}

function maintenanceDone(result) {
  if (!result.reservations_handled) {
    return ['점검 중으로 바꿨지만 예약 서비스에 연결하지 못해 남은 예약은 그대로예요. 오늘 예약 표에서 직접 취소해 주세요.', 'error'];
  }
  const parts = [];
  if (result.moved_reservations) parts.push(`예약 ${result.moved_reservations}건은 다른 충전기로 옮겼어요`);
  if (result.cancelled_reservations) parts.push(`${result.cancelled_reservations}건은 옮길 곳이 없어 취소했어요`);
  return parts.length ? `점검 중으로 바꿨어요. ${parts.join(', ')} (손님에게 알림이 갔어요).` : '점검 중으로 바꿨어요.';
}

function startMaintenance(button, chargerId) {
  const count = pendingReservations(chargerId).length;
  const question = `${chargerNames.get(chargerId)}을 점검 중으로 바꿀까요?`
    + (count ? `\n남은 예약 ${count}건은 같은 충전소의 같은 종류 빈 충전기로 옮기고, 옮길 곳이 없으면 취소해요. 손님에게 알림이 가요.` : '');
  return run(button, question, '점검 시작', () => changeChargerStatus(chargerId, 'MAINTENANCE'), maintenanceDone);
}

/* ---- 표 ---- */
function chargerRow(c) {
  const inUse = !['AVAILABLE', 'MAINTENANCE'].includes(c.charger_status);
  const toMaintenance = c.charger_status !== 'MAINTENANCE';
  const button = actionButton(toMaintenance ? '점검 시작' : '점검 끝', toMaintenance ? '' : 'primary', (b) => (toMaintenance
    ? startMaintenance(b, c.charger_id)
    : run(b, null, '', () => changeChargerStatus(c.charger_id, 'AVAILABLE'), '이용 가능으로 바꿨어요.')), inUse);
  if (inUse) button.title = '차가 있는 충전기는 바꿀 수 없어요';
  return row([c.charger_id, c.station_name, c.charger_name, chargerTypeLabel(c), createStatusBadge(c.charger_status), button]);
}

function reservationRow(r) {
  const cancellable = ['CONFIRMED', 'CHECKED_IN'].includes(r.reservation_status) && new Date(r.end_time) > new Date();
  const cell = cancellable
    ? actionButton('취소', 'danger-outline', (b) => run(b, `${r.user_name}님의 ${time(r.start_time)} 예약을 취소할까요?`, '예약 취소',
      () => fetchApi(`/api/admin/reservations/${r.reservation_id}/cancel`, { method: 'POST' }), '예약을 취소했어요.'))
    : '-';
  return row([`${time(r.start_time)}~${time(r.end_time)}`, chargerNames.get(r.charger_id) || r.charger_id,
    `${r.user_name} (${r.username})`, badge(RESERVATION_LABELS[r.reservation_status], r.reservation_status), cell]);
}

function waitingRow(w) {
  const text = w.waiting_status === 'WAITING' ? `대기 ${w.waiting_position}번` : WAITING_LABELS[w.waiting_status];
  // 대기는 충전소·종류 단위: 배정 전에는 충전기가 없으니 '충전소 급속(빈 곳 자동 배정)'으로 보여 준다
  const target = w.charger_id ? chargerNames.get(w.charger_id) || w.charger_id
    : `${stationNames.get(w.station_id) || `충전소 ${w.station_id}`} ${w.charger_type === 'FAST' ? '급속' : '완속'} (빈 곳 자동 배정)`;
  return row([time(w.start_time), target, w.user_name,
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
      actions.appendChild(actionButton('점검 시작', '', (b) => startMaintenance(b, r.charger_id)));
    }
    actions.appendChild(actionButton('처리 완료', 'primary', (b) => run(b, '이 신고를 처리 완료로 바꿀까요? 신고자에게 알림이 가요.',
      '처리 완료', () => fetchApi(`/api/admin/charger-reports/${r.report_id}/resolve`, { method: 'POST' }),
      '처리 완료로 바꾸고 신고자에게 알렸어요.')));
  }
  return row([dateTime(r.created_at), chargerNames.get(r.charger_id) || r.charger_name,
    userNames.get(r.user_id) || `#${r.user_id}`, REPORT_LABELS[r.report_type] || r.report_type, r.message || '-',
    badge(open ? '확인 중' : '처리 완료', open ? 'WAITING' : 'FINISHED'), open ? actions : '-']);
}

/** 요약: '충전기 상태'와 '오늘 운영' 두 묶음으로 나눠 줄을 맞춘다 */
function renderSummary(chargers, summary) {
  const count = (status) => chargers.filter((c) => c.charger_status === status).length;
  const tiles = (items) => items.map(([label, value]) => {
    const box = createElement('div', 'summary-item');
    box.append(createElement('dt', '', label), createElement('dd', '', value));
    return box;
  });
  el('summary-chargers').replaceChildren(...tiles([
    ['전체', chargers.length], ['이용 가능', count('AVAILABLE')], ['충전 중', count('CHARGING')],
    ['이동 대기', count('COMPLETED') + count('OVERSTAYED')], ['점검 중', count('MAINTENANCE')],
  ]));
  el('summary-today').replaceChildren(...tiles([
    ['예약', summary.today_reservations], ['방문 중', summary.checked_in], ['대기', summary.active_waitings],
    ['미방문', summary.today_no_shows],
  ]));
}

/** 구역 제목 옆 건수 */
function setCount(id, text) {
  el(id).textContent = text;
}

/** 오늘 예약 표: '진행 중만'을 켜면 취소·미방문·완료를 숨긴다 */
function visibleReservations(reservations) {
  if (!el('only-active').checked) return reservations;
  return reservations.filter((r) => ['CONFIRMED', 'CHECKED_IN', 'IN_PROGRESS'].includes(r.reservation_status));
}

async function loadChargers() {
  const stations = await api('/api/stations');
  const groups = await Promise.all(stations.map(async (station) => {
    const chargers = await api(`/api/stations/${station.station_id}/chargers`);
    return chargers.map((c) => ({ ...c, station_name: station.station_name }));
  }));
  const chargers = groups.flat();
  chargers.forEach((c) => chargerNames.set(c.charger_id, `${c.station_name} ${c.charger_name}`));
  stations.forEach((s) => stationNames.set(s.station_id, s.station_name));
  return chargers;
}

async function refresh() {
  const [chargers, summary, users, reservations, waitings, sessions, warnings, noShows] = await Promise.all([
    loadChargers(), api('/api/admin/summary'), api('/api/admin/users'), api('/api/admin/reservations'),
    api('/api/admin/waiting-list'), api('/api/admin/charging-sessions').catch(() => null),
    api('/api/admin/vehicle-warnings').catch(() => null), api('/api/admin/no-shows'),
  ]);
  const reports = await api('/api/admin/charger-reports').catch(() => null);
  todayReservations = reservations;
  chargerById = new Map(chargers.map((c) => [c.charger_id, c]));
  renderTodo(reservations, sessions, reports);
  renderStats(chargers, reservations, sessions);
  users.forEach((u) => userNames.set(u.user_id, u.user_name));
  renderSummary(chargers, summary);
  fill('charger-rows', chargers, chargerRow, '충전기가 없어요.', 6);
  fill('reservation-rows', visibleReservations(reservations), reservationRow,
    el('only-active').checked ? '진행 중인 예약이 없어요.' : '오늘 예약이 없어요.', 5);
  fill('waiting-rows', waitings, waitingRow, '오늘 대기가 없어요.', 4);
  const active = reservations.filter((r) => ['CONFIRMED', 'CHECKED_IN', 'IN_PROGRESS'].includes(r.reservation_status)).length;
  setCount('count-chargers', `${chargers.length}대 · 점검 ${chargers.filter((c) => c.charger_status === 'MAINTENANCE').length}`);
  setCount('count-reservations', `${reservations.length}건 · 진행 중 ${active}`);
  setCount('count-waitings', `${waitings.filter((w) => w.waiting_status === 'WAITING').length}명 대기 중`);
  setCount('count-sessions', sessions ? `충전 중 ${sessions.filter((s) => s.charging_status === 'CHARGING').length}` : '');
  setCount('count-reports', reports ? `확인 중 ${reports.filter((r) => r.report_status === 'OPEN').length}` : '');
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
  // 충전 서비스(충전 현황·경고·고장 신고)가 멈추면 나머지는 보이되 알려 준다
  return sessions && reports && warnings ? [] : ['충전 서비스'];
}

/* ---- 오늘 통계: 이미 받은 데이터로 화면에서 계산한다 ----
 * 예약: /api/admin/reservations (오늘 시작하는 예약 전부, 취소·미방문 포함)
 * 충전: /api/admin/charging-sessions (최근 50건) 중 오늘 시작한 것. 하루 50건이 넘으면 일부가 빠진다. */
function kstHour(iso) {
  return Number(new Date(iso).toLocaleString('en-US', { timeZone: 'Asia/Seoul', hour: '2-digit', hourCycle: 'h23' }));
}

function kstDayRange() {
  const day = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Seoul' }); // 2026-12-09
  const start = new Date(`${day}T00:00:00+09:00`);
  return [start, new Date(start.getTime() + 86400000)];
}

function won(n) {
  return `${Math.round(n).toLocaleString('ko-KR')}원`;
}

function kwh(n) {
  return `${(Math.round(n * 10) / 10).toLocaleString('ko-KR')}kWh`;
}

function percent(part, whole) {
  return whole ? Math.round((part / whole) * 1000) / 10 : 0;
}

function renderStats(chargers, reservations, sessions) {
  const [dayStart, dayEnd] = kstDayRange();
  const booked = reservations.filter((r) => r.reservation_status !== 'CANCELLED');
  const todaySessions = (sessions || []).filter((s) => {
    const t = new Date(s.charging_started_at);
    return t >= dayStart && t < dayEnd;
  });
  const sum = (list, key) => list.reduce((acc, item) => acc + (item[key] || 0), 0);
  const cancelled = reservations.length - booked.length;
  const noShows = booked.filter((r) => r.reservation_status === 'NO_SHOW').length;

  const snapshot = JSON.stringify([chargers.map((c) => [c.charger_id, c.station_id]), reservations, todaySessions, kstHour(new Date())]);
  if (rendered.stats === snapshot) return;
  rendered.stats = snapshot;

  // 요약 숫자
  const tiles = [
    ['오늘 충전량', sessions ? kwh(sum(todaySessions, 'charged_kwh')) : '-'],
    ['충전 요금 합계', sessions ? won(sum(todaySessions, 'charge_cost')) : '-'],
    ['충전 건수', sessions ? `${todaySessions.length}건` : '-'],
    ['예약 (취소 제외)', `${booked.length}건`],
    ['취소', `${cancelled}건`],
    ['미방문률', `${percent(noShows, booked.length)}%`],
  ];
  el('stats-summary').replaceChildren(...tiles.map(([label, value]) => {
    const box = createElement('div', 'summary-item');
    box.append(createElement('dt', '', label), createElement('dd', '', value));
    return box;
  }));

  // 충전소별: 예약된 시간은 오늘 안에 걸친 부분만 센다 (자정을 넘는 완속)
  const stationOf = new Map(chargers.map((c) => [c.charger_id, c.station_id]));
  const stations = [...new Map(chargers.map((c) => [c.station_id, c.station_name])).entries()];
  const rows = stations.map(([stationId, name]) => {
    const count = chargers.filter((c) => c.station_id === stationId).length;
    const mine = booked.filter((r) => stationOf.get(r.charger_id) === stationId);
    const minutes = mine.reduce((acc, r) => {
      const s = Math.max(new Date(r.start_time), dayStart);
      const e = Math.min(new Date(r.end_time), dayEnd);
      return acc + Math.max(0, (e - s) / 60000);
    }, 0);
    const charged = todaySessions.filter((s) => stationOf.get(s.charger_id) === stationId);
    return { name, reservations: mine.length, minutes, rate: percent(minutes, count * 1440),
      sessions: charged.length, kwh: sum(charged, 'charged_kwh'), cost: sum(charged, 'charge_cost') };
  });
  fill('station-stat-rows', rows, (r) => {
    // 막대는 0~100% 실제 비율 (가장 높은 충전소에 맞추면 작은 값도 꽉 차 보여 오해를 산다)
    const meter = createElement('span', 'meter');
    const bar = createElement('span', 'meter-bar');
    bar.style.width = r.rate > 0 ? `max(3px, ${r.rate}%)` : '0';
    meter.append(createElement('span', 'meter-track'), createElement('span', 'meter-value', `${r.rate}%`));
    meter.firstChild.appendChild(bar);
    return row([r.name, `${r.reservations}건`, formatHours(r.minutes), meter,
      sessions ? `${r.sessions}건` : '-', sessions ? kwh(r.kwh) : '-', sessions ? won(r.cost) : '-']);
  }, '충전소가 없어요.', 7);

  // 시간대별 예약 수 (막대 하나 = 1시간). 가장 많은 시간대와 지금 시간대만 숫자를 붙인다.
  const byHour = Array.from({ length: 24 }, () => 0);
  booked.forEach((r) => { byHour[kstHour(r.start_time)] += 1; });
  const peak = Math.max(...byHour);
  const nowHour = kstHour(new Date());
  el('hour-chart').replaceChildren(...byHour.map((n, hour) => {
    const li = createElement('li', hour === nowHour ? 'hour-col now' : 'hour-col');
    li.tabIndex = 0;
    li.dataset.tip = `${hour}시 · ${n}건`;
    li.setAttribute('aria-label', `${hour}시 ${n}건${hour === nowHour ? ' (지금)' : ''}`);
    const bar = createElement('span', 'hour-bar');
    bar.style.height = peak ? `${(n / peak) * 100}%` : '0';
    const label = (n > 0 && n === peak) || (hour === nowHour && n > 0) ? `${n}` : '';
    li.append(createElement('span', 'hour-value', label), createElement('span', 'hour-plot'),
      createElement('span', 'hour-label', hour % 3 === 0 ? `${hour}시` : ''));
    li.children[1].appendChild(bar);
    return li;
  }));
}

/** 90 → "1시간 30분" */
function formatHours(minutes) {
  const m = Math.round(minutes);
  const h = Math.floor(m / 60);
  return h ? `${h}시간${m % 60 ? ` ${m % 60}분` : ''}` : `${m}분`;
}

/* ---- 처리 필요: 관리자가 바로 손대야 하는 일. 없으면 숨긴다 ---- */
function renderTodo(reservations, sessions, reports) {
  const now = new Date();
  const items = [
    [(reports || []).filter((r) => r.report_status === 'OPEN').length, '확인 중인 고장 신고', '#reports'],
    [(sessions || []).filter((s) => s.charging_status === 'OVERSTAYED').length, '차량 미이동', '#sessions'],
    [reservations.filter((r) => r.reservation_status === 'CONFIRMED' && new Date(r.start_time) <= now).length,
      '시작했는데 방문 확인 전인 예약', '#reservations'],
  ].filter(([count]) => count > 0);
  el('todo').hidden = items.length === 0;
  el('todo-list').replaceChildren(...items.map(([count, label, href]) => {
    const link = createElement('a', 'todo-item');
    link.href = href;
    link.append(createElement('strong', '', `${count}건`), ` ${label}`);
    const li = createElement('li');
    li.appendChild(link);
    return li;
  }));
}

/* ---- 마지막 갱신 시각과 연결 상태 ---- */
let lastSuccess = null;

function clock(date) {
  return date.toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
}

async function refreshWithStatus() {
  const status = el('refresh-status');
  try {
    const down = await refresh();
    lastSuccess = new Date();
    status.className = down.length ? 'refresh-status warn' : 'refresh-status';
    status.textContent = down.length
      ? `⚠ ${down.join(', ')}에 연결할 수 없어 일부 표가 비어 있어요 · 마지막 갱신 ${clock(lastSuccess)}`
      : `5초마다 자동 갱신 · 마지막 갱신 ${clock(lastSuccess)}`;
  } catch (error) {
    status.className = 'refresh-status error';
    status.textContent = `⚠ 서버에 연결할 수 없어요 (${error.message}) · `
      + (lastSuccess ? `화면은 ${clock(lastSuccess)} 기준이에요. 다시 시도 중…` : '다시 시도 중…');
  }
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
  el('only-active').addEventListener('change', () => refreshWithStatus());
  await refreshWithStatus();
  setInterval(() => { if (!document.hidden) refreshWithStatus(); }, 5000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refreshWithStatus(); });
})();
