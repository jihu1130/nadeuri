/* 채팅방 설정 창 (templates/chat/room.html): 글자 크기, 이 방 알림, 참여자 차단.
 * chat-room.js 다음에 불러오며 그 파일의 members, list, seen, relayout 등을 함께 쓴다.
 * - 글자 크기는 화면마다 다를 수 있어 이 브라우저(localStorage)에만 저장한다
 * - 차단한 사람의 글은 서버가 보내지 않는다. 이미 화면에 있는 글만 여기서 지운다
 */
(() => {
  const dialog = $('chatSettings'), statusEl = $('chatSettingsStatus'), memberList = $('chatMemberList');
  const SIZE_KEY = 'nadeuri.chatTextSize', SIZES = ['small', 'normal', 'large', 'xlarge'];

  function status(text) {
    statusEl.textContent = text;
    statusEl.hidden = !text;
  }

  async function post(url) {
    const csrf = document.querySelector('.auth form input[name="_csrf"]')?.value || '';
    const r = await fetch(url, {
      method: 'POST',
      headers: { 'X-CSRF-TOKEN': csrf, 'X-Requested-With': 'XMLHttpRequest' },
      redirect: 'manual',
    });
    if (r.status !== 204) throw new Error('failed');
  }
  const FAILED = '저장하지 못했어요. 새로 고침한 뒤 다시 해 주세요.';

  /* ----- 글자 크기 ----- */
  function applySize(size) {
    const stick = nearBottom();
    shell.dataset.textSize = size;
    autosize();
    if (stick) scrollToBottom();   // 글자가 커져도 맨 아래를 보던 사람은 계속 맨 아래
  }
  let saved = null;
  try { saved = localStorage.getItem(SIZE_KEY); } catch { /* 저장이 막힌 브라우저 */ }
  if (SIZES.includes(saved)) {
    $(`textSize-${saved}`).checked = true;
    applySize(saved);
  }
  dialog.querySelectorAll('input[name="textSize"]').forEach(r => r.addEventListener('change', () => {
    applySize(r.value);
    try { localStorage.setItem(SIZE_KEY, r.value); } catch { /* 이번만 적용 */ }
  }));

  /* ----- 이 방 알림 ----- */
  const radios = [...dialog.querySelectorAll('input[name="chatNotify"]')];
  let current = radios.find(r => r.checked);
  radios.forEach(r => r.addEventListener('change', async () => {
    try {
      await post(`/api/gatherings/${GATHERING_ID}/chat/notify?level=${r.value}`);
      current = r;
      status('알림 설정을 저장했어요.');
    } catch {
      current.checked = true;
      status(FAILED);
    }
  }));

  /* ----- 참여자 차단 ----- */
  function renderMembers() {
    memberList.textContent = '';
    members.forEach(m => {
      const li = document.createElement('li');
      li.className = 'chat-member' + (m.blocked ? ' is-blocked' : '');
      const avatar = document.createElement(m.profileImageUrl ? 'img' : 'span');
      avatar.className = 'chat-mention-avatar';
      if (m.profileImageUrl) {
        avatar.src = m.profileImageUrl;
        avatar.alt = '';
        avatar.referrerPolicy = 'no-referrer';
      } else {
        avatar.textContent = m.nickname.slice(0, 1);
        avatar.setAttribute('aria-hidden', 'true');
      }
      const name = document.createElement('a');
      name.className = 'chat-member-name';
      name.href = `/users/${encodeURIComponent(m.userId)}`;
      name.textContent = m.nickname;
      if (isDuplicateName(m)) name.appendChild(tagEl(m.tag));
      li.append(avatar, name);
      if (m.userId === ME) {
        const me = document.createElement('span');
        me.className = 'chat-member-me';
        me.textContent = '나';
        li.appendChild(me);
      } else {
        li.appendChild(blockForm(m));
      }
      memberList.appendChild(li);
    });
  }

  function blockForm(m) {
    const form = document.createElement('form');
    const label = handleOf(m);
    const btn = document.createElement('button');
    btn.type = 'submit';
    btn.className = m.blocked ? 'chat-act' : 'chat-del danger';
    btn.textContent = m.blocked ? '차단 해제' : '차단';
    btn.setAttribute('aria-label', `${label} ${btn.textContent}`);
    form.appendChild(btn);
    if (!m.blocked) {
      form.dataset.confirm = `${label}님을 차단할까요? 이 사람의 채팅과 알림, 이야기 글과 댓글이 보이지 않고 친구도 끊겨요. 상대에게는 알리지 않고, 언제든 풀 수 있어요.`;
    }
    form.addEventListener('submit', e => {
      // 차단은 confirm.js의 확인을 거쳐 confirmed 표시와 함께 다시 들어온다
      if (form.dataset.confirm && form.dataset.confirmed !== '1') return;
      e.preventDefault();
      change(m, label);
    });
    return form;
  }

  async function change(m, label) {
    try {
      await post(`/api/users/${encodeURIComponent(m.userId)}/${m.blocked ? 'unblock' : 'block'}`);
    } catch {
      status(FAILED);
      return;
    }
    if (m.blocked) {
      location.reload();   // 가려져 있던 메시지를 다시 받는다
      return;
    }
    list.querySelectorAll('.chat-msg').forEach(row => {
      if (row.dataset.user !== m.userId) return;
      seen.delete(Number(row.dataset.id));
      row.remove();
    });
    relayout();
    removeTypist(m.userId);
    if (pinned && pinned.userId === m.userId) setPinned(null);
    await loadMembers();
    renderMembers();
    status(`${label}님을 차단했어요.`);
    $('chatSettingsClose').focus();   // 눌렀던 버튼이 사라져서
  }

  /* ----- 열고 닫기 ----- */
  $('chatSettingsBtn').addEventListener('click', async () => {
    status('');
    renderMembers();
    dialog.showModal();
    await loadMembers();   // 그사이 참여하거나 나간 사람
    if (dialog.open) renderMembers();
  });
  $('chatSettingsClose').addEventListener('click', () => dialog.close());
  dialog.addEventListener('click', e => { if (e.target === dialog) dialog.close(); });
})();
