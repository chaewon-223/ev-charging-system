// 손님 화면 공통: 로그인 확인, 상단 메뉴, 알림 배지, 시간 표시
// 규칙: JavaScript 변수는 camelCase, API JSON 키는 snake_case 그대로 사용한다.
// 사용자는 서버가 로그인 쿠키로 정하므로 화면에서 user_id를 보내지 않는다.

const RESERVATION_LABELS = {
  CONFIRMED: '예약 확정',
  CHECKED_IN: '방문 확인',
  IN_PROGRESS: '이용 중',
  COMPLETED: '이용 완료',
  CANCELLED: '취소됨',
  NO_SHOW: '미방문',
};

const WAITING_LABELS = {
  WAITING: '대기 중',
  ASSIGNED: '자동 배정됨',
  CANCELLED: '취소됨',
  EXPIRED: '만료됨',
};

// 홈은 로고(EV 충전 예약)로 간다. 같은 링크가 두 번 있으면 휴대폰 메뉴만 길어져서 뺐다.
const NAV_ITEMS = [
  ['/user/stations.html', '예약하기'],
  ['/user/charging.html', '충전'],
  ['/user/my.html', '내 예약'],
  ['/user/notifications.html', '알림'],
  ['/user/faq.html', '도움말'],
];

const REFRESH_MS = 5000;
const el = (id) => document.getElementById(id);
const chargerNames = new Map(); // charger_id → "충전소 A-01"
const stationNames = new Map(); // station_id → "충전소"
let lastNoticeId = null;

/**
 * 안내 상자에 글을 보여 준다. kind: 'info'(기본) | 'success'(6초 뒤 사라짐) | 'error'
 * 빈 글이면 숨긴다.
 */
function showMessage(target, text, kind = 'info') {
  clearTimeout(target.hideTimer);
  target.textContent = text;
  target.hidden = !text;
  target.classList.remove('success', 'error');
  if (kind !== 'info') target.classList.add(kind);
  if (text && kind === 'success') {
    target.hideTimer = setTimeout(() => { target.hidden = true; }, 6000);
  }
}

function formatTime(iso) {
  return new Date(iso).toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', hour12: false });
}

function formatDate(date) {
  return new Date(date).toLocaleDateString('ko-KR', { timeZone: 'Asia/Seoul', month: 'long', day: 'numeric', weekday: 'short' });
}

function slotLabel(item) {
  const name = chargerNames.get(item.charger_id) || `충전기 ${item.charger_id}`;
  return `${name} · ${formatDate(item.start_time)} ${formatTime(item.start_time)}~${formatTime(item.end_time)}`;
}

/** "12분 30초" (초 단위 차이) */
function formatDuration(ms) {
  const sec = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  if (h > 0) return `${h}시간 ${m}분`;
  return m > 0 ? `${m}분 ${s}초` : `${s}초`;
}

/** 90 → "1시간 30분" */
function formatMinutes(m) {
  const h = Math.floor(m / 60);
  return h > 0 ? `${h}시간${m % 60 ? ` ${m % 60}분` : ''}` : `${m}분`;
}

/** 충전 경과 시간: 충전 중이면 지금까지, 끝났으면 완료 시각까지 */
function chargingElapsed(session) {
  const end = session.charging_completed_at ? new Date(session.charging_completed_at) : new Date();
  return formatDuration(end - new Date(session.charging_started_at));
}

/** 충전한 양: "+13%p (8.3kWh)" — kWh는 서버가 가상 배터리 용량으로 계산 */
function chargedAmount(session) {
  return `+${session.battery_level - session.initial_battery_level}%p (${session.charged_kwh}kWh)`;
}

/** 요금: "2,900원" */
function formatWon(won) {
  return won == null ? '-' : `${won.toLocaleString('ko-KR')}원`;
}

/** 대기 이름: 대기 중이면 '충전소 급속 충전기', 배정되면 실제 충전기 */
function waitingLabel(w) {
  const time = `${formatDate(w.start_time)} ${formatTime(w.start_time)}~${formatTime(w.end_time)}`;
  if (w.waiting_status === 'ASSIGNED' || !w.station_id) return slotLabel(w);
  const station = stationNames.get(w.station_id) || '충전소';
  return `${station} ${w.charger_type === 'FAST' ? '급속' : '완속'} 충전기 (빈 곳 자동 배정) · ${time}`;
}

/** 남은 시간: "3분 20초 남음", 지났으면 null */
function remaining(iso) {
  const ms = new Date(iso) - Date.now();
  return ms > 0 ? `${formatDuration(ms + 999)} 남음` : null;
}

/* ---- 로그인 ---- */
function goLogin() {
  const next = encodeURIComponent(location.pathname + location.search);
  location.replace(`/user/login.html?next=${next}`);
}

// 로그인이 풀렸으면 로그인 화면으로 보낸다.
async function api(path, options) {
  try {
    return await fetchApi(path, options);
  } catch (error) {
    if (error.status === 401) goLogin();
    throw error;
  }
}

function apiPost(path, body) {
  return api(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body || {}) });
}

async function logout() {
  await fetchApi('/api/auth/logout', { method: 'POST' }).catch(() => { /* 이미 풀린 경우 */ });
  location.replace('/user/login.html');
}

/* ---- 상단 메뉴 ---- */
function renderTopBar(me) {
  const bar = createElement('header', 'top-bar');
  const inner = createElement('div', 'top-bar-inner');
  const brand = createElement('a', 'brand', 'EV 충전 예약');
  brand.href = '/user/';
  brand.title = '홈으로';
  // 홈에 있을 때는 로고를 '지금 여기'로 강조한다 (메뉴에 홈 탭이 없으므로)
  if (/\/user\/(index\.html)?$/.test(location.pathname)) brand.setAttribute('aria-current', 'page');
  const nav = createElement('nav', 'main-nav');
  nav.setAttribute('aria-label', '메뉴');
  NAV_ITEMS.forEach(([href, label]) => {
    const link = createElement('a', 'nav-link', label);
    link.href = href;
    if (location.pathname === href) link.setAttribute('aria-current', 'page');
    if (href.endsWith('notifications.html')) {
      const badge = createElement('span', 'nav-badge');
      badge.id = 'nav-badge';
      badge.hidden = true;
      link.appendChild(badge);
    }
    nav.appendChild(link);
  });
  const account = createElement('div', 'account');
  const logoutButton = createElement('button', 'button', '로그아웃');
  logoutButton.type = 'button';
  logoutButton.addEventListener('click', logout);
  account.append(createElement('span', 'account-name', `${me.user_name}님`), logoutButton);
  inner.append(brand, nav, account);
  bar.appendChild(inner);
  el('top-bar').replaceWith(bar);
}

/* ---- 알림 배지와 새 알림 안내 ---- */
function toast(text) {
  const box = el('toast');
  box.textContent = text;
  box.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => { box.hidden = true; }, 6000);
}

async function pollNotices() {
  const notices = await fetchApi('/api/notifications').catch(() => null);
  if (!notices) return null; // 알림 서비스가 멈춰도 다른 기능은 그대로
  const badge = el('nav-badge');
  if (badge) {
    badge.textContent = notices.unread_count;
    badge.hidden = notices.unread_count === 0;
  }
  const newest = notices.notifications[0];
  if (newest && lastNoticeId !== null && newest.notification_id > lastNoticeId && !newest.is_read) {
    toast(`🔔 ${newest.title}: ${newest.message}`);
  }
  lastNoticeId = newest ? newest.notification_id : 0;
  document.dispatchEvent(new CustomEvent('notices', { detail: notices }));
  return notices;
}

async function loadChargerNames() {
  const stations = await fetchApi('/api/stations');
  return Promise.all(stations.map(async (station) => {
    const chargers = await fetchApi(`/api/stations/${station.station_id}/chargers`);
    stationNames.set(station.station_id, station.station_name);
    chargers.forEach((c) => chargerNames.set(c.charger_id, `${station.station_name} ${c.charger_name}`));
    return { station, chargers };
  }));
}

/**
 * 페이지 시작: 로그인 확인 → 상단 메뉴 → 주기적으로 refresh 실행.
 * 로그인 안 했으면 로그인 화면으로 이동하고 null을 돌려준다.
 */
async function startPage(refresh) {
  let me;
  try {
    me = await fetchApi('/api/auth/me');
  } catch (error) {
    if (error.status === 401) {
      goLogin();
      return null;
    }
    showMessage(el('message'), error.message, 'error');
    return null;
  }
  renderTopBar(me);
  const tick = async () => {
    await Promise.all([pollNotices(), refresh ? refresh() : null]).catch((error) => showMessage(el('message'), error.message, 'error'));
  };
  await tick();
  setInterval(() => { if (!document.hidden) tick(); }, REFRESH_MS);
  // 다른 탭에 있다가 돌아오면 바로 갱신 (새 알림 안내도 이때 보인다)
  document.addEventListener('visibilitychange', () => { if (!document.hidden) tick(); });
  return me;
}
