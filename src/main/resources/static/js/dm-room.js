/* 개인 채팅 화면 (templates/dm/room.html)
 * - 지난 메시지: GET /api/messages/{방}, 보내기: POST 같은 주소, 새 메시지: 알림 WebSocket이 'nadeuri:dm' 이벤트로 준다 (notifications.js)
 * - 끊겼다 다시 붙으면('nadeuri:online') ?after= 로 빠진 것을 채운다
 * - 보고 있고 맨 아래까지 내려왔으면 읽음을 보낸다. 사용자 글은 textContent로만 넣는다
 */
(() => {
  const $ = id => document.getElementById(id);
  const shell = document.querySelector('.chat-shell');
  const ROOM = shell.dataset.dmRoom, ME = shell.dataset.me, API = `/api/messages/${ROOM}`;
  const log = $('dmLog'), list = $('dmList'), input = $('dmInput'), sendBtn = $('dmSend');
  const DELETED = '삭제된 메시지예요', WEEK = ['일', '월', '화', '수', '목', '금', '토'];
  const seen = new Set();
  let oldest = null, newest = 0, readSent = 0, online = false, sending = false;

  function error(text) {
    $('dmError').textContent = text;
    $('dmError').hidden = !text;
  }
  async function get(query) {
    const r = await fetch(API + query, { headers: { 'X-Requested-With': 'XMLHttpRequest' } });
    if (!r.ok) throw new Error('load failed');
    return r.json();
  }
  function post(path, params) {
    const csrf = document.querySelector('.auth form input[name="_csrf"]')?.value || '';
    return fetch(API + path, {
      method: 'POST', body: new URLSearchParams(params), redirect: 'manual',
      headers: { 'X-CSRF-TOKEN': csrf, 'X-Requested-With': 'XMLHttpRequest' },
    });
  }
  const nearBottom = () => log.scrollHeight - log.scrollTop - log.clientHeight < 80;
  const toBottom = () => { log.scrollTop = log.scrollHeight; };
  const day = d => `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;

  function rowOf(m) {
    const mine = m.senderId === ME, at = new Date(m.createdAt);
    const row = document.createElement('div');
    row.className = 'chat-msg' + (mine ? ' is-mine' : '') + (m.deleted ? ' is-deleted' : '');
    row.dataset.id = m.id;
    row.dataset.user = m.senderId;
    row.dataset.day = day(at);
    const body = document.createElement('div');
    body.className = 'chat-body';
    const line = document.createElement('div');
    line.className = 'chat-line';
    const bubble = document.createElement('p');
    bubble.className = 'chat-bubble';
    bubble.textContent = m.deleted ? DELETED : m.content;
    const time = document.createElement('time');
    time.className = 'chat-time';
    time.dateTime = m.createdAt;
    const h = at.getHours();
    time.textContent = `${h < 12 ? '오전' : '오후'} ${h % 12 || 12}:${String(at.getMinutes()).padStart(2, '0')}`;
    line.append(bubble, time);
    if (!mine && !m.deleted) {
      row.classList.add('has-actions');
      const box = document.createElement('span');
      box.className = 'chat-actions';
      const report = document.createElement('a');   // 대화를 떠나지 않게 새 탭에서
      report.className = 'chat-act';
      report.href = `/reports/new?type=DM&id=${Number(m.id)}`;
      report.target = '_blank';
      report.rel = 'noopener';
      report.textContent = '신고';
      box.appendChild(report);
      line.appendChild(box);
      bubble.addEventListener('click', () => row.classList.toggle('show-actions'));
    }
    if (mine && !m.deleted) {
      row.classList.add('has-actions');
      const box = document.createElement('span');
      box.className = 'chat-actions';
      const form = document.createElement('form');
      form.className = 'chat-del-form';
      form.dataset.confirm = '메시지를 삭제할까요? 두 사람 화면에서 모두 "삭제된 메시지예요"로 바뀌고 되돌릴 수 없어요.';
      const del = document.createElement('button');
      del.type = 'submit';
      del.className = 'chat-del danger';
      del.textContent = '삭제';
      form.appendChild(del);
      form.addEventListener('submit', async e => {
        if (form.dataset.confirmed !== '1') return;   // confirm.js가 확인을 받은 뒤 다시 들어온다
        e.preventDefault();
        try {
          const r = await post(`/${m.id}/delete`, {});
          if (r.status !== 204) throw new Error('failed');
          markDeleted(m.id);
        } catch {
          error('지우지 못했어요. 다시 해 주세요.');
        }
      });
      box.appendChild(form);
      line.appendChild(box);
      bubble.addEventListener('click', () => row.classList.toggle('show-actions'));
    }
    body.appendChild(line);
    row.appendChild(body);
    return row;
  }
  function markDeleted(id) {
    const row = list.querySelector(`.chat-msg[data-id="${Number(id)}"]`);
    if (!row) return;
    row.classList.add('is-deleted');
    row.classList.remove('has-actions');
    row.querySelector('.chat-bubble').textContent = DELETED;
    row.querySelector('.chat-actions')?.remove();
  }
  function add(messages, top) {
    const fresh = messages.filter(m => !seen.has(m.id));
    if (fresh.length) {
      const frag = document.createDocumentFragment();
      fresh.forEach(m => {
        seen.add(m.id);
        frag.appendChild(rowOf(m));
        oldest = oldest == null ? m.id : Math.min(oldest, m.id);
        newest = Math.max(newest, m.id);
      });
      if (top) list.insertBefore(frag, list.firstChild); else list.appendChild(frag);
      // 보내기 응답과 WebSocket이 엇갈려 와도 번호 순서를 지킨다
      const rows = [...list.querySelectorAll('.chat-msg')];
      if (rows.some((r, i) => i && Number(rows[i - 1].dataset.id) > Number(r.dataset.id))) {
        rows.sort((a, b) => a.dataset.id - b.dataset.id).forEach(r => list.appendChild(r));
      }
      relayout();
    }
    $('dmEmpty').hidden = seen.size > 0;
  }
  function relayout() {
    list.querySelectorAll('.chat-day').forEach(x => x.remove());
    let prev = null;
    list.querySelectorAll('.chat-msg').forEach(row => {
      if (!prev || prev.dataset.day !== row.dataset.day) {
        const d = new Date(row.querySelector('time').dateTime);
        const el = document.createElement('div');
        el.className = 'chat-day';
        el.textContent = `${d.getFullYear()}년 ${d.getMonth() + 1}월 ${d.getDate()}일 (${WEEK[d.getDay()]})`;
        list.insertBefore(el, row);
        row.classList.remove('is-cont');
      } else {
        row.classList.toggle('is-cont', prev.dataset.user === row.dataset.user);
      }
      prev = row;
    });
  }
  function markRead() {
    if (document.hidden || !nearBottom() || newest <= readSent) return;
    readSent = newest;
    post('/read', { id: newest }).catch(() => { readSent = 0; });
  }

  async function catchUp() {
    const stick = nearBottom();
    try {
      add(await get(newest ? `?after=${newest}` : ''));
      if (stick) toBottom();
      markRead();
    } catch { /* 다음에 다시 */ }
  }
  document.addEventListener('nadeuri:online', () => {
    $('dmConn').hidden = true;
    if (online) catchUp();
    online = true;
  });
  document.addEventListener('nadeuri:offline', () => { $('dmConn').hidden = false; });
  document.addEventListener('nadeuri:dm', e => {
    const { roomId, event, message } = e.detail;
    if (roomId !== ROOM) return;
    if (event === 'deleted') {
      markDeleted(message.id);
      return;
    }
    const stick = nearBottom() || message.senderId === ME;
    add([message]);
    if (stick) toBottom();
    markRead();
  });
  log.addEventListener('scroll', markRead, { passive: true });
  document.addEventListener('visibilitychange', markRead);

  $('dmMore').addEventListener('click', async () => {
    const before = log.scrollHeight;
    $('dmMore').disabled = true;
    try {
      const older = await get(`?before=${oldest}`);
      add(older, true);
      $('dmMore').hidden = older.length < 50;
      log.scrollTop += log.scrollHeight - before;
    } catch {
      error('이전 메시지를 불러오지 못했어요.');
    } finally {
      $('dmMore').disabled = false;
    }
  });

  if (input) {
    const size = () => {
      input.style.height = 'auto';
      input.style.height = Math.min(input.scrollHeight, 140) + 'px';
      sendBtn.disabled = sending || !input.value.trim();
    };
    const send = async () => {
      const text = input.value.trim();
      if (!text || sending) return;
      sending = true;
      sendBtn.disabled = true;
      error('');
      try {
        const r = await post('', { content: text });
        if (r.ok) {
          add([await r.json()]);
          input.value = '';   // 실패하면 글을 남겨 둔다
          toBottom();
        } else {
          error((await r.json().catch(() => ({}))).message || '보내지 못했어요. 새로 고침한 뒤 다시 해 주세요.');
        }
      } catch {
        error('연결이 끊겨서 보내지 못했어요. 다시 해 주세요.');
      } finally {
        sending = false;
        size();
        input.focus();
      }
    };
    input.addEventListener('input', size);
    input.addEventListener('keydown', e => {
      if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
        e.preventDefault();
        send();
      }
    });
    $('dmForm').addEventListener('submit', e => {
      e.preventDefault();
      send();
    });
  }

  get('').then(messages => {
    add(messages);
    $('dmMore').hidden = messages.length < 50;
    toBottom();
    markRead();
  }).catch(() => error('지난 메시지를 불러오지 못했어요.'));
})();
