// 공통 함수

const STATUS_LABELS = {
  AVAILABLE: '이용 가능',
  RESERVED: '예약됨',
  CHARGING: '충전 중',
  COMPLETED: '이동 대기',
  OVERSTAYED: '차량 미이동',
  MAINTENANCE: '점검 중',
};

// API 호출 공통 함수: {"success": true, "data": ...} 형식에서 data만 꺼낸다.
// 실패하면 error.status(HTTP 코드)와 error.code(error_code)를 담아 던진다.
async function fetchApi(path, options) {
  const response = await fetch(path, options);
  let body = null;
  try {
    body = await response.json();
  } catch {
    // 서비스가 꺼져 nginx가 HTML 오류 페이지를 준 경우
  }
  if (!response.ok || !body || !body.success) {
    const error = new Error((body && body.message) || '서버에 연결할 수 없어요. 잠시 후 다시 시도하세요.');
    error.status = response.status;
    error.code = body && body.error_code;
    throw error;
  }
  return body.data;
}

function createElement(tag, className, text) {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (text !== undefined) el.textContent = text;  // textContent 사용: 값에 HTML이 있어도 안전
  return el;
}

function chargerTypeLabel(charger) {
  return charger.charger_type === 'FAST' ? '급속' : '완속';
}

function createStatusBadge(status) {
  return createElement('span', `status-badge status-${status.toLowerCase()}`, STATUS_LABELS[status] || status);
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
