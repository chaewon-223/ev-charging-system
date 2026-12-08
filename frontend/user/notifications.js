// 알림: 목록, 읽음, 모두 읽음. 목록은 shared.js가 5초마다 보내는 'notices' 이벤트로 갱신한다.

let lastRendered = '';

function renderNotices(notices) {
  const snapshot = JSON.stringify(notices);
  if (snapshot === lastRendered) return;
  lastRendered = snapshot;
  el('read-all').hidden = notices.unread_count === 0;
  const list = el('notice-list');
  if (notices.notifications.length === 0) {
    list.replaceChildren(createElement('li', 'reservation-item empty', '알림이 없어요.'));
    return;
  }
  list.replaceChildren(...notices.notifications.map((notice) => {
    const item = createElement('li', notice.is_read ? 'reservation-item notice' : 'reservation-item notice unread');
    const body = createElement('div', 'reservation-info');
    body.append(createElement('strong', '', notice.title), createElement('span', 'notice-message', notice.message));
    item.append(body, createElement('span', 'notice-time',
      `${formatDate(notice.created_at)} ${formatTime(notice.created_at)}`));
    if (!notice.is_read) {
      const button = createElement('button', 'button', '읽음');
      button.type = 'button';
      button.addEventListener('click', () => markRead(`/api/notifications/${notice.notification_id}/read`, button));
      item.appendChild(button);
    }
    return item;
  }));
}

async function markRead(path, button) {
  button.disabled = true;
  try {
    await apiPost(path);
    await pollNotices();
  } catch (error) {
    showMessage(el('message'), error.message, 'error');
    button.disabled = false;
  }
}

document.addEventListener('notices', (event) => renderNotices(event.detail));

(async () => {
  el('read-all').addEventListener('click', () => markRead('/api/notifications/read-all', el('read-all')));
  const me = await startPage();
  // 알림 서비스가 멈춘 경우 안내
  if (me && lastRendered === '') {
    el('notice-list').replaceChildren(createElement('li', 'reservation-item empty', '알림을 불러오지 못했어요. 잠시 후 다시 확인할게요.'));
  }
})();
