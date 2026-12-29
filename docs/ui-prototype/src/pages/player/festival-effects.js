// H5 使用模拟节拍，不读取音频。画布直径 326，唱片外环直径 272，二者一起缩放。
export function drawPulse(ctx, w, t, gain) {
  ctx.save();
  ctx.translate(w/2,w/2);
  ctx.scale(w/326,w/326);
  ctx.lineCap = 'round';
  const beat = Math.pow(.5 + .5 * Math.cos(t * 8), 4);
  ctx.strokeStyle = '#ffe2a2';
  ctx.globalAlpha = .58 * gain;
  ctx.lineWidth = .8;
  ctx.beginPath();
  ctx.arc(0,0,140,0,Math.PI * 2);
  ctx.stroke();
  for (let i=0; i<144; i++) {
    const a = Math.PI * i / 72;
    const x = Math.cos(a), y = Math.sin(a);
    const envelope = (.5 + .5 * Math.cos(5*a - 2*t)) ** 2;
    const energy = (.55 + .25 * Math.sin(i*2.7 + 7*t) + .2 * Math.sin(17*a - t*4));
    // 上下两侧给工具栏和曲名留出空间，横向保留完整起伏。
    const room = 1 - .9 * y ** 8;
    const r = 144 + (8 + 7*beat) * envelope * energy * room;
    ctx.globalAlpha = gain * (.33 + .6*energy);
    ctx.lineWidth = 1.45;
    ctx.beginPath();
    ctx.moveTo(x*142,y*142);
    ctx.lineTo(x*r,y*r);
    ctx.stroke();
  }
  for (let i=0; i<15; i++) {
    const a = i*2.4 + t*(.14 + .04*(i%4));
    const u = (i*.618 + t*.28) % 1;
    ctx.globalAlpha = gain * Math.sin(u*Math.PI);
    ctx.fillStyle = '#fff2ad';
    ctx.beginPath();
    const radius = 142 + 18*u*(1 - .9 * Math.sin(a) ** 8);
    ctx.arc(Math.cos(a)*radius,Math.sin(a)*radius,i%3 ? 1 : 1.65,0,Math.PI*2);
    ctx.fill();
  }
  ctx.restore();
}

export function drawLanternLight(ctx, w, h, t, gain) {
  ctx.save();
  ctx.globalCompositeOperation = 'lighter';
  for (let i=0; i<3; i++) {
    const x = w * (.5 + .51 * Math.sin(t*.28 + i*2.1));
    const y = h * (.32 + .19 * Math.cos(t*.35 + i*3.7));
    const r = w * (.61 + .08 * Math.sin(t*.73+i));
    const glow = ctx.createRadialGradient(x,y,0,x,y,r);
    glow.addColorStop(0, i===1 ? '#ff4068' : '#ffa535');
    glow.addColorStop(1,'#ff481000');
    ctx.fillStyle = glow;
    ctx.globalAlpha = gain * (.21 + .055*Math.sin(t*1.4+i));
    ctx.fillRect(x-r,y-r,r*2,r*2);
  }
  for (let i=0; i<36; i++) {
    const u = (i*.618 + t*(.024 + i%3*.012)) % 1;
    const x = w*((i*.387)%1) + 12*Math.sin(t*.6 + i);
    const y = h*(.64 - u*.58);
    const r = i%7 ? .7 + i%3*.45 : 3.8;
    ctx.fillStyle = '#ffd78a';
    ctx.globalAlpha = gain * Math.sin(Math.PI*u) * (r>2 ? .22 : .78);
    ctx.beginPath(); ctx.arc(x,y,r,0,2*Math.PI); ctx.fill();
  }
  ctx.restore();
}
