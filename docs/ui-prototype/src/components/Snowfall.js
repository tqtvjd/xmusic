import './snowfall.css';

// 固定相位和速度，页面重绘时不会随机改变疏密。近景雪花与远景雪点交错下落。
const particles = Array.from({ length: 24 }, (_, i) => {
  const flake = i % 4 === 0;
  const size = flake ? 9 + (i % 5) : 2 + (i % 3) * .6;
  const duration = (flake ? 8 : 11) + (i * 7 % 13) / 3;
  const phase = (i * 17 + 5) % 24 / 24;
  const direction = i % 8 < 4 ? 1 : -1;
  return `<i class="${flake ? 'snow-flake' : 'snow-dot'}" style="
    left:${(i + .5) * 100 / 24}%; width:${size}px;
    opacity:${(flake ? .7 : .36) + (i % 5) * .06};
    --fall:${duration}s; --delay:${-phase * duration}s;
    --drift:${direction * (5 + i % 7)}px;
    --turn:${flake ? direction * (60 + i % 21) : 0}deg"></i>`;
}).join('');

export const snowfall = `<span class="snowfall" aria-hidden="true">${particles}</span>`;
