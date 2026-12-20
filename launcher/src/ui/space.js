'use strict';
/* Banane Client Launcher – schwebende Bananen, Herzchen und Funkeln im Hintergrund.
   Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. */
(function () {
  const canvas = document.getElementById('space');
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  let items = [];
  let pops = [];
  let w = 0;
  let h = 0;
  let last = performance.now();

  const KINDS = ['banana', 'banana', 'heart', 'spark', 'spark'];

  function spawn(anywhere) {
    const kind = KINDS[Math.floor(Math.random() * KINDS.length)];
    return {
      kind,
      x: Math.random() * w,
      y: anywhere ? Math.random() * h : h + 30,
      size: kind === 'banana' ? 14 + Math.random() * 12 : 6 + Math.random() * 6,
      speed: 8 + Math.random() * 14,
      sway: 10 + Math.random() * 20,
      phase: Math.random() * Math.PI * 2,
      rot: (Math.random() - 0.5) * 0.8,
      spin: (Math.random() - 0.5) * 0.3,
      alpha: 0.18 + Math.random() * 0.2,
    };
  }

  function resize() {
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    w = window.innerWidth;
    h = window.innerHeight;
    canvas.width = Math.round(w * dpr);
    canvas.height = Math.round(h * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    const count = Math.max(10, Math.round((w * h) / 52000));
    items = Array.from({ length: count }, () => spawn(true));
    if (reduce) draw(0, 0);
  }

  function banana(s) {
    ctx.beginPath();
    ctx.moveTo(s * 0.55, -s * 0.9);
    ctx.bezierCurveTo(s * 1.15, -s * 0.2, s * 0.85, s * 0.85, -s * 0.2, s * 1.0);
    ctx.bezierCurveTo(-s * 0.6, s * 1.05, -s * 0.95, s * 0.9, -s * 1.0, s * 0.78);
    ctx.bezierCurveTo(-s * 0.3, s * 0.7, s * 0.4, s * 0.3, s * 0.3, -s * 0.75);
    ctx.closePath();
    ctx.fillStyle = '#ffd93b';
    ctx.fill();
    ctx.lineWidth = Math.max(1.5, s * 0.14);
    ctx.strokeStyle = '#7a5230';
    ctx.stroke();
    ctx.fillStyle = '#7a5230';
    ctx.beginPath();
    ctx.arc(s * 0.44, -s * 0.88, s * 0.14, 0, Math.PI * 2);
    ctx.fill();
  }

  function heart(s) {
    ctx.beginPath();
    ctx.moveTo(0, s * 0.9);
    ctx.bezierCurveTo(-s * 1.4, -s * 0.1, -s * 0.7, -s * 1.2, 0, -s * 0.4);
    ctx.bezierCurveTo(s * 0.7, -s * 1.2, s * 1.4, -s * 0.1, 0, s * 0.9);
    ctx.fillStyle = '#ff8fab';
    ctx.fill();
  }

  function spark(s, color) {
    ctx.beginPath();
    for (let i = 0; i < 4; i++) {
      const a = (i * Math.PI) / 2;
      ctx.lineTo(Math.cos(a) * s, Math.sin(a) * s);
      ctx.lineTo(Math.cos(a + Math.PI / 4) * s * 0.32, Math.sin(a + Math.PI / 4) * s * 0.32);
    }
    ctx.closePath();
    ctx.fillStyle = color || '#f5b82e';
    ctx.fill();
  }

  /** Kleiner Funkel-Effekt beim Seitenwechsel (früher "Warp"). */
  window.warp = () => {
    if (reduce) return;
    const cx = 224 + (w - 224) * 0.5;
    const cy = h * 0.32;
    for (let i = 0; i < 14; i++) {
      const a = Math.random() * Math.PI * 2;
      const v = 120 + Math.random() * 160;
      pops.push({ x: cx, y: cy, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 60, life: 0, size: 4 + Math.random() * 5, color: Math.random() < 0.5 ? '#ffd93b' : '#ff8fab' });
    }
  };

  function draw(t, dt) {
    ctx.clearRect(0, 0, w, h);
    for (let i = 0; i < items.length; i++) {
      const s = items[i];
      s.y -= s.speed * dt;
      s.rot += s.spin * dt;
      if (s.y < -40) items[i] = spawn(false);
      const x = s.x + Math.sin(t * 0.0006 + s.phase) * s.sway;
      ctx.save();
      ctx.globalAlpha = s.alpha;
      ctx.translate(x, s.y);
      ctx.rotate(s.rot + Math.sin(t * 0.001 + s.phase) * 0.2);
      if (s.kind === 'banana') banana(s.size);
      else if (s.kind === 'heart') heart(s.size);
      else spark(s.size * (0.75 + 0.25 * Math.sin(t * 0.003 + s.phase)));
      ctx.restore();
    }
    pops = pops.filter((p) => p.life < 0.8);
    for (const p of pops) {
      p.life += dt;
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.vy += 260 * dt;
      ctx.save();
      ctx.globalAlpha = Math.max(0, 1 - p.life / 0.8) * 0.9;
      ctx.translate(p.x, p.y);
      ctx.rotate(p.life * 6);
      spark(p.size, p.color);
      ctx.restore();
    }
  }

  function frame(t) {
    const dt = Math.min(0.05, (t - last) / 1000);
    last = t;
    if (!document.hidden) draw(t, dt);
    requestAnimationFrame(frame);
  }

  window.addEventListener('resize', resize);
  resize();
  if (!reduce) requestAnimationFrame(frame);
})();
