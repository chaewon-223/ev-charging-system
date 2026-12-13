// 관리자 AI 분석 (Gemma). app.js의 5초 자동 갱신과 따로 동작한다.
(() => {
  const $ = (id) => document.getElementById(id);
  const EXAMPLES = [
    '최근 일주일 문제 발생한 거 얼마나 있어?',
    '언제 이용자가 많았어?',
    '미방문이 많은 시간대랑 충전소 알려줘',
    '고장 신고가 많은 충전기는 어디야?',
    '지난주 운영 요약해줘',
    '최근 14일 충전량이랑 요금 정리해줘',
  ];

  async function call(path, options) {
    try {
      return await fetchApi(path, options);
    } catch (error) {
      if (error.status === 401) location.replace('/admin/login.html');
      throw error;
    }
  }

  // ---- AI 연결 상태 ----
  async function loadStatus() {
    const box = $('ai-status');
    try {
      const s = await call('/api/admin/ai/status');
      if (!s.connected) {
        box.className = 'ai-status bad';
        box.textContent = 'AI 서버(Ollama)에 연결 안 됨 · 데이터만 보여 드려요';
      } else if (!s.model_ready) {
        box.className = 'ai-status wait';
        box.textContent = `${s.model} 모델 내려받는 중… (처음 한 번)`;
      } else {
        box.className = 'ai-status ok';
        box.textContent = `${s.model} 연결됨`;
      }
      return s;
    } catch {
      box.className = 'ai-status bad';
      box.textContent = 'AI 서비스에 연결할 수 없어요';
      return null;
    }
  }

  // ---- 질문 → 분석 ----
  function renderFacts(facts) {
    const dl = $('ai-facts');
    dl.replaceChildren(...facts.map((f) => {
      const item = createElement('div', 'summary-item');
      item.append(createElement('dt', '', f.label), createElement('dd', '', f.value));
      return item;
    }));
  }

  // ---- 답: 첫 줄 = 핵심, "- " = 근거, "조치 제안:" = 강조 상자 ----
  function renderAnswer(box, text) {
    box.className = 'ai-answer';
    const lines = text.split('\n').map((l) => l.replace(/\*\*/g, '').trim()).filter(Boolean);
    const nodes = [];
    let list = null;
    lines.forEach((line, index) => {
      const bullet = line.match(/^(?:[-*•]|\d+[.)])\s+(.*)$/);
      if (/^조치\s*제안\s*[:：]/.test(line)) {
        const tip = createElement('p', 'ai-tip');
        tip.append(createElement('strong', '', '조치 제안'), document.createTextNode(line.replace(/^조치\s*제안\s*[:：]\s*/, '')));
        nodes.push(tip);
        list = null;
      } else if (bullet && index > 0) {
        if (!list) { list = createElement('ul', 'ai-points'); nodes.push(list); }
        // 근거는 3줄까지만 (나머지는 그래프와 "근거 데이터"에서 볼 수 있어요)
        if (list.children.length < 3) list.appendChild(createElement('li', '', bullet[1]));
      } else {
        nodes.push(createElement('p', index === 0 ? 'ai-headline' : '', bullet ? bullet[1] : line));
        list = null;
      }
    });
    box.replaceChildren(...nodes);
  }

  // ---- 그래프 (서버가 질문에 맞게 골라 준 것, 최대 3개) ----
  function renderChart(c) {
    const card = createElement('figure', `ai-chart ${c.kind}`);
    const title = createElement('figcaption', '', c.title);
    if (c.note) title.appendChild(createElement('span', 'ai-chart-note', c.note));
    card.appendChild(title);
    const peak = Math.max(1, ...c.bars.map((b) => b.value));
    const top = Math.max(...c.bars.map((b) => b.value));
    const total = c.bars.reduce((acc, b) => acc + b.value, 0);
    if (total === 0) {
      card.appendChild(createElement('p', 'ai-chart-empty', '이 기간에는 기록이 없어요.'));
      return card;
    }
    const list = createElement('ol', 'ai-chart-bars');
    const many = c.bars.length > 12; // 24시간처럼 많으면 라벨을 3칸마다
    c.bars.forEach((b, i) => {
      const li = createElement('li', b.value === top && top > 0 ? 'peak' : '');
      const tip = `${b.label} ${b.value}건${b.part ? ` (미방문 ${b.part})` : ''}`;
      li.dataset.tip = tip;
      li.tabIndex = 0;
      li.setAttribute('aria-label', tip);
      const plot = createElement('span', 'ai-plot');
      const bar = createElement('span', 'ai-bar');
      const size = `${(b.value / peak) * 100}%`;
      if (c.kind === 'column') bar.style.height = size; else bar.style.width = size;
      if (b.part > 0 && b.part < b.value) {
        const part = createElement('span', 'ai-bar-part');
        part.style[c.kind === 'column' ? 'height' : 'width'] = `${(b.part / b.value) * 100}%`;
        bar.appendChild(part);
      } else if (b.part > 0) {
        bar.classList.add('all-part');
      }
      plot.appendChild(bar);
      const label = createElement('span', 'ai-bar-label', many && i % 3 !== 0 ? '' : b.label);
      const value = createElement('span', 'ai-bar-value',
        c.kind === 'column' && b.value !== top ? '' : `${b.value}`);
      if (c.kind === 'column') li.append(value, plot, label); else li.append(label, plot, value);
      list.appendChild(li);
    });
    card.appendChild(list);
    return card;
  }

  let busy = false;
  async function ask(question) {
    const q = question.trim();
    if (!q || busy) return;
    busy = true;
    $('ai-submit').disabled = true;
    $('ai-question').value = q;
    $('ai-result').hidden = false;
    $('ai-question-echo').textContent = `Q. ${q}`;
    $('ai-facts').replaceChildren();
    $('ai-data-lines').replaceChildren();
    $('ai-charts').replaceChildren();
    $('ai-meta').textContent = '';
    const answer = $('ai-answer');
    answer.className = 'ai-answer loading';
    answer.textContent = '통계를 모으고 Gemma가 분석하는 중';
    const started = Date.now();
    try {
      const r = await call('/api/admin/ai/analyze', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ question: q }),
      });
      renderFacts(r.facts);
      $('ai-charts').replaceChildren(...(r.charts || []).map(renderChart));
      $('ai-data-lines').replaceChildren(...r.data_lines.map((line) => createElement('li', '', line)));
      if (r.ai_available) {
        renderAnswer(answer, r.answer);
      } else {
        answer.className = 'ai-answer unavailable';
        answer.textContent = `${r.ai_error}\n아래 "AI가 본 근거 데이터"에서 숫자는 그대로 확인할 수 있어요.`;
      }
      const seconds = ((Date.now() - started) / 1000).toFixed(1);
      $('ai-meta').textContent = `기간: ${r.period} · 모델: ${r.model} · ${seconds}초`;
    } catch (error) {
      answer.className = 'ai-answer unavailable';
      answer.textContent = error.message;
    } finally {
      busy = false;
      $('ai-submit').disabled = false;
    }
  }

  // ---- 시연용 지난 기록 ----
  async function sample(button, method, question, okLabel) {
    if (!(await askConfirm(question, okLabel))) return;
    const out = $('sample-result');
    button.disabled = true;
    out.textContent = '처리 중…';
    try {
      const r = await call('/api/admin/ai/sample-history', {
        method,
        headers: { 'Content-Type': 'application/json' },
        body: method === 'POST' ? JSON.stringify({ days: 14 }) : undefined,
      });
      out.textContent = method === 'POST'
        ? `만들었어요: 예약 ${r.reservations}건(미방문 ${r.no_show}, 취소 ${r.cancelled}), 충전 ${r.sessions}건, 미이동 경고 ${r.warnings}건, 고장 신고 ${r.reports}건`
        : `지웠어요: 예약 ${r.deleted_reservations}건, 충전 기록 ${r.deleted_sessions}건`;
    } catch (error) {
      out.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  }

  // ---- 시작 ----
  $('ai-examples').replaceChildren(...EXAMPLES.map((text) => {
    const chip = createElement('button', 'ai-chip', text);
    chip.type = 'button';
    chip.addEventListener('click', () => ask(text));
    return chip;
  }));
  $('ai-form').addEventListener('submit', (event) => {
    event.preventDefault();
    ask($('ai-question').value);
  });
  $('sample-create').addEventListener('click', (e) => sample(e.currentTarget, 'POST',
    '시연 회원의 지난 2주 이용 기록을 새로 만들까요? 이전 시연 기록은 지워져요.', '만들기'));
  $('sample-delete').addEventListener('click', (e) => sample(e.currentTarget, 'DELETE',
    '시연 회원의 지난 기록(예약·충전·경고·신고)을 모두 지울까요?', '지우기'));

  // 모델을 내려받는 중이면 다 받을 때까지 30초마다 다시 확인
  (async function watch() {
    const s = await loadStatus();
    if (!s || !s.model_ready) setTimeout(watch, 30000);
  })();
})();
