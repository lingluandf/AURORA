(() => {
  const canvas = document.getElementById("page-water");
  if (!canvas) return;

  const context = canvas.getContext("2d", { alpha: false });
  if (!context) return;

  const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
  const cellBudget = 220;
  const frameInterval = 1000 / 40;
  let width = 0;
  let height = 0;
  let surface;
  let previous;
  let paper;
  let image;
  let frame = 0;
  let lastFrame = 0;
  let settleAt = 0;
  let lastTouch = null;

  function resize() {
    cancelAnimationFrame(frame);
    frame = 0;
    lastFrame = 0;
    lastTouch = null;
    const rect = canvas.getBoundingClientRect();
    const scale = cellBudget / Math.max(rect.width, rect.height, 1);
    canvas.width = width = Math.max(8, Math.round(rect.width * scale));
    canvas.height = height = Math.max(8, Math.round(rect.height * scale));
    surface = new Float32Array(width * height);
    previous = new Float32Array(width * height);
    image = context.createImageData(width, height);
    paper = new Uint8ClampedArray(image.data.length);

    for (let y = 0; y < height; y++) {
      for (let x = 0; x < width; x++) {
        const u = x / width;
        const v = y / height;
        const fold = Math.sin(9 * u + 5 * v + 1.2 * Math.sin(5 * v - 2 * u));
        const sheen = Math.pow(Math.max(0, fold), 8);
        const blue = Math.exp(-4 * ((u - 0.9) ** 2 + (v - 0.22) ** 2));
        const rose = Math.exp(-6 * ((u - 0.06) ** 2 + (v - 0.86) ** 2));
        const offset = (y * width + x) * 4;
        paper[offset] = 247 + 7 * sheen - 19 * blue;
        paper[offset + 1] = 245 + 8 * sheen - 13 * blue - 9 * rose;
        paper[offset + 2] = 244 + 8 * sheen - 7 * blue - 4 * rose;
        paper[offset + 3] = 255;
      }
    }
    draw();
    canvas.classList.add("ready");
  }

  function draw() {
    const pixels = image.data;
    pixels.set(paper);
    for (let y = 1; y < height - 1; y++) {
      for (let x = 1; x < width - 1; x++) {
        const cell = y * width + x;
        const slope = surface[cell - 1] - surface[cell + 1]
          + (surface[cell - width] - surface[cell + width]) * 0.58;
        const shade = Math.max(-42, Math.min(42, slope * 94));
        const offset = cell * 4;
        pixels[offset] += shade;
        pixels[offset + 1] += shade * 0.83;
        pixels[offset + 2] += shade * 0.64;
      }
    }
    context.putImageData(image, 0, 0);
  }

  function stepWater() {
    for (let y = 1; y < height - 1; y++) {
      for (let x = 1; x < width - 1; x++) {
        const cell = y * width + x;
        previous[cell] = ((
          surface[cell - 1] + surface[cell + 1]
          + surface[cell - width] + surface[cell + width]
        ) * 0.5 - previous[cell]) * 0.974;
      }
    }
    [surface, previous] = [previous, surface];
  }

  function tick(now) {
    frame = 0;
    if (document.hidden || reducedMotion.matches || now >= settleAt) {
      surface.fill(0);
      previous.fill(0);
      draw();
      return;
    }
    // A fixed step keeps the ripples at the same speed on 60Hz and 120Hz screens.
    if (now - lastFrame >= frameInterval) {
      stepWater();
      draw();
      lastFrame = now - (now - lastFrame) % frameInterval;
    }
    frame = requestAnimationFrame(tick);
  }

  function disturb(x, y, strength, start = false) {
    if (reducedMotion.matches || document.hidden || !surface) return;
    const now = performance.now();
    if (lastTouch && !start
        && (now - lastTouch.time < 27 || Math.hypot(x - lastTouch.x, y - lastTouch.y) < 8)) {
      return;
    }
    const rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    lastTouch = { x, y, time: now };
    const cx = Math.round((x - rect.left) * width / rect.width);
    const cy = Math.round((y - rect.top) * height / rect.height);
    const radius = 5;
    for (let y = Math.max(1, cy - radius); y <= Math.min(height - 2, cy + radius); y++) {
      for (let x = Math.max(1, cx - radius); x <= Math.min(width - 2, cx + radius); x++) {
        const distance = Math.hypot(x - cx, y - cy) / radius;
        if (distance <= 1) {
          const cell = y * width + x;
          surface[cell] = Math.max(-1.5, surface[cell] - strength * (1 - distance * distance));
        }
      }
    }
    settleAt = now + 1700;
    if (!frame) frame = requestAnimationFrame(tick);
  }

  window.addEventListener("pointermove", event => {
    if (event.isPrimary && event.pointerType !== "touch") disturb(event.clientX, event.clientY, 0.38);
  }, { passive: true });
  window.addEventListener("pointerdown", event => {
    if (event.isPrimary) disturb(event.clientX, event.clientY, 0.65, true);
  }, { passive: true });
  // Native scrolling cancels touch pointer events. Keep the trail using a passive touch listener.
  window.addEventListener("touchmove", event => {
    if (event.touches.length !== 1) return;
    const touch = event.touches[0];
    disturb(touch.clientX, touch.clientY, 0.42);
  }, { passive: true });
  window.addEventListener("resize", resize, { passive: true });
  reducedMotion.addEventListener?.("change", resize);
  resize();
})();
