/* 나들이 달리기 (templates/play.html)
 * - 지금 날씨(/api/weather)가 게임 속 날씨가 된다: 비=웅덩이·우산, 눈=붕 뜨는 점프, 맑음·흐림, 저녁 7시~새벽 6시=밤
 * - 게임 계산은 1/120초씩 고정으로 나눠서 해, 화면이 느리거나 빨라도 똑같이 움직인다
 * - 아웃되면 길은 바로 멈추고, 공중이었으면 캐릭터가 땅으로 떨어진 다음 결과가 나온다 (phase: run → fall → over)
 * - 장애물 사이는 언제나 뛰어넘을 수 있는 시간(0.95초 이상)만큼 벌린다
 * - 그림은 모두 canvas로 그린다. 최고 점수는 이 브라우저(localStorage)에만 저장한다
 */
(() => {
  const $ = id => document.getElementById(id);
  const stage = $('playStage'), canvas = $('playCanvas'), ctx = canvas.getContext('2d');
  const panel = $('playPanel'), startBtn = $('playStart'), pauseBtn = $('playPause');
  const W = 800, H = 320, GROUND = 262, STEP = 1 / 120;
  const narrow = matchMedia('(max-width: 590px)');   // 휴대폰: 앞을 조금 덜 보여 주고 크게 그린다 (play.css와 같은 값)
  const viewW = () => (narrow.matches ? 560 : W);
  const BEST_KEY = 'nadeuri.playBest';
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;   // 비·눈·구름 움직임을 줄인다

  const player = { x: 110, w: 30, h: 50, y: GROUND, vy: 0, jumps: 0, shield: false, safe: 0, tilt: 0 };
  const weather = { kind: 'clear', night: false };
  let phase = 'ready', objects = [], speed = 0, distance = 0, bonus = 0, time = 0, nextAt = 0, itemAt = 0, best = 0, pops = [], fallTime = 0;

  try { best = Number(localStorage.getItem(BEST_KEY)) || 0; } catch { /* 저장이 막힌 브라우저 */ }
  const score = () => Math.floor(distance / 10) + bonus;
  const rand = (a, b) => a + Math.random() * (b - a);

  /* ----- 날씨 ----- */
  function applyWeather(w) {
    const hour = new Date().getHours();
    weather.night = hour >= 19 || hour < 6;
    const text = w?.available ? w.description : '';
    weather.kind = /눈/.test(text) ? 'snow' : /비|소나기|빗방울/.test(text) ? 'rain' : /흐림|구름/.test(text) ? 'cloud' : 'clear';
    const when = weather.night ? '밤' : '낮';
    const tips = { rain: '웅덩이를 조심하고 우산을 챙기세요.', snow: '눈길이라 더 붕 떠요.', cloud: '달리기 좋은 날이에요.', clear: '달리기 좋은 날이에요.' };
    $('playWeather').textContent = text
      ? `지금 날씨 ${w.emoji} ${text} ${Math.round(w.temperature)}° · ${when}. ${tips[weather.kind]}`
      : `날씨를 가져오지 못해 맑은 ${when} 길을 달려요.`;
    if (phase !== 'run' && phase !== 'fall') draw();
  }
  async function loadWeather() {
    let lat = 37.5259, lng = 126.9246;   // 홈 화면과 같은 여의도
    try {
      // 위치를 이미 허용한 사람만 내 위치 날씨를 쓴다 (게임 때문에 새로 묻지 않는다)
      const p = await navigator.permissions?.query({ name: 'geolocation' });
      if (p?.state === 'granted') {
        const pos = await new Promise((ok, no) => navigator.geolocation.getCurrentPosition(ok, no, { timeout: 4000, maximumAge: 600000 }));
        lat = pos.coords.latitude;
        lng = pos.coords.longitude;
      }
    } catch { /* 여의도 날씨로 */ }
    try {
      const r = await fetch(`/api/weather?lat=${lat}&lng=${lng}`);
      applyWeather(r.ok ? await r.json() : null);
    } catch {
      applyWeather(null);
    }
  }

  /* ----- 진행 ----- */
  function setPhase(p) {
    phase = p;
    stage.dataset.phase = p;
    panel.hidden = p === 'run' || p === 'fall';
    pauseBtn.hidden = p !== 'run';
  }
  function showPanel(title, text, button) {
    $('playTitle').textContent = title;
    $('playText').textContent = text;
    startBtn.textContent = button;
  }
  function start() {
    if (phase === 'run' || phase === 'fall') return;
    if (phase !== 'pause') {
      objects = [];
      pops = [];
      speed = 300;
      distance = bonus = time = 0;
      nextAt = 1.4;
      itemAt = 3;
      Object.assign(player, { y: GROUND, vy: 0, jumps: 0, shield: false, safe: 0, tilt: 0 });
    }
    setPhase('run');
    hud();
    canvas.focus({ preventScroll: true });
    last = performance.now();
    rest = 0;
    loop();
  }
  function pause() {
    if (phase !== 'run') return;
    setPhase('pause');
    showPanel('잠시 멈췄어요', '쉬었다가 이어서 달려요.', '이어서 하기');
    startBtn.focus({ preventScroll: true });
  }
  /** 부딪힘: 길을 멈추고 떨어지기 시작 */
  function crash() {
    setPhase('fall');
    fallTime = 0;
    player.vy = Math.max(player.vy, -120);   // 올라가던 중이었어도 곧 떨어지게
  }
  function fallStep(dt) {
    fallTime += dt;
    player.tilt = Math.min(Math.PI / 2, player.tilt + dt * 5);
    player.vy += 2400 * dt;
    player.y = Math.min(GROUND, player.y + player.vy * dt);
    if (player.y >= GROUND && fallTime > 0.7) over();
  }
  function over() {
    const s = score(), record = s > best;
    if (record) {
      best = s;
      try { localStorage.setItem(BEST_KEY, String(best)); } catch { /* 이번만 */ }
    }
    setPhase('over');
    hud();
    showPanel(record ? `🎉 최고 기록 ${s}점!` : `${s}점`, record ? '지금까지 가장 멀리 달렸어요.' : `최고 기록은 ${best}점이에요. 한 번 더 달려 볼까요?`, '다시 달리기');
    $('playLive').textContent = `게임이 끝났어요. ${s}점${record ? ', 최고 기록이에요' : ''}.`;
    // 정신없이 누르던 뛰기 키가 바로 "다시 달리기"를 누르지 않게 잠깐 막는다
    startBtn.disabled = true;
    setTimeout(() => {
      startBtn.disabled = false;
      if (phase === 'over') startBtn.focus({ preventScroll: true });
    }, 700);
  }
  function jump() {
    if (phase !== 'run') return;
    if (player.jumps === 0) player.vy = -820;
    else if (player.jumps === 1) player.vy = -690;
    else return;
    player.jumps++;
  }
  function hud() {
    $('playScore').textContent = score();
    $('playBest').textContent = `최고 ${best}`;
  }

  /* ----- 장애물·아이템 ----- */
  const KINDS = {
    rock: { w: 34, h: 28 }, log: { w: 56, h: 24 }, bush: { w: 44, h: 42 },
    puddle: { w: 78, h: 8 },           // 비·눈 오는 날: 낮고 넓다
    kite: { w: 34, h: 30, up: 118 },   // 높이 있어서 뛰지 않아야 피한다
  };
  function spawnObstacle() {
    const pool = ['rock', 'log', 'bush'];
    if (weather.kind === 'rain' || weather.kind === 'snow') pool.push('puddle', 'puddle');
    if (score() > 150 && weather.kind !== 'rain') pool.push('kite');
    const type = pool[Math.floor(Math.random() * pool.length)], k = KINDS[type];
    objects.push({ type, x: W + 40, w: k.w, h: k.h, bottom: GROUND - (k.up || 0) });
  }
  function spawnItem() {
    const shield = !player.shield && Math.random() < 0.22;
    objects.push({ type: shield ? 'shield' : 'snack', item: true, x: W + 40, w: 28, h: 28, bottom: GROUND - rand(64, 120) });
  }
  /**
   * 닿았는지는 네모 상자가 아니라 그림 모양(원·타원 여러 개)으로 본다: 모서리만 스쳐도 아웃되거나, 겹쳤는데 지나가지 않게.
   * 모양 값은 drawPlayer·drawObject와 같아야 한다. 살짝 스친 것은 봐주려고 1px쯤 작게 잡는다.
   */
  function playerParts() {
    const cx = player.x + player.w / 2, y = player.y;
    return [[cx + 2, y - 46, 9], [cx, y - 31, 9], [cx, y - 23, 9], [cx - 11, y - 26, 6], [cx, y - 10, 6], [cx, y - 5, 4]];
  }
  function objectParts(o) {
    const cx = o.x + o.w / 2, b = o.bottom;
    switch (o.type) {
      case 'rock': return [[cx, b - 10, 16, 15]];
      case 'log': return [[o.x + 12, b - 12, 11, 11], [o.x + 22, b - 12, 11, 11], [cx, b - 12, 11, 11], [o.x + o.w - 22, b - 12, 11, 11], [o.x + o.w - 12, b - 12, 11, 11]];
      case 'bush': return [[cx - 11, b - 15, 14, 16], [cx + 11, b - 15, 14, 16], [cx, b - 25, 15, 17]];
      case 'kite': return [[cx, b - o.h / 2, 11, 10], [cx, b - o.h / 2, 15, 3], [cx, b - o.h / 2, 3, 13]];
      default: return [[cx, b - 14, 20, 20]];   // 아이템은 조금 넓게
    }
  }
  function hits(o) {
    if (o.type === 'puddle') {   // 땅을 딛고 있을 때 발이 물에 들어가면
      const foot = player.x + player.w / 2;
      return player.y >= GROUND && foot > o.x + 7 && foot < o.x + o.w - 7;
    }
    return objectParts(o).some(([ex, ey, rx, ry]) => playerParts().some(([x, y, pr]) =>
      ((x - ex) / (rx + pr)) ** 2 + ((y - ey) / (ry + pr)) ** 2 < 1));
  }

  function step(dt) {
    time += dt;
    speed = Math.min(640, 300 + time * 6);
    distance += speed * dt;
    player.vy += (weather.kind === 'snow' ? 1950 : 2400) * dt;
    player.y += player.vy * dt;
    if (player.y >= GROUND) {
      player.y = GROUND;
      player.vy = 0;
      player.jumps = 0;
    }
    player.safe = Math.max(0, player.safe - dt);

    if (time >= nextAt) {
      spawnObstacle();
      nextAt = time + rand(0.95, Math.max(1.25, 1.9 - time * 0.008));
    }
    if (time >= itemAt) {
      spawnItem();
      itemAt = time + rand(1.6, 3.2);
    }
    for (const o of objects) {
      o.x -= speed * dt * (o.type === 'kite' ? 1.08 : 1);
      if (o.done || !hits(o)) continue;
      if (o.type === 'snack') {
        o.done = true;
        bonus += 50;
        pops.push({ x: o.x, y: o.bottom - o.h, t: 0, text: '+50' });
      } else if (o.type === 'shield') {
        o.done = true;
        player.shield = true;
        pops.push({ x: o.x, y: o.bottom - o.h, t: 0, text: '한 번 막아 줘요' });
      } else if (player.safe > 0) {
        continue;
      } else if (player.shield) {
        player.shield = false;
        player.safe = 1;
        o.done = true;
        pops.push({ x: player.x, y: player.y - player.h, t: 0, text: '휴!' });
      } else {
        crash();
        return;
      }
    }
    objects = objects.filter(o => o.x > -100 && !(o.done && o.item));
    pops.forEach(p => { p.t += dt; });
    pops = pops.filter(p => p.t < 0.9);
  }

  let last = 0, rest = 0, frameId = 0;
  /** 그리기 고리는 늘 하나만 돈다 */
  function loop() {
    cancelAnimationFrame(frameId);
    frameId = requestAnimationFrame(frame);
  }
  function frame(now) {
    if (phase !== 'run' && phase !== 'fall') return;
    rest += Math.min(0.1, Math.max(0, now - last) / 1000);
    last = now;
    while (rest >= STEP && (phase === 'run' || phase === 'fall')) {
      if (phase === 'run') step(STEP);
      else fallStep(STEP);
      rest -= STEP;
    }
    draw();
    hud();
    if (phase === 'run' || phase === 'fall') loop();
  }

  /* ----- 그리기 ----- */
  const SKY = {
    clear: ['#bfe6fb', '#f5fbf3'], cloud: ['#ced9df', '#f0f2ee'], rain: ['#9fb2c0', '#d5dde0'], snow: ['#cfdde8', '#f6f9fb'],
    night: ['#26304f', '#5b6286'],
  };
  function ellipse(x, y, rx, ry, color) {
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.ellipse(x, y, rx, ry, 0, 0, Math.PI * 2);
    ctx.fill();
  }
  function box(x, y, w, h, r, color) {
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.roundRect(x, y, w, h, r);
    ctx.fill();
  }
  function background() {
    const g = ctx.createLinearGradient(0, 0, 0, GROUND);
    const [top, bottom] = weather.night ? SKY.night : SKY[weather.kind];
    g.addColorStop(0, top);
    g.addColorStop(1, bottom);
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, W, H);
    if (weather.night) {
      for (let i = 0; i < 26; i++) ellipse((i * 137) % W, (i * 53) % 130 + 8, 1.2, 1.2, 'rgba(255,255,255,.8)');
      ellipse(viewW() - 110, 70, 24, 24, '#f7eec2');
    } else if (weather.kind === 'clear') {
      ellipse(viewW() - 110, 72, 30, 30, '#ffd75e');
    }
    if (weather.kind !== 'clear') {
      for (let i = 0; i < 5; i++) {
        const x = W + 80 - ((calm ? 0 : distance * 0.06) + i * 210) % (W + 160), y = 44 + (i % 3) * 24;
        const c = weather.night ? 'rgba(200,205,225,.35)' : 'rgba(255,255,255,.85)';
        ellipse(x, y, 42, 16, c);
        ellipse(x + 26, y - 8, 26, 16, c);
      }
    }
    // 언덕과 나무 (멀수록 천천히)
    const far = weather.night ? '#3f5560' : weather.kind === 'snow' ? '#dfe9ee' : '#b9d8b0';
    for (let i = 0; i < 5; i++) ellipse(W + 200 - ((calm ? 0 : distance * 0.12) + i * 260) % (W + 400), GROUND + 14, 190, 84, far);
    for (let i = 0; i < 6; i++) {
      const x = W + 60 - ((calm ? 0 : distance * 0.35) + i * 160) % (W + 160);
      box(x - 4, GROUND - 44, 8, 44, 2, weather.night ? '#4b4038' : '#8a6b4c');
      ellipse(x, GROUND - 62, 24, 28, weather.night ? '#355047' : weather.kind === 'snow' ? '#eef4f5' : '#7bb07a');
    }
    // 길
    ctx.fillStyle = weather.night ? '#4d5a4c' : weather.kind === 'snow' ? '#eef3f4' : '#a8cf92';
    ctx.fillRect(0, GROUND, W, H - GROUND);
    ctx.fillStyle = weather.night ? '#77705f' : weather.kind === 'snow' ? '#d9e2e6' : '#ead9b0';
    ctx.fillRect(0, GROUND + 5, W, 32);
    ctx.fillStyle = weather.night ? '#8c8470' : '#d8c391';
    for (let i = 0; i < 14; i++) ctx.fillRect(W + 20 - (distance + i * 62) % (W + 60), GROUND + 20, 18, 3);
  }
  function drawObject(o) {
    const top = o.bottom - o.h, cx = o.x + o.w / 2;
    if (o.type === 'rock') {
      ellipse(cx, o.bottom - 10, o.w / 2, 16, '#8f8c84');
      ellipse(cx - 5, o.bottom - 17, 8, 5, '#b5b2a8');
    } else if (o.type === 'log') {
      box(o.x, top, o.w, o.h, 11, '#8b5e3c');
      ellipse(o.x + o.w - 9, o.bottom - 12, 8, 11, '#d8b48a');
      ellipse(o.x + o.w - 9, o.bottom - 12, 4, 6, '#b98d60');
    } else if (o.type === 'bush') {
      ellipse(cx - 11, o.bottom - 15, 15, 17, '#4f8a55');
      ellipse(cx + 11, o.bottom - 15, 15, 17, '#4f8a55');
      ellipse(cx, o.bottom - 25, 16, 18, '#5f9e63');
    } else if (o.type === 'puddle') {
      ellipse(cx, o.bottom + 3, o.w / 2, 7, weather.kind === 'snow' ? '#b7dcf0' : '#5f93b8');
      ellipse(cx - 10, o.bottom + 1, 14, 2.2, 'rgba(255,255,255,.6)');
    } else if (o.type === 'kite') {
      ctx.fillStyle = '#e2674a';
      ctx.beginPath();
      ctx.moveTo(cx, top);
      ctx.lineTo(o.x + o.w, top + o.h / 2);
      ctx.lineTo(cx, o.bottom);
      ctx.lineTo(o.x, top + o.h / 2);
      ctx.fill();
      ctx.strokeStyle = '#8c5a45';
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(cx, o.bottom);
      ctx.quadraticCurveTo(cx + 30, o.bottom + 12, cx + 44, o.bottom - 2);
      ctx.stroke();
    } else if (o.item) {
      ellipse(cx, o.bottom - 14, 17, 17, 'rgba(255,255,255,.75)');
      ctx.font = '20px sans-serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = '#30270f';
      ctx.fillText(o.type === 'snack' ? '🥪' : weather.kind === 'rain' ? '☂️' : '🧢', cx, o.bottom - 13);
    }
  }
  function drawPlayer() {
    if (player.safe > 0 && Math.floor(player.safe * 12) % 2) return;   // 막아 준 뒤 깜빡임
    const x = player.x, y = player.y, air = y < GROUND, cx = x + player.w / 2;
    const swing = air || phase !== 'run' ? 6 : Math.sin(distance / 13) * 9;
    ellipse(cx, GROUND + 6, 17, 4, 'rgba(0,0,0,.16)');
    ctx.save();
    if (player.tilt) {   // 부딪혀 넘어지는 중
      ctx.translate(cx, y - 8);
      ctx.rotate(player.tilt);
      ctx.translate(-cx, -(y - 8));
    }
    ctx.lineCap = 'round';
    ctx.lineWidth = 6;
    ctx.strokeStyle = '#3c4a63';
    ctx.beginPath();
    ctx.moveTo(cx - 2, y - 17);
    ctx.lineTo(cx - 2 + swing, y - 3);
    ctx.moveTo(cx + 2, y - 17);
    ctx.lineTo(cx + 2 - swing, y - 3);
    ctx.stroke();
    box(cx - 17, y - 36, 12, 20, 5, '#e4a72e');           // 배낭
    box(cx - 9, y - 38, 19, 24, 8, '#5aa08a');            // 몸
    ellipse(cx + 2, y - 45, 10, 10, '#f3cfae');           // 얼굴
    ctx.fillStyle = '#4a3626';                            // 머리
    ctx.beginPath();
    ctx.arc(cx + 1, y - 47, 10, Math.PI * 0.95, Math.PI * 1.95);
    ctx.fill();
    ellipse(cx + 6, y - 45, 1.4, 1.8, '#30270f');
    if (player.shield) {
      ctx.strokeStyle = 'rgba(242,201,76,.95)';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.ellipse(cx, y - 27, 30, 36, 0, 0, Math.PI * 2);
      ctx.stroke();
    }
    ctx.restore();
  }
  function drawFall() {
    if (weather.kind === 'rain') {
      ctx.strokeStyle = 'rgba(70,110,145,.45)';
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      for (let i = 0; i < (calm ? 24 : 60); i++) {
        const x = (i * 97 + (calm ? 0 : W * 4 - (time * 120) % (W * 4))) % W, y = (i * 61 + (calm ? 0 : time * 620)) % H;
        ctx.moveTo(x, y);
        ctx.lineTo(x - 4, y + 14);
      }
      ctx.stroke();
    } else if (weather.kind === 'snow') {
      for (let i = 0; i < (calm ? 20 : 50); i++) {
        ellipse((i * 89 + (calm ? 0 : Math.sin(time + i) * 18) + W) % W, (i * 47 + (calm ? 0 : time * 70)) % H, 2.4, 2.4, 'rgba(255,255,255,.95)');
      }
    }
  }
  function draw() {
    const dpr = Math.min(2, window.devicePixelRatio || 1), vw = viewW(), cssW = canvas.clientWidth || vw;
    const pw = Math.round(cssW * dpr), ph = Math.round(cssW * dpr * H / vw);
    if (canvas.width !== pw || canvas.height !== ph) {
      canvas.width = pw;
      canvas.height = ph;
    }
    ctx.setTransform(pw / vw, 0, 0, pw / vw, 0, 0);
    background();
    objects.forEach(o => { if (!o.done || !o.item) drawObject(o); });
    drawPlayer();
    drawFall();
    ctx.textAlign = 'left';
    ctx.textBaseline = 'alphabetic';
    ctx.font = '700 15px sans-serif';
    pops.forEach(p => {
      ctx.globalAlpha = 1 - p.t / 0.9;
      ctx.fillStyle = weather.night ? '#fff3c4' : '#7a4d00';
      ctx.fillText(p.text, p.x, p.y - p.t * 34);
    });
    ctx.globalAlpha = 1;
  }

  /* ----- 조작 ----- */
  startBtn.addEventListener('click', start);
  pauseBtn.addEventListener('click', pause);
  canvas.addEventListener('pointerdown', e => {
    e.preventDefault();
    jump();
  });
  document.addEventListener('keydown', e => {
    if (e.altKey || e.ctrlKey || e.metaKey) return;
    if ((phase === 'fall' || (phase === 'over' && (startBtn.disabled || e.repeat))) && (e.code === 'Space' || e.code === 'ArrowUp' || e.code === 'Enter')) {
      e.preventDefault();   // 정신없이 누르던 키
    } else if (phase === 'run' && (e.code === 'Space' || e.code === 'ArrowUp')) {
      if (e.target.closest('a, button, input, summary')) return;   // 다른 버튼을 쓰는 중이면 그 동작을 한다
      e.preventDefault();   // 화면이 내려가지 않게
      if (!e.repeat) jump();
    } else if (e.code === 'KeyP' || e.code === 'Escape') {
      if (phase === 'run') pause();
      else if (phase === 'pause' && e.code === 'KeyP') start();
    }
  });
  document.addEventListener('visibilitychange', () => { if (document.hidden) pause(); });
  window.addEventListener('blur', pause);
  window.addEventListener('resize', () => { if (phase !== 'run' && phase !== 'fall') draw(); });

  hud();
  applyWeather(null);
  $('playWeather').textContent = '지금 날씨를 가져오고 있어요…';
  loadWeather();
})();
