import market from '../../styles/spring/market.svg?raw';
import { drawFirework } from '../../components/Fireworks.js';
import './market.css';

const screen = document.getElementById('screen-playlist');
const phone = document.getElementById('phone');
const motion = matchMedia('(prefers-reduced-motion: reduce)');
let layer, frame, last = 0, elapsed = 0, nextLaunch = 0, shells = [];
const size = new ResizeObserver(() => {
  if (!layer) return;
  const ratio = Math.min(devicePixelRatio, 2);
  layer.width = Math.round(layer.clientWidth * ratio);
  layer.height = Math.round(layer.clientHeight * ratio);
});

function paint(now) {
  frame = requestAnimationFrame(paint);
  if (now - last < 32 || !layer.width || !layer.height) return;
  elapsed += Math.min(60, now - last) / 1000;
  last = now;
  const ctx = layer.getContext('2d');
  ctx.setTransform(layer.width / 412, 0, 0, layer.height / 181, 0, 0);
  ctx.clearRect(0,0,412,181);
  if (elapsed >= nextLaunch) {
    const left = Math.random() < .5;
    shells.push({ x:(left ? 25 : 287) + Math.random() * 99, y:27 + Math.random() * 37,
      r:31 + Math.random() * 34, born:elapsed, seed:Math.random() * 6 });
    nextLaunch = elapsed + 2.4 + Math.random() * 2.6;
  }
  shells = shells.filter(s => elapsed - s.born < 2.25);
  for (const s of shells) drawFirework(ctx,s.x,s.y,s.r,(elapsed - s.born) / 2.25,s.seed);
  // 沿五线谱的三次贝塞尔曲线点亮金色流光。
  for (let i = 0; i < 3; i++) {
    const t = (elapsed / 8 + i / 3) % 1, u = 1 - t;
    const x = -12*u**3 + 297*u*u*t + 690*u*t*t + 434*t**3;
    const y = 36 + (52*u**3 + 507*u*u*t - 12*u*t*t + 68*t**3 + i*8) * 145/140;
    const glow = ctx.createRadialGradient(x,y,0,x,y,7);
    glow.addColorStop(0,'#ffefae'); glow.addColorStop(.25,'#ffbe4dcc'); glow.addColorStop(1,'#ff963000');
    ctx.fillStyle = glow; ctx.fillRect(x-7,y-7,14,14);
  }
}

// 复用首页图层。皮肤退出或页面重新渲染时断开旧画布。
export function syncMarket() {
  const scene = screen.querySelector('.home-scene');
  const shared = phone.sceneLayers?.discover?.every(l => !l.asset || phone.sceneImages?.[l.asset]);
  const enabled = !shared && phone.dataset.homeScene === 'spring' && scene;
  if (layer && (!enabled || !scene.contains(layer))) {
    size.disconnect();
    layer.closest('.home-scene')?.querySelector('.scene-distance').replaceChildren();
    layer.remove();
    layer = null;
  }
  if (enabled && !layer) {
    const distance = scene.querySelector('.scene-distance');
    distance.innerHTML = market;
    distance.querySelectorAll('use[href="#lantern"]').forEach((node,i) => {
      node.style.setProperty('--period', (3.1 + i % 4 * .48) + 's');
      node.style.setProperty('--delay', -i * .83 + 's');
    });
    layer = document.createElement('canvas');
    scene.querySelector('.scene-right').append(layer);
    size.observe(layer);
  }
  const active = layer && !document.hidden && !motion.matches && screen.classList.contains('active') &&
    !phone.matches('.surface-moving,.player-transferring,:has(.overlay-screen.active,.full-player.active,.first-launch.active)');
  scene?.classList.toggle('market-running', Boolean(active));
  if (active && !frame) frame = requestAnimationFrame(paint);
  if (!active && frame) {
    cancelAnimationFrame(frame);
    frame = 0;
    if (layer) layer.getContext('2d').clearRect(0,0,412,181);
  }
}

const observer = new MutationObserver(syncMarket);
observer.observe(phone,{attributes:true,attributeFilter:['data-home-scene','class']});
for (const item of [screen,...phone.querySelectorAll('.overlay-screen,.full-player,.first-launch')]) {
  observer.observe(item,{attributes:true,attributeFilter:['class']});
}
document.addEventListener('visibilitychange',syncMarket);
motion.addEventListener('change',syncMarket);
