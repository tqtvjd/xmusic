// 四种音符共享 24 × 24 画布，避免不同系统的字体差异。
const shapes = [
  'M15 2h2v14a5 4 -20 1 1 -2 -3z',
  'M12 2h2c1 5 9 4 6 13-1-5-4-5-6-6v8a5 4 -20 1 1 -2 -3z',
  'M7 6l15-4v14a4 3.5 -20 1 1 -2-3V7L9 10v9a4 3.5 -20 1 1 -2-3z',
  'M7 6l15-4v14a4 3.5 -20 1 1 -2-3v-3L9 13v6a4 3.5 -20 1 1 -2-3z M9 8v2l11-3V5z',
];
const random = (low, high) => low + Math.random() * (high - low);

export function initMiniNotes(enabled) {
  const button = document.getElementById('toggle-mini-notes');
  const layer = document.getElementById('mini-notes');
  const phone = document.getElementById('phone');
  const full = document.getElementById('full-player');
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  let timer;
  let last = 0;

  function emit() {
    if (layer.childElementCount < 3) {
      last = (last + Math.floor(random(1, shapes.length))) % shapes.length;
      const size = random(12, 17);
      const note = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      note.setAttribute('viewBox', '0 0 24 24');
      note.setAttribute('width', size);
      note.setAttribute('height', size);
      const path = document.createElementNS(note.namespaceURI, 'path');
      path.setAttribute('d', shapes[last]);
      note.append(path);
      layer.append(note);

      const x = random(-9, 9) - size / 2;
      const drift = random(-22, 24);
      const bend = drift > 0 ? -10 : 10;
      const height = random(52, 80);
      const pose = (dx, rise, tilt, scale, opacity) => ({
        transform: `translate(${x + dx}px, ${-height * rise}px) rotate(${tilt}deg) scale(${scale})`,
        opacity,
      });
      const flight = note.animate([
        pose(0, 0, -12, .45, 0),
        pose(bend, .32, 8, 1, .7),
        pose(drift / 2, .7, -8, .96, .55),
        pose(drift, 1, drift, .7, 0),
      ], { duration:random(2300, 3000), easing:'ease-out' });
      flight.onfinish = () => note.remove();
    }
    timer = setTimeout(emit, random(1200, 2100));
  }

  function sync() {
    button.setAttribute('aria-checked', String(enabled));
    const visible = enabled && !document.hidden && !reduced.matches &&
      phone.matches('.mini-visible:not(.dock-split):not(.player-transferring)') &&
      !full.classList.contains('active');
    if (!visible) layer.replaceChildren();
    // 暂停只取消后续发射，让在途音符自然消失。
    if (!visible || !phone.classList.contains('is-playing')) {
      clearTimeout(timer);
      timer = undefined;
    } else if (timer === undefined) emit();
  }
  button.addEventListener('click', () => {
    enabled = !enabled;
    sync();
  });
  const observer = new MutationObserver(sync);
  for (const target of [phone, full]) observer.observe(target, { attributeFilter:['class'] });
  document.addEventListener('visibilitychange', sync);
  reduced.addEventListener('change', sync);
  sync();
}
