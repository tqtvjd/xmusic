import './spring-invite.css';
import { entries, getSkinState, missingSkinHint } from '../../skins/skin-manager.js';
import { state } from '../../state/store.js';

const id = 'spring-2027';
const seenKey = 'xmusic.invite.' + id;
const demo = new URLSearchParams(location.search).get('preview') === 'spring-invite';
document.documentElement.classList.toggle('spring-invite-preview', demo);

export function inviteSpring() {
  const entry = entries.find(item => item.id === id);
  const phone = document.getElementById('phone');
  if (entry?.status !== 'available' || Date.parse(entry.releaseAt) > Date.now()) return;
  if (!demo) {
    if (location.search || location.hash || missingSkinHint || state.skinId !== 'default' ||
        getSkinState(id).status !== 'available' || !phone.querySelector('#screen-playlist.active') ||
        phone.querySelector('.overlay.active, .sheet.active, dialog[open]')) return;
    try {
      if (localStorage.getItem(seenKey)) return;
      localStorage.setItem(seenKey, '1');
    } catch { /* 禁用存储时仅在本次启动展示。 */ }
  }

  const layer = document.createElement('div');
  layer.className = 'spring-invite';
  layer.innerHTML = `
    <section role="dialog" aria-modal="true" aria-labelledby="spring-title" aria-describedby="spring-caption">
      <img src="skins/spring-2027/assets/header_home.webp" alt="" width="412" height="240">
      <div class="spring-year">2027 · 丁未羊年</div>
      <h2 id="spring-title">春节限定主题来啦</h2>
      <p id="spring-caption">金羊踏云，换上红金唱片听新歌</p>
      <button class="spring-settings">去设置</button>
      <button class="spring-dismiss">暂不使用</button>
    </section>`;
  const settings = layer.querySelector('.spring-settings');
  const dismiss = layer.querySelector('.spring-dismiss');
  const previous = document.activeElement;
  const siblings = [...phone.children].filter(el => !el.inert);
  siblings.forEach(el => el.inert = true);
  phone.append(layer);
  settings.focus({ preventScroll: true });

  function close() {
    layer.remove();
    siblings.forEach(el => el.inert = false);
    previous?.focus({ preventScroll: true });
  }
  settings.onclick = () => {
    close();
    globalThis.openSettingsOverlay();
    globalThis.openSkinOverlay();
  };
  dismiss.onclick = close;
  layer.onclick = event => { if (event.target === layer) close(); };
  layer.onkeydown = event => {
    if (event.key === 'Escape') close();
    if (event.key === 'Tab') {
      event.preventDefault();
      (event.target === settings ? dismiss : settings).focus();
    }
  };
}
