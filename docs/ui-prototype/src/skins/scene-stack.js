import { drawSpringSky, drawSpringShell } from '../components/SpringFireworks.js';
import { drawFirework } from '../components/Fireworks.js';

// 只给当前可见的场景分配画布。原预设留在下层，任意切图未就绪时仍有静态回退。
const phone = document.getElementById('phone');
const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const screens = {playlist:'discover', leaderboard:'chart', mine:'mine'};
let surface, stack, host, frame, last = 0, elapsed = 0, playback = 0;
const launches = new WeakMap();
const resize = new ResizeObserver(() => refresh());

function motionImage(ctx, layer, point, width, height, bar) {
  const {motion:m, asset, inset=0, anchorX=0, widthRatio=1, maxWidthDp=2048} = layer;
  const w = Math.min(width * widthRatio,maxWidthDp) * (point?.scale ?? 1) *
    (width <= 340 ? layer.narrowScale ?? 1 : 1);
  const h = layer.aspectRatio ? w / layer.aspectRatio : height - bar * inset;
  if (h <= 0 || w <= 0) return;
  const anchor = (point?.xRatio ?? layer.left ?? 0) * width;
  const x = anchor - anchorX * w;
  const y = (point?.yRatio ?? layer.top ?? 0) * height + bar * inset + w * (layer.offsetYWidth ?? 0);
  ctx.save();
  ctx.fillStyle = layer.colors?.[0] ?? '#fff';
  for (const dx of layer.ropes ?? []) ctx.fillRect(anchor + dx - 1,0,2,y);
  ctx.translate(x,y);
  let shift = 0;
  if (m?.clip?.length) {
    ctx.beginPath();
    for (let i=0;i<m.clip.length;i+=2) ctx.lineTo(w*m.clip[i], h*m.clip[i+1]);
    ctx.closePath();
    ctx.clip();
  }
  if (m && !reduced.matches) {
    const period = point?.periodSec ?? m.periodSec;
    const seconds = (m.onlyWhenPlaying ? playback : elapsed) + (m.phaseSec ?? 0) + (point?.phaseSec ?? 0);
    const t = ((seconds % period) + period) % period / period;
    if (m.type === 'burstCycle' && asset === 'sceneBurst' && phone.dataset.homeScene === 'spring') {
      // 排行榜沿用图层原来的左右相位，减少动态效果时仍显示静态素材。
      const cycle = Math.floor(seconds / period);
      const index = Math.abs(cycle * 3 + (anchorX ? 1 : 0));
      ctx.globalAlpha = Math.min(1, ctx.globalAlpha * 1.65);
      drawSpringShell(ctx, w * (anchorX ? .36 : .56), height * .29 - y, w * .30, t * 1.7, index);
      ctx.restore();
      return;
    }
    const ease = .5 - .5 * Math.cos(Math.PI*2*t);
    const px = w * (m.pivotX ?? .5), py = h * (m.pivotY ?? .5);
    ctx.translate(px,py);
    const alpha = (m.minAlpha ?? 1) + (1 - (m.minAlpha ?? 1)) * ease;
    ctx.globalAlpha *= alpha;
    if (m.type === 'spin') ctx.rotate(2*Math.PI*t);
    if (m.type === 'sway') ctx.rotate(((m.minDeg ?? -3)*(1-ease) + (m.maxDeg ?? 3)*ease)*Math.PI/180);
    if (m.type === 'drift') shift = -w*t;
    if (m.type === 'breathe') {
      const scale = (m.minScale ?? 1)*(1-ease) + ease;
      ctx.scale(scale,scale);
      ctx.globalAlpha = alpha;
    }
    if (m.type === 'burstCycle') {
      const frames = [[0,.14,.65],[.14,.6,.89],[.5,.28,1.12],[.72,0,1.14],[.75,0,.4],[1,.14,.65]];
      const index = frames.findIndex(f => f[0] > t);
      const a = frames[index-1], b = frames[index], u = (t-a[0])/(b[0]-a[0]);
      ctx.globalAlpha = a[1]*(1-u)+b[1]*u;
      const scale = a[2]*(1-u)+b[2]*u;
      ctx.scale(scale,scale);
    }
    ctx.translate(-px,-py);
  }
  let budget = 256;
  for (let dy=0;dy<height-y && budget;dy+=h) {
    for (let dx=shift;dx<width-x && budget;dx+=w) {
      ctx.drawImage(phone.sceneImages[asset],dx,dy,w,h);
      budget--;
      if (!layer.tile && m?.type !== 'drift') break;
    }
    if (!layer.tile) break;
  }
  ctx.restore();
}

function effect(ctx, layer, w, h) {
  const {effect:e, colors} = layer;
  const {count=24,periodSec=4,sizeDp:r=2,wind=12,fadeStart=.78,fadeEnd=1} = e;
  if (e.type === 'fireworks') {
    if (phone.dataset.homeScene === 'spring') return drawSpringSky(ctx, w, h, elapsed);
    let shell = launches.get(e);
    if (!shell || elapsed >= shell.next) {
      const box = e.regions?.length ? e.regions : [0,0,1,1];
      const i = 4*Math.floor(Math.random()*box.length/4);
      const sample = k => box[k]+Math.random()*(box[k+2]-box[k]);
      shell = {x:sample(i)*w,y:sample(i+1)*h,r:(31+Math.random()*34)*w/412,
        born:elapsed,seed:Math.random()*6,next:elapsed+periodSec+Math.random()*(e.jitterSec ?? 0)};
      launches.set(e,shell);
    }
    drawFirework(ctx,shell.x,shell.y,shell.r,(elapsed-shell.born)/Math.min(2.25,periodSec),shell.seed,colors);
    return;
  }
  for (let i=0;i<count;i++) {
    const t = (elapsed/periodSec+i/count)%1, u = 1-t;
    const color = colors[i%colors.length];
    let x = (i*.618034%1)*w + wind*Math.sin(elapsed+i), y = h*t;
    ctx.save();
    ctx.fillStyle = color;
    if (e.type === 'bezierGlow') {
      const p=e.curve;
      const at = j => p[j]*u**3+3*p[j+2]*u*u*t+3*p[j+4]*u*t*t+p[j+6]*t**3;
      x = w*at(0);
      y = h*(at(1)+i*.057);
    }
    if (e.type === 'pulseRing') {
      ctx.translate(w/2,h/2);
      ctx.rotate(i*2*Math.PI/count);
      ctx.fillRect(Math.min(w,h)*.4,0,r*(3+2*Math.sin(19*t+i)),1);
    } else if (e.type === 'fallingParticles' && e.shape !== 'stardust') {
      ctx.globalAlpha *= Math.max(0,Math.min(1,(fadeEnd-t)/(fadeEnd-fadeStart)));
      ctx.translate(x,y);
      if (e.shape !== 'rain') ctx.rotate(t*Math.PI*2+i);
      if (e.shape === 'rain') ctx.fillRect(0,0,r/2,5*r);
      else if (e.shape === 'confetti') ctx.fillRect(-r,-r/2,2*r,r);
      else {
        ctx.beginPath();
        ctx.ellipse(0,0,r,r*(e.shape === 'petals' ? .8 : e.shape === 'leaves' ? .5 : 1),0,0,2*Math.PI);
        ctx.fill();
      }
    } else {
      const glow = radius => {
        const g = ctx.createRadialGradient(x,y,0,x,y,radius);
        g.addColorStop(0,color); g.addColorStop(1,color.slice(0,7)+'00');
        ctx.fillStyle = g;
        ctx.fillRect(x-radius,y-radius,2*radius,2*radius);
      };
      if (e.type === 'ambientGlow') {
        y = h*u;
        if (i<3) { ctx.globalAlpha = .18; glow(w*.6); }
        ctx.globalAlpha = Math.sin(Math.PI*t);
      }
      glow(r*3.5);
    }
    ctx.restore();
  }
}

function paint(now) {
  const w = surface.clientWidth, h = surface.clientHeight;
  if (!w || !h) return;
  const delta = last ? Math.min(60,now-last)/1000 : 0;
  elapsed += delta;
  if (phone.classList.contains('is-playing')) playback += delta;
  last = now;
  const ratio = Math.min(devicePixelRatio,2);
  if (surface.width !== Math.round(w*ratio)) surface.width = Math.round(w*ratio);
  if (surface.height !== Math.round(h*ratio)) surface.height = Math.round(h*ratio);
  const ctx = surface.getContext('2d');
  const bar = parseFloat(getComputedStyle(host).getPropertyValue('--scene-inset')) || 0;
  ctx.setTransform(ratio,0,0,ratio,0,0);
  ctx.clearRect(0,0,w,h);
  for (const layer of stack) {
    ctx.save();
    ctx.globalAlpha = layer.opacity ?? 1;
    if (layer.type === 'gradient') {
      const radial = layer.gradient === 'radial';
      if (radial) ctx.scale(1,h/w);
      const x = w*(layer.left ?? 0), y = w*(layer.top ?? 0);
      const g = radial ? ctx.createRadialGradient(x,y,0,x,y,.52*w) :
        layer.gradient === 'horizontal' ? ctx.createLinearGradient(0,0,w,0) :
        ctx.createLinearGradient(0,0,0,layer.aspectRatio ? w/layer.aspectRatio : h);
      layer.colors.forEach((c,i) => g.addColorStop(i/(layer.colors.length-1),c));
      ctx.fillStyle = g;
      ctx.fillRect(0,0,w,radial ? w : h);
    } else if (layer.type === 'effect') {
      if (!reduced.matches) effect(ctx,layer,w,h);
    } else if (layer.type === 'repeater') {
      for (const point of layer.points) motionImage(ctx,layer,point,w,h,bar);
    } else motionImage(ctx,layer,null,w,h,bar);
    ctx.restore();
  }
}

function tick(now) {
  if (now-last >= 32) paint(now);
  frame = requestAnimationFrame(tick);
}

function refresh() {
  cancelAnimationFrame(frame);
  const player = phone.querySelector('.full-player.active');
  const screen = phone.querySelector('.screen.active');
  const key = player ? 'playerBackdrop' : screens[screen?.id.slice(7)];
  const next = player ? player : screen?.querySelector('.home-scene');
  const layers = phone.sceneLayers?.[key];
  const ready = next && layers?.every(l => !l.asset || phone.sceneImages?.[l.asset]);
  if (host !== next || stack !== layers || !ready || !surface?.isConnected) {
    resize.disconnect();
    host?.classList.remove('has-stack');
    surface?.remove();
    host = stack = surface = undefined;
    if (!ready) return;
    host = next;
    stack = layers;
    surface = document.createElement('canvas');
    surface.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;pointer-events:none';
    host.classList.add('has-stack');
    if (player) host.prepend(surface);
    else host.append(surface);
    resize.observe(host);
  }
  last = 0;
  paint(performance.now());
  if (!reduced.matches && !document.hidden && stack.some(l => l.effect || l.motion) &&
      !phone.matches('.surface-moving,.player-transferring,:has(.overlay-screen.active,.first-launch.active)')) {
    frame = requestAnimationFrame(tick);
  }
}

const observer = new MutationObserver(refresh);
for (const node of [phone,...phone.querySelectorAll('.screen,.full-player,.overlay-screen,.first-launch')]) {
  observer.observe(node,{attributes:true,attributeFilter:['class','data-home-scene'],childList:true});
}
document.addEventListener('skinpaint',refresh);
document.addEventListener('visibilitychange',refresh);
reduced.addEventListener('change',refresh);
