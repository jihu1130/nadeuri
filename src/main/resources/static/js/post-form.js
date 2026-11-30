/* 이야기 글쓰기 (templates/post/form.html)
 * - 글 종류에 맞는 칸만 보여 준다 (data-for="REVIEW TRADE"). 숨긴 칸은 보내지 않는다(disabled)
 * - 모임을 고르면 그 모임 참여자를 불러와 태그할 수 있게 한다
 * - 사진은 보내기 전에 브라우저에서 줄인다 (휴대폰 사진의 회전도 이때 맞춰진다). 못 줄이면 원본 그대로
 */
(() => {
  const $ = id => document.getElementById(id);
  const form = $('postForm');
  const MAX_PHOTOS = Number(form.dataset.photoMax), MAX_SIDE = 1600;

  function category() {
    return form.querySelector('[name="category"]:checked')?.value ?? form.querySelector('[name="category"][type="hidden"]')?.value;
  }
  function syncCategory() {
    const c = category();
    form.querySelectorAll('[data-for]').forEach(box => {
      const on = box.dataset.for.split(' ').includes(c);
      box.hidden = !on;
      if (box instanceof HTMLFieldSetElement) box.disabled = !on;
      box.querySelectorAll('input, select').forEach(x => { x.disabled = !on; });
    });
    $('price').required = c === 'TRADE';
  }
  form.querySelectorAll('[name="category"]').forEach(x => x.addEventListener('change', syncCategory));
  syncCategory();

  /* ----- 함께한 사람 ----- */
  const field = $('tagField'), tagList = $('tagList');
  let selected = new Set(field.dataset.selected ? field.dataset.selected.split(',') : []);
  let request = 0;
  async function loadMembers() {
    const id = $('gathering').value, mine = ++request;
    tagList.textContent = '';
    field.hidden = true;
    if (!id) return;
    try {
      const r = await fetch(`/api/gatherings/${encodeURIComponent(id)}/chat/members`, { headers: { 'X-Requested-With': 'XMLHttpRequest' } });
      if (!r.ok || mine !== request) return;
      const members = (await r.json()).filter(m => !m.blocked && m.userId !== form.dataset.me);
      if (mine !== request || !members.length) return;
      members.forEach(m => {
        const label = document.createElement('label');
        label.className = 'post-tag-choice';
        const box = document.createElement('input');
        box.type = 'checkbox';
        box.name = 'tags';
        box.value = m.userId;
        box.checked = selected.has(m.userId);
        box.disabled = category() === 'TRADE';
        label.append(box, document.createTextNode(`${m.nickname}#${m.tag}`));
        tagList.appendChild(label);
      });
      field.hidden = false;
    } catch { /* 태그만 못 할 뿐 글은 쓸 수 있다 */ }
  }
  $('gathering').addEventListener('change', () => {
    selected = new Set();
    loadMembers();
  });
  loadMembers();

  /* ----- 사진 ----- */
  const photos = $('photos'), status = $('photoStatus');
  async function shrink(file) {
    try {
      const bitmap = await createImageBitmap(file);
      const ratio = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
      const canvas = document.createElement('canvas');
      canvas.width = Math.max(1, Math.round(bitmap.width * ratio));
      canvas.height = Math.max(1, Math.round(bitmap.height * ratio));
      const ctx = canvas.getContext('2d');
      ctx.fillStyle = '#fff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
      const blob = await new Promise(done => canvas.toBlob(done, 'image/jpeg', 0.86));
      return blob ? new File([blob], 'photo.jpg', { type: 'image/jpeg' }) : file;
    } catch {
      return file;
    }
  }
  let busy = null;
  photos.addEventListener('change', () => {
    const kept = form.querySelectorAll('[name="removePhotos"]').length - form.querySelectorAll('[name="removePhotos"]:checked').length;
    if (photos.files.length + kept > MAX_PHOTOS) {
      photos.value = '';
      status.textContent = `사진은 ${MAX_PHOTOS}장까지 올릴 수 있어요.`;
      return;
    }
    const files = [...photos.files];
    status.textContent = files.length ? '사진을 준비하고 있어요…' : '';
    const job = (async () => {
      const ready = await Promise.all(files.map(shrink));
      if (busy !== job) return;   // 그사이 다시 고름
      const box = new DataTransfer();
      ready.forEach(f => box.items.add(f));
      photos.files = box.files;
      status.textContent = files.length ? `사진 ${files.length}장을 골랐어요. 촬영 위치 정보는 저장하지 않아요.` : '';
    })();
    busy = job;
  });
  let submitting = false;
  form.addEventListener('submit', async e => {
    if (submitting) {
      e.preventDefault();
      return;
    }
    submitting = true;
    if (busy) {   // 사진 준비가 끝난 뒤 보낸다
      e.preventDefault();
      await busy.catch(() => {});
      busy = null;
      $('postSubmit').disabled = true;
      HTMLFormElement.prototype.submit.call(form);
    }
  });
  window.addEventListener('pageshow', () => {   // 뒤로 가기로 돌아왔을 때 다시 보낼 수 있게
    submitting = false;
    $('postSubmit').disabled = false;
  });
})();
