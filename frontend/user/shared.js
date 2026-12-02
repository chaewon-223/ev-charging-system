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

const NAV_ITEMS = [
  ['/user/', '홈'],
  ['/user/stations.html', '예약하기'],
  ['/user/my.html', '내 예약'],
  ['/user/notifications.html', '알림'],
];

const REFRESH_MS = 5000;
const el = (id) => document.getElementById(id);
const chargerNames = new Map(); // charger_id → "충전소 A-01"
let lastNoticeId = null;

function showMessage(target, text) {
  target.textContent = text;
  target.hidden = !text;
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

/**
 * 화면 안에 그리는 확인창. 브라우저 기본 확인창(window.confirm)은
 * 앱 안 브라우저 등에서 막힐 수 있어 쓰지 않는다. 확인하면 true.
 */
function askConfirm(question, okLabel = '확인') {
  return new Promise((resolve) => {
    const dialog = createElement('dialog', 'confirm-dialog');
    const actions = createElement('div', 'dialog-actions');
    const cancel = createElement('button', 'button', '아니요');
    const ok = createElement('button', 'button danger', okLabel);
    cancel.type = 'button';
    ok.type = 'button';
    actions.append(cancel, ok);
    dialog.append(createElement('p', 'confirm-text', question), actions);
    const finish = (answer) => {
      dialog.close();
      dialog.remove();
      resolve(answer);
    };
    cancel.addEventListener('click', () => finish(false));
    ok.addEventListener('click', () => finish(true));
    dialog.addEventListener('cancel', (event) => { event.preventDefault(); finish(false); }); // Esc 키
    document.body.appendChild(dialog);
    dialog.showModal();
    cancel.focus(); // 실수로 Enter를 눌러도 취소되지 않게
  });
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
  const nav = createElement('nav', 'main-nav');
  nav.setAttribute('aria-label', '메뉴');
  NAV_ITEMS.forEach(([href, label]) => {
    const link = createElement('a', 'nav-link', label);
    link.href = href;
    if (location.pathname === href || (href === '/user/' && location.pathname === '/user/index.html')) {
      link.setAttribute('aria-current', 'page');
    }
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
    showMessage(el('message'), error.message);
    return null;
  }
  renderTopBar(me);
  const tick = async () => {
    await Promise.all([pollNotices(), refresh ? refresh() : null]).catch((error) => showMessage(el('message'), error.message));
  };
  await tick();
  setInterval(() => { if (!document.hidden) tick(); }, REFRESH_MS);
  // 다른 탭에 있다가 돌아오면 바로 갱신 (새 알림 안내도 이때 보인다)
  document.addEventListener('visibilitychange', () => { if (!document.hidden) tick(); });
  return me;
}
