// 도움말(FAQ): 글은 faq.html에 있고, 시간·요금 숫자만 서버 설정값으로 채운다.
// 정책 값은 환경변수라 시연 모드에서 바뀌므로 화면에 숫자를 직접 쓰지 않는다.

/** 600 → "10분", 45 → "45초", 32400 → "9시간" */
function formatSeconds(sec) {
  if (sec < 60) return `${sec}초`;
  if (sec % 60 !== 0) return `${Math.floor(sec / 60)}분 ${sec % 60}초`;
  return formatMinutes(sec / 60);
}

const FORMATS = {
  sec: formatSeconds,
  min: formatMinutes,
  won: (v) => formatWon(v),
  num: (v) => String(v),
};

function fillPolicy(policy) {
  document.querySelectorAll('[data-p]').forEach((node) => {
    const value = policy[node.dataset.p];
    if (value == null) return; // 못 받은 값은 '-'로 둔다
    node.textContent = FORMATS[node.dataset.unit](value);
  });
}

/* ---- AI 도우미 (Gemma): /api/ai/faq. 도움말 내용으로만 답하고, AI가 꺼져 있으면 관련 도움말 원문을 보여 준다 ---- */
const CHAT_EXAMPLES = [
  '늦으면 어떻게 돼요?',
  '요금은 얼마예요?',
  '예약 취소하면 횟수 돌아와요?',
  '충전 끝나고 차는 언제까지 빼야 해요?',
  '원하는 시간이 꽉 찼어요',
];

async function loadAiStatus() {
  const box = el('ai-status');
  try {
    const s = await api('/api/ai/status');
    if (!s.connected) {
      box.className = 'ai-status bad';
      box.textContent = 'AI 연결 안 됨 · 관련 도움말로 대신 답해요';
    } else if (!s.model_ready) {
      box.className = 'ai-status wait';
      box.textContent = 'AI 모델 준비 중 (처음 한 번)';
    } else {
      box.className = 'ai-status ok';
      box.textContent = `${s.model} 연결됨`;
    }
  } catch {
    box.className = 'ai-status bad';
    box.textContent = 'AI 서비스에 연결할 수 없어요';
  }
}

/** 도움말 항목 열고 그 자리로 이동 (AI 답 아래 [관련 도움말] 버튼) */
function openFaq(question) {
  const item = [...document.querySelectorAll('.faq-item')]
    .find((d) => d.querySelector('summary').textContent.trim() === question);
  if (!item) return;
  item.open = true;
  item.scrollIntoView({ behavior: 'smooth', block: 'center' });
  item.classList.remove('flash');
  void item.offsetWidth; // 같은 항목을 다시 눌러도 깜빡이게
  item.classList.add('flash');
}

function chatBubble(kind, text) {
  const li = createElement('li', `chat-msg ${kind}`);
  if (text) li.appendChild(createElement('p', 'chat-text', text));
  el('chat-log').appendChild(li);
  li.scrollIntoView({ block: 'nearest' });
  return li;
}

function renderAnswer(li, r) {
  li.replaceChildren();
  li.classList.remove('loading');
  if (r.answer) {
    r.answer.split('\n').filter((line) => line.trim())
      .forEach((line) => li.appendChild(createElement('p', 'chat-text', line)));
  } else {
    // AI가 꺼져 있을 때: 관련 도움말 원문으로 대신 답한다
    li.appendChild(createElement('p', 'chat-note', 'AI에 연결하지 못해 관련 도움말을 대신 보여 드려요.'));
    if (r.sources[0]) li.appendChild(createElement('p', 'chat-text', r.sources[0].answer));
  }
  if (r.sources.length) {
    const links = createElement('div', 'chat-sources');
    links.appendChild(createElement('span', '', '관련 도움말'));
    r.sources.forEach((s) => {
      const b = createElement('button', 'chat-source', s.question);
      b.type = 'button';
      b.addEventListener('click', () => openFaq(s.question));
      links.appendChild(b);
    });
    li.appendChild(links);
  }
  if (r.ai_available && r.matched) {
    li.appendChild(createElement('p', 'chat-meta', `${r.model} · ${(r.elapsed_ms / 1000).toFixed(1)}초 · AI 답은 틀릴 수 있어요`));
  }
}

async function ask(question) {
  const input = el('chat-input');
  const submit = el('chat-submit');
  question = question.trim();
  if (!question) return;
  chatBubble('me', question);
  input.value = '';
  input.disabled = true;
  submit.disabled = true;
  const li = chatBubble('bot loading', '답을 만드는 중…');
  // 작은 모델을 CPU로 돌리면 처음 답은 오래 걸릴 수 있어 기다린 시간을 보여 준다
  const started = Date.now();
  const timer = setInterval(() => {
    li.firstChild.textContent = `답을 만드는 중… ${Math.floor((Date.now() - started) / 1000)}초`;
  }, 1000);
  try {
    renderAnswer(li, await apiPost('/api/ai/faq', { question }));
  } catch (error) {
    li.classList.remove('loading');
    li.classList.add('error');
    li.firstChild.textContent = error.message;
  } finally {
    clearInterval(timer);
    input.disabled = false;
    submit.disabled = false;
    input.focus();
    li.scrollIntoView({ block: 'nearest' });
  }
}

function setupChat() {
  el('chat-form').addEventListener('submit', (event) => {
    event.preventDefault();
    ask(el('chat-input').value);
  });
  el('chat-examples').replaceChildren(...CHAT_EXAMPLES.map((q) => {
    const b = createElement('button', 'chat-chip', q);
    b.type = 'button';
    b.addEventListener('click', () => { if (!el('chat-submit').disabled) ask(q); });
    return b;
  }));
  loadAiStatus();
}

(async () => {
  const me = await startPage();
  if (!me) return;
  setupChat();
  // 예약 규칙(reservation-service)과 충전 규칙(charger-service)을 합친다. 하나가 꺼져도 나머지는 채운다.
  const [booking, charging] = await Promise.all([
    api('/api/reservations/policy').catch(() => null),
    fetchApi('/api/chargers/policy').catch(() => null),
  ]);
  fillPolicy({ ...booking, ...charging });
  if (!booking || !charging) {
    showMessage(el('message'), '일부 설정값을 불러오지 못했어요. 숫자 대신 -로 보이는 곳이 있어요.');
  }
})();
