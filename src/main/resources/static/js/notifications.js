/* 알림창: 상단 종 + 안 읽은 채팅 + 소식 (fragments/auth.html, 로그인했을 때만 불러온다)
 * - /ws/notifications 에 연결하면 서버가 {"type":"unread","rooms":[...],"message":{...}} 를 보낸다 (NotificationWebSocketHandler).
 * - rooms로 종 숫자·목록, 화면의 [data-unread-room="모임 UUID"] 배지, 탭 제목 "(3)"을 맞춘다.
 * - alerts는 저장된 소식(참여·변경·후기 등). 누르면 읽음, ×로 지우기. 바꾸는 요청은 POST /api/notifications/...
 * - message(새 메시지)·alert(새 소식)가 있으면 보고 있는 탭에는 작은 알림을, 안 보고 있으면 허용한 경우 브라우저 알림을 띄운다.
 * - 지금 보고 있는 채팅방은 숫자와 알림에서 뺀다 (chat-room.js가 읽음을 보낸다).
 * 사용자 글은 textContent로만 넣는다.
 */
(() => {
  const $ = id => document.getElementById(id);
  const root = $('notify');
  if (!root) return;
  const btn = $('notifyBtn'), panel = $('notifyPanel'), list = $('notifyList');
  const desktopBtn = $('notifyDesktop'), help = $('notifyHelp');
  const shellData = document.querySelector('.chat-shell')?.dataset;
  const HERE = shellData?.gatheringId || shellData?.dmRoom || null;   // 보고 있는 채팅방
  const TITLE = document.title;
  const DESKTOP_KEY = 'nadeuri.desktopNotify', TOAST_KEY = 'nadeuri.lastToast';
  let rooms = [], alerts = [], alertUnread = 0, socket = null, failures = 0, timer = null;

  const store = {
    get(k) { try { return localStorage.getItem(k); } catch { return null; } },
    set(k, v) { try { localStorage.setItem(k, v); } catch { /* 저장이 막힌 브라우저 */ } },
  };
  const chatUrl = id => rooms.find(r => r.gatheringId === id)?.url ?? '/me/gatherings';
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
    const total = shown.reduce((n, r) => n + r.alertCount, 0) + alertUnread;   // 알림을 끈 방은 종 숫자에서 뺀다
    const badge = $('notifyTotal');
    badge.hidden = !total;
    badge.textContent = label(total);
    btn.setAttribute('aria-label', total ? `알림, 새 알림 ${total}개` : '알림');
    document.title = total ? `(${label(total)}) ${TITLE}` : TITLE;

    document.querySelectorAll('[data-unread-room]').forEach(b => {
      const r = shown.find(x => x.gatheringId === b.dataset.unreadRoom);
      b.hidden = !r;
      b.classList.toggle('is-mention', !!r?.mentioned);
      b.classList.toggle('is-muted', !!r && !r.alertCount);
      b.textContent = r ? (r.mentioned ? '@ ' : '') + label(r.count) : '';
      b.title = r ? `안 읽은 메시지 ${r.count}개` : '';
    });

    $('notifyEmpty').hidden = shown.length > 0 || alerts.length > 0;
    $('notifyChats').hidden = !shown.length;
    list.textContent = '';
    shown.forEach(r => {
      const a = el('a', 'notify-item');
      a.href = r.url;
      const copy = el('span', 'notify-copy');
      copy.append(el('strong', '', `${r.emoji} ${r.title}`),
        el('span', 'notify-last', `${r.lastNickname || '알 수 없음'}: ${r.lastContent}`));
      const count = el('span', 'unread-badge' + (r.mentioned ? ' is-mention' : '') + (r.alertCount ? '' : ' is-muted'), (r.mentioned ? '@ ' : '') + label(r.count));
      if (r.mentioned) count.title = '나를 부른 메시지가 있어요';
      a.append(copy, count);
      const li = document.createElement('li');
      li.appendChild(a);
      list.appendChild(li);
    });
    renderAlerts();
  }

  /* ----- 소식 ----- */
  function ago(at) {
    const min = Math.max(0, Math.floor((Date.now() - new Date(at)) / 60000));
    if (min < 1) return '방금';
    if (min < 60) return `${min}분 전`;
    if (min < 24 * 60) return `${Math.floor(min / 60)}시간 전`;
    if (min < 7 * 24 * 60) return `${Math.floor(min / 1440)}일 전`;
    const d = new Date(at);
    return `${d.getMonth() + 1}월 ${d.getDate()}일`;
  }

  function renderAlerts() {
    const box = $('notifyAlerts');
    // 다시 그려도 키보드로 보던 자리를 잃지 않게 기억해 둔다
    const focused = box.contains(document.activeElement) ? document.activeElement.dataset.key : null;
    $('notifyNews').hidden = !alerts.length;
    $('notifyReadAll').hidden = !alertUnread;
    box.textContent = '';
    alerts.forEach(x => {
      const li = el('li', 'notify-row' + (x.read ? '' : ' is-unread'));
      const item = document.createElement(x.url ? 'a' : 'button');
      item.className = 'notify-item';
      item.dataset.key = `open-${x.id}`;
      if (x.url) item.href = x.url; else item.type = 'button';
      const icon = el('span', 'notify-icon', x.emoji);
      icon.setAttribute('aria-hidden', 'true');
      const copy = el('span', 'notify-copy');
      const head = el('span', 'notify-item-head');
      head.append(el('strong', '', x.title), el('time', '', ago(x.at)));
      copy.append(head, el('span', 'notify-text', x.text));
      if (x.detail) copy.appendChild(el('span', 'notify-detail', x.detail));
      if (!x.read) copy.appendChild(el('span', 'visually-hidden', '안 읽음'));
      item.append(icon, copy);
      item.addEventListener('click', () => {
        if (!x.read) post(`/${x.id}/read`);
      });
      const del = el('button', 'notify-del', '×');
      del.type = 'button';
      del.dataset.key = `del-${x.id}`;
      del.setAttribute('aria-label', `알림 지우기: ${x.title} ${x.text}`);
      del.addEventListener('click', () => post(`/${x.id}/delete`));
      li.append(item, del);
      box.appendChild(li);
    });
    if (focused) (box.querySelector(`[data-key="${focused}"]`) || $('notifyClose')).focus();
  }

  /** 읽음·지우기. 결과는 WebSocket으로 다시 온다 (다른 탭도 같이 바뀐다). 화면을 옮기는 중에도 보내지게 keepalive */
  async function post(path) {
    const csrf = document.querySelector('.auth form input[name="_csrf"]')?.value || '';
    try {
      const r = await fetch(`/api/notifications${path}`, {
        method: 'POST',
        headers: { 'X-CSRF-TOKEN': csrf, 'X-Requested-With': 'XMLHttpRequest' },
        keepalive: true,
        redirect: 'manual',
      });
      if (r.status !== 204) throw new Error('failed');
    } catch {
      renderDesktop('처리하지 못했어요. 새로 고침한 뒤 다시 해 주세요.');
    }
  }
  const newest = () => alerts.reduce((n, x) => Math.max(n, x.id), 0);
  $('notifyReadAll').addEventListener('click', () => post(`/read-all?upTo=${newest()}`));
  $('notifyDeleteAll').addEventListener('click', () => post(`/delete-all?upTo=${newest()}`));

  /* ----- 새 메시지·소식 알림 ----- */
  const toasts = el('div', 'notify-toasts');
  toasts.setAttribute('role', 'status');
  document.body.appendChild(toasts);

  /** x = { key, title, body, url, strong }. 같은 key의 알림은 바꿔 띄운다 */
  function toast(x) {
    toasts.querySelectorAll('.notify-toast').forEach(t => { if (t.dataset.key === x.key) t.remove(); });
    const a = el(x.url ? 'a' : 'div', 'notify-toast' + (x.strong ? ' is-mention' : ''));
    if (x.url) a.href = x.url;
    if (x.onOpen) a.addEventListener('click', x.onOpen);
    a.dataset.key = x.key;
    a.append(el('strong', '', x.title), el('span', '', x.body));
    toasts.appendChild(a);
    while (toasts.children.length > 3) toasts.firstChild.remove();
    setTimeout(() => a.remove(), 6000);
  }

  function notifyMessage(m) {
    if (watching(m.gatheringId)) return;
    const name = rooms.find(r => r.gatheringId === m.gatheringId)?.title ?? '모임 채팅';
    show({
      key: `chat-${m.gatheringId}`, tag: `chat-${m.id}`,
      title: m.mentioned ? `${name} · 나를 불렀어요` : name,
      body: `${m.nickname || '알 수 없음'}: ${m.content}`,
      url: chatUrl(m.gatheringId), strong: m.mentioned,
    });
  }
  function notifyAlert(x) {
    show({
      key: `alert-${x.id}`, tag: `alert-${x.id}`, title: `${x.emoji} ${x.title}`,
      body: x.detail ? `${x.text} (${x.detail})` : x.text, url: x.url, strong: false,
      onOpen: () => post(`/${x.id}/read`),
    });
  }

  function show(x) {
    if (!document.hidden) {
      store.set(TOAST_KEY, x.tag);
      if (panel.hidden) toast(x);
      return;
    }
    if (!desktopOn()) return;
    // 다른 탭을 보고 있으면 그 탭이 이미 알렸다. 안 보는 탭이 여럿이면 tag가 같아 하나로 합쳐진다
    setTimeout(() => {
      if (store.get(TOAST_KEY) === x.tag) return;
      try {
        const n = new Notification(x.title, { body: x.body, tag: `nadeuri-${x.tag}` });
        n.onclick = () => {
          window.focus();
          x.onOpen?.();
          if (x.url && x.url !== location.pathname) location.href = x.url;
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
    render();   // "3분 전"을 지금 기준으로 다시 쓴다
  }
  $('notifyClose').addEventListener('click', () => {
    open(false);
    btn.focus();
  });
  btn.addEventListener('click', () => open(panel.hidden));
  document.addEventListener('click', e => { if (!panel.hidden && !e.composedPath().includes(root)) open(false); });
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
    ws.addEventListener('open', () => document.dispatchEvent(new CustomEvent('nadeuri:online')));
    ws.addEventListener('message', e => {
      failures = 0;
      const data = JSON.parse(e.data);
      if (data.type === 'dm') {   // 개인 채팅 화면(dm-room.js)이 받는다
        document.dispatchEvent(new CustomEvent('nadeuri:dm', { detail: data }));
        return;
      }
      if (data.type !== 'unread') return;
      rooms = data.rooms;
      // 소식(alerts)은 연결할 때와 소식이 바뀔 때만 온다. 없으면 가진 것을 그대로 둔다
      if (data.alerts) {
        alerts = data.alerts;
        alertUnread = data.alertUnread;
      }
      render();
      if (data.message) notifyMessage(data.message);
      if (data.alert) notifyAlert(data.alert);
    });
    ws.addEventListener('close', e => {
      if (socket !== ws) return;
      socket = null;
      document.dispatchEvent(new CustomEvent('nadeuri:offline'));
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

  /* ----- 상단 메뉴: 바깥을 누르거나 Esc로 닫기 ----- */
  const menu = document.querySelector('.auth-menu');
  document.addEventListener('click', e => { if (menu?.open && !menu.contains(e.target)) menu.open = false; });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && menu?.open) {
      menu.open = false;
      menu.querySelector('summary').focus();
    }
  });
})();
