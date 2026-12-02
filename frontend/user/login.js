// 로그인·회원가입. 성공하면 서버가 로그인 쿠키를 주고, 원래 가려던 화면으로 돌아간다.

const el = (id) => document.getElementById(id);

// 다른 사이트로 보내지 않도록 /user/ 아래 주소만 허용한다.
function nextPage() {
  const next = new URLSearchParams(location.search).get('next') || '';
  return /^\/user\/[\w./-]*(\?[\w=&%-]*)?$/.test(next) && !next.startsWith('/user/login') ? next : '/user/';
}

function showTab(name) {
  const isLogin = name === 'login';
  el('tab-login').setAttribute('aria-selected', String(isLogin));
  el('tab-signup').setAttribute('aria-selected', String(!isLogin));
  el('login-form').hidden = !isLogin;
  el('signup-form').hidden = isLogin;
  el('message').hidden = true;
  (isLogin ? el('login-form') : el('signup-form')).querySelector('input').focus();
}

async function submit(form, path) {
  const button = form.querySelector('button[type="submit"]');
  button.disabled = true;
  el('message').hidden = true;
  try {
    const body = Object.fromEntries(new FormData(form));
    await fetchApi(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
    location.replace(nextPage());
  } catch (error) {
    el('message').textContent = error.message;
    el('message').hidden = false;
    button.disabled = false;
  }
}

el('tab-login').addEventListener('click', () => showTab('login'));
el('tab-signup').addEventListener('click', () => showTab('signup'));
el('login-form').addEventListener('submit', (event) => { event.preventDefault(); submit(event.target, '/api/auth/login'); });
el('signup-form').addEventListener('submit', (event) => { event.preventDefault(); submit(event.target, '/api/auth/signup'); });

// 이미 로그인했으면 바로 이동
fetchApi('/api/auth/me').then(() => location.replace(nextPage())).catch(() => {
  el('login-form').querySelector('input').focus();
});
