import './player-surface.css';

const phone = document.getElementById('phone');
const player = document.getElementById('full-player');
const dock = phone.querySelector('.bottom-dock');
const capsule = dock.querySelector('.mini-player-wrap');
const panel = document.getElementById('dock-panel');
const status = phone.querySelector('.status-bar');
let origin;
let moving = false;

// 只在布局测量阶段读取几何位置。进出、手势取消和半途反向使用同一组边界。
export function measureSurface(mode) {
  const frame = player.getBoundingClientRect();
  const source = (mode === 'expanded' ? panel : capsule).getBoundingClientRect();
  origin = {
    top:source.top - frame.top, right:frame.right - source.right,
    bottom:frame.bottom - source.bottom, left:source.left - frame.left,
    radius:mode === 'expanded' ? 24 : source.height / 2
  };
}

function ramp(start, end, value) {
  const t = Math.max(0, Math.min(1, (value - start) / (end - start)));
  return t * t * (3 - 2 * t);
}

export function drawSurface(mode, expansion, active) {
  if (moving !== active) {
    moving = active;
    phone.classList.toggle('surface-moving', moving);
  }
  if (!active || !origin) return;
  const t = Math.max(0, Math.min(1, expansion));
  // 上边缘追随唱片，底边先承接播放键。右下角的精简胶囊向左多留一段展开时间。
  const top = origin.top * Math.pow(Math.max(0, 1 - t / .78), 1.45);
  const sides = 1 - ramp(0, mode === 'collapsed' ? .52 : .38, t);
  const bottom = origin.bottom * (1 - ramp(0, mode === 'expanded' ? .18 : .26, t));
  const radius = origin.radius * (1 - ramp(.12, .62, t));
  const left = origin.left * sides, right = origin.right * sides;
  player.style.setProperty('--surface-window',
    `inset(${top}px ${right}px ${bottom}px ${left}px round ${radius}px)`);
  // 渐变以可见胶囊为坐标系，避免起拖时直接截取全屏右下角的一小片颜色。
  player.style.setProperty('--surface-origin', `${left}px ${top}px`);
  player.style.setProperty('--surface-size', `calc(100% - ${left + right}px) calc(100% - ${top + bottom}px)`);
  player.style.setProperty('--surface-gain', ramp(0, .08, t));
  player.style.setProperty('--surface-depth', ramp(.12, .86, t));
  player.style.setProperty('--surface-shade', .42 * ramp(0, .4, t));
  player.style.setProperty('--surface-wave', ramp(.56, .94, t));
  dock.style.setProperty('--surface-nav', 1 - ramp(0, .19, t));
  dock.style.setProperty('--surface-shell', 1 - ramp(.04, .21, t));
  status.style.setProperty('--surface-header', 1 - ramp(.53, .72, t));
}
