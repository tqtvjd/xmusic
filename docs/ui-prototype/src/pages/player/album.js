import { getPlayerPalette } from '../../skins/skin-manager.js';
import { sampleCover, derivePalette, desktopLyricAccent } from './palette.js';

const phone = document.getElementById('phone');
const samples = new Map();
let pending, lastSample;

// 仅采样业务封面。占位图、皮肤素材不参与取色，也不从皮肤读取图片地址。
async function readCover(src) {
  if (!src) return null;
  if (samples.has(src)) return samples.get(src);
  const image = new Image();
  image.src = src;
  await image.decode();
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 32;
  const ctx = canvas.getContext('2d');
  // 保留真实像素，避免把烟花与夜空、纸面与山色缩成一片灰棕。
  ctx.imageSmoothingEnabled = false;
  const side = Math.min(image.naturalWidth, image.naturalHeight);
  ctx.drawImage(image, (image.naturalWidth - side) / 2, (image.naturalHeight - side) / 2,
    side, side, 0, 0, 32, 32);
  const sample = sampleCover(ctx.getImageData(0, 0, 32, 32).data);
  if (samples.size >= 48) samples.delete(samples.keys().next().value);
  samples.set(src, sample);
  return sample;
}

function paintColors() {
  const colors = derivePalette(lastSample, getPlayerPalette());
  for (const [key, value] of Object.entries(colors)) {
    phone.style.setProperty('--music-' + (key === 'miniEnd' ? 'mini-end' : key), value);
  }
  document.dispatchEvent(new CustomEvent('coveraccentchange', {
    detail: { accent: desktopLyricAccent(lastSample) }
  }));
}
document.addEventListener('skinpaint', paintColors);

// 等新图解码再同步换图换色。只动封面内部的透明度，保留唱片角度与共享转场。
export async function paintAlbum(cover, track, placeholder) {
  if (pending?.id === track.id && pending.src === track.coverSrc) return;
  const request = { id:track.id, src:track.coverSrc };
  pending = request;
  const sample = await readCover(track.coverSrc).catch(() => null);
  if (pending !== request) return;
  const previous = cover.style.background;
  const art = sample && track.demoCover;
  cover.style.background = art || placeholder;
  cover.firstElementChild.style.display = art ? 'none' : '';
  cover.querySelector('.album-outgoing')?.remove();
  if (previous && previous !== cover.style.background && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
    const old = document.createElement('span');
    old.className = 'album-outgoing';
    Object.assign(old.style, { position:'absolute', inset:'0', borderRadius:'inherit', background:previous });
    cover.append(old);
    old.animate([{ opacity:1 }, { opacity:0 }], { duration:310, easing:'ease-out', fill:'forwards' })
      .onfinish = () => old.remove();
  }
  lastSample = sample;
  paintColors();
}
