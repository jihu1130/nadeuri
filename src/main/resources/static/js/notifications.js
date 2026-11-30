/* 알림: 상단 종 + 안 읽은 채팅 (fragments/auth.html, 로그인했을 때만 불러온다)
 * - /ws/notifications 에 연결하면 서버가 {"type":"unread","rooms":[...],"message":{...}} 를 보낸다 (NotificationWebSocketHandler).
 * - rooms로 종 숫자·목록, 화면의 [data-unread-room="모임 UUID"] 배지, 탭 제목 "(3)"을 맞춘다.
 * - message(새 메시지)가 있으면 보고 있는 탭에는 작은 알림을, 안 보고 있으면 허용한 경우 브라우저 알림을 띄운다.
 * - 지금 보고 있는 채팅방은 숫자와 알림에서 뺀다 (chat-room.js가 읽음을 보낸다).
 * 사용자 글은 textContent로만 넣는다.
 */
(() => {
  const $ = id => document.getElementById(id);
  const root = $('notify');
  if (!root) return;
  const btn = $('notifyBtn'), panel = $('notifyPanel'), list = $('notifyList');
  const desktopBtn = $('notifyDesktop'), help = $('notifyHelp');
  const HERE = document.querySelector('.chat-shell')?.dataset.gatheringId || null;
  const TITLE = document.title;
  const DESKTOP_KEY = 'nadeuri.desktopNotify', TOAST_KEY = 'nadeuri.lastToast';
  let rooms = [], socket = null, failures = 0, timer = null;

  const store = {
    get(k) { try { return localStorage.getItem(k); } catch { return null; } },
    set(k, v) { try { localStorage.setItem(k, v); } catch { /* 저장이 막힌 브라우저 */ } },
  };
  const chatUrl = id => `/gatherings/${encodeURIComponent(id)}/chat`;
  const label = n => (n > 99 ? '99+' : String(n));
  const el = (tag, cls, text) => {
    const x = document.createElement(tag);
    x.className = cls;
    if (text != null) x.textContent = text;
    return x;
  };
  /** 지금 눈앞에 보이는 채팅방은 곧 읽음 처리되므로 세지 않는다 */
  const watching = id => id === HERE && !document.hidden;

  function render() {
    const shown = rooms.filter(r => !watching(r.gatheringId));
    const total = shown.reduce((n, r) => n + r.count, 0);
    const badge = $('notifyTotal');
    badge.hidden = !total;
    badge.textContent = label(total);
    btn.setAttribute('aria-label', total ? `알림, 안 읽은 메시지 ${total}개` : '알림');
    document.title = total ? `(${label(total)}) ${TITLE}` : TITLE;

    document.querySelectorAll('[data-unread-room]').forEach(b => {
      const r = shown.find(x => x.gatheringId === b.dataset.unreadRoom);
      b.hidden = !r;
      b.classList.toggle('is-mention', !!r?.mentioned);
      b.textContent = r ? (r.mentioned ? '@ ' : '') + label(r.count) : '';
      b.title = r ? `안 읽은 메시지 ${r.count}개` : '';
    });

    $('notifyEmpty').hidden = shown.length > 0;
    list.textContent = '';
    shown.forEach(r => {
      const a = el('a', 'notify-item');
      a.href = chatUrl(r.gatheringId);
      const copy = el('span', 'notify-copy');
      copy.append(el('strong', '', `${r.emoji} ${r.title}`),
        el('span', 'notify-last', `${r.lastNickname || '알 수 없음'}: ${r.lastContent}`));
      const count = el('span', 'unread-badge' + (r.mentioned ? ' is-mention' : ''), (r.mentioned ? '@ ' : '') + label(r.count));
      if (r.mentioned) count.title = '나를 부른 메시지가 있어요';
      a.append(copy, count);
      const li = document.createElement('li');
      li.appendChild(a);
      list.appendChild(li);
    });
  }

  /* ----- 새 메시지 알림 ----- */
  const toasts = el('div', 'notify-toasts');
  toasts.setAttribute('role', 'status');
  document.body.appendChild(toasts);

  function toast(m, title) {
    toasts.querySelectorAll('.notify-toast').forEach(t => { if (t.dataset.room === m.gatheringId) t.remove(); });
    const a = el('a', 'notify-toast' + (m.mentioned ? ' is-mention' : ''));
    a.href = chatUrl(m.gatheringId);
    a.dataset.room = m.gatheringId;
    a.append(el('strong', '', title), el('span', '', `${m.nickname || '알 수 없음'}: ${m.content}`));
    toasts.appendChild(a);
    while (toasts.children.length > 3) toasts.firstChild.remove();
    setTimeout(() => a.remove(), 6000);
  }

  function notify(m) {
    if (watching(m.gatheringId)) return;
    const room = rooms.find(r => r.gatheringId === m.gatheringId);
    const title = m.mentioned ? `${room?.title ?? '모임 채팅'} · 나를 불렀어요` : (room?.title ?? '모임 채팅');
    if (!document.hidden) {
      store.set(TOAST_KEY, String(m.id));
      if (panel.hidden) toast(m, title);
      return;
    }
    if (!desktopOn()) return;
    // 다른 탭을 보고 있으면 그 탭이 이미 알렸다. 안 보는 탭이 여럿이면 tag가 같아 하나로 합쳐진다
    setTimeout(() => {
      if (store.get(TOAST_KEY) === String(m.id)) return;
      try {
        const n = new Notification(title, { body: `${m.nickname || '알 수 없음'}: ${m.content}`, tag: `nadeuri-${m.id}` });
        n.onclick = () => {
          window.focus();
          if (HERE !== m.gatheringId) location.href = chatUrl(m.gatheringId);
          n.close();
        };
      } catch { /* 휴대폰 브라우저 등 지원하지 않음 */ }
    }, 400);
  }

  /* ----- 브라우저 알림 켜기/끄기 (이 브라우저에서만) ----- */
  function desktopOn() {
    return 'Notification' in window && Notification.permission === 'granted' && store.get(DESKTOP_KEY) === '1';
  }
  function renderDesktop(message) {
    desktopBtn.hidden = !('Notification' in window);
    desktopBtn.textContent = desktopOn() ? '브라우저 알림 끄기' : '브라우저 알림 켜기';
    help.hidden = !message;
    help.textContent = message || '';
  }
  desktopBtn.addEventListener('click', async () => {
    if (desktopOn()) {
      store.set(DESKTOP_KEY, '0');
      renderDesktop('');
      return;
    }
    const permission = await Notification.requestPermission();
    if (permission === 'granted') store.set(DESKTOP_KEY, '1');
    renderDesktop(permission === 'granted' ? '다른 창을 보고 있을 때 새 메시지를 알려 드려요.'
      : '브라우저에서 알림이 막혀 있어요. 주소창 왼쪽의 사이트 설정에서 허용해 주세요.');
  });

  /* ----- 종 목록 열고 닫기 ----- */
  function open(show) {
    panel.hidden = !show;
    btn.setAttribute('aria-expanded', String(show));
    if (!show) return;
    toasts.textContent = '';   // 같은 내용이 목록에 있으니 작은 알림이 목록을 가리지 않게 한다
    renderDesktop('');
  }
  btn.addEventListener('click', () => open(panel.hidden));
  document.addEventListener('click', e => { if (!panel.hidden && !root.contains(e.target)) open(false); });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && !panel.hidden) {
      open(false);
      btn.focus();
    }
  });

  /* ----- 연결 (끊기면 2·4·8…60초 뒤 다시, 계속 안 되면 탭을 다시 볼 때까지 쉼) ----- */
  function connect() {
    clearTimeout(timer);
    timer = null;
    const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws/notifications`);
    socket = ws;
    ws.addEventListener('message', e => {
      failures = 0;
      const data = JSON.parse(e.data);
      if (data.type !== 'unread') return;
      rooms = data.rooms;
      render();
      if (data.message) notify(data.message);
    });
    ws.addEventListener('close', e => {
      if (socket !== ws) return;
      socket = null;
      if (e.code === 1008) return;   // 로그아웃·세션 만료
      failures++;
      if (failures <= 8) timer = setTimeout(connect, Math.min(60, 2 ** failures) * 1000);
    });
  }
  document.addEventListener('visibilitychange', () => {
    render();
    if (!document.hidden && !socket && failures > 0) connect();
  });
  // 뒤로 가기로 되살아난 화면은 연결이 끊겨 있을 수 있다
  window.addEventListener('pageshow', e => { if (e.persisted && (!socket || socket.readyState > 1)) connect(); });
  connect();
})();
