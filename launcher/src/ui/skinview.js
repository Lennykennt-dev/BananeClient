'use strict';
/*
 * Banane Client Launcher – zeichnet einen Minecraft-Skin als Figur (Vorder- oder Rückseite).
 * Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
 */
(function () {
  const cache = new Map();

  function load(src) {
    if (!src) return Promise.resolve(null);
    if (cache.has(src)) return cache.get(src);
    const p = new Promise((resolve) => {
      const img = new Image();
      img.onload = () => resolve(img);
      img.onerror = () => resolve(null);
      img.src = src;
    });
    cache.set(src, p);
    if (cache.size > 80) cache.delete(cache.keys().next().value);
    return p;
  }

  // Teile als [Quelle x, y, Breite, Höhe] auf der Skin-Textur. Figur: 16 × 32 Pixel.
  function parts(slim, legacy, back) {
    const a = slim ? 3 : 4;
    const P = {};
    if (!back) {
      P.head = [8, 8, 8, 8]; P.hat = [40, 8, 8, 8];
      P.body = [20, 20, 8, 12]; P.jacket = [20, 36, 8, 12];
      P.rArm = [44, 20, a, 12]; P.rSleeve = [44, 36, a, 12];
      P.lArm = legacy ? null : [36, 52, a, 12]; P.lSleeve = [52, 52, a, 12];
      P.rLeg = [4, 20, 4, 12]; P.rPant = [4, 36, 4, 12];
      P.lLeg = legacy ? null : [20, 52, 4, 12]; P.lPant = [4, 52, 4, 12];
    } else {
      P.head = [24, 8, 8, 8]; P.hat = [56, 8, 8, 8];
      P.body = [32, 20, 8, 12]; P.jacket = [32, 36, 8, 12];
      P.rArm = [44 + a + 4, 20, a, 12]; P.rSleeve = [44 + a + 4, 36, a, 12];
      P.lArm = legacy ? null : [36 + a + 4, 52, a, 12]; P.lSleeve = [52 + a + 4, 52, a, 12];
      P.rLeg = [12, 20, 4, 12]; P.rPant = [12, 36, 4, 12];
      P.lLeg = legacy ? null : [28, 52, 4, 12]; P.lPant = [12, 52, 4, 12];
    }
    return P;
  }

  /**
   * Zeichnet die Figur in das Canvas.
   * opts: { slim, back, cape (Bild-URL des Umhangs) }
   */
  async function draw(canvas, src, opts = {}) {
    const token = (canvas._skinToken = (canvas._skinToken || 0) + 1);
    const [img, capeImg] = await Promise.all([load(src), opts.back && opts.cape ? load(opts.cape) : null]);
    if (token !== canvas._skinToken) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const cw = canvas.clientWidth || canvas.width;
    const ch = canvas.clientHeight || canvas.height;
    canvas.width = Math.round(cw * dpr);
    canvas.height = Math.round(ch * dpr);
    const ctx = canvas.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, cw, ch);
    ctx.imageSmoothingEnabled = false;

    const s = Math.max(1, Math.floor(Math.min(cw / 18, (ch - 8) / 34)));
    const ox = Math.round((cw - 16 * s) / 2);
    const oy = Math.round((ch - 33 * s) / 2);

    // weicher Schatten unter den Füßen
    ctx.fillStyle = 'rgba(91, 58, 30, 0.16)';
    ctx.beginPath();
    ctx.ellipse(cw / 2, oy + 32.4 * s, 7 * s, 1.3 * s, 0, 0, Math.PI * 2);
    ctx.fill();

    if (!img) {
      // Platzhalter-Umriss, solange kein Skin da ist
      ctx.fillStyle = 'rgba(122, 82, 40, 0.09)';
      [[4, 0, 8, 8], [4, 8, 8, 12], [0, 8, 4, 12], [12, 8, 4, 12], [4, 20, 4, 12], [8, 20, 4, 12]]
        .forEach(([x, y, w, h]) => ctx.fillRect(ox + x * s, oy + y * s, w * s, h * s));
      return;
    }
    const legacy = img.naturalHeight === 32;
    const slim = Boolean(opts.slim) && !legacy;
    const back = Boolean(opts.back);
    const a = slim ? 3 : 4;
    const P = parts(slim, legacy, back);

    const blit = (src4, dx, dy, mirror = false, grow = 0) => {
      if (!src4) return;
      const [sx, sy, w, h] = src4;
      const x = ox + dx * s - grow;
      const y = oy + dy * s - grow;
      const W = w * s + grow * 2;
      const H = h * s + grow * 2;
      if (mirror) {
        ctx.save();
        ctx.translate(x + W, y);
        ctx.scale(-1, 1);
        ctx.drawImage(img, sx, sy, w, h, 0, 0, W, H);
        ctx.restore();
      } else {
        ctx.drawImage(img, sx, sy, w, h, x, y, W, H);
      }
    };

    // Vorne: rechter Arm/rechtes Bein des Spielers links im Bild; hinten umgekehrt
    const leftX = 4 - a;
    const rightX = 12;
    const armR = back ? rightX : leftX;
    const armL = back ? leftX : rightX;
    const legR = back ? 8 : 4;
    const legL = back ? 4 : 8;

    blit(P.rLeg, legR, 20);
    blit(P.lLeg || P.rLeg, legL, 20, !P.lLeg);
    blit(P.body, 4, 8);
    blit(P.rArm, armR, 8);
    blit(P.lArm || P.rArm, armL, 8, !P.lArm);
    blit(P.head, 4, 0);
    if (!legacy) {
      const g = Math.max(1, Math.round(s * 0.25));
      blit(P.rPant, legR, 20, false, g);
      blit(P.lPant, legL, 20, false, g);
      blit(P.jacket, 4, 8, false, g);
      blit(P.rSleeve, armR, 8, false, g);
      blit(P.lSleeve, armL, 8, false, g);
    }
    blit(P.hat, 4, 0, false, Math.max(1, Math.round(s * 0.5)));
    if (back && capeImg) {
      // Umhang hängt über dem Rücken
      ctx.drawImage(capeImg, 1, 1, 10, 16, ox + 3 * s, oy + 8 * s, 10 * s, 16 * s);
    }
  }

  /** Vorderseite eines Umhangs (für die Auswahl). */
  async function drawCape(canvas, src) {
    const img = await load(src);
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const cw = canvas.clientWidth || canvas.width;
    const ch = canvas.clientHeight || canvas.height;
    canvas.width = Math.round(cw * dpr);
    canvas.height = Math.round(ch * dpr);
    const ctx = canvas.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.imageSmoothingEnabled = false;
    ctx.clearRect(0, 0, cw, ch);
    if (!img) return;
    const s = Math.max(1, Math.floor(Math.min(cw / 10, ch / 16)));
    ctx.drawImage(img, 1, 1, 10, 16, Math.round((cw - 10 * s) / 2), Math.round((ch - 16 * s) / 2), 10 * s, 16 * s);
  }

  window.SkinView = { draw, drawCape };
}());
