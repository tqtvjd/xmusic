import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { THEME_PRESETS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

function renderDisplayOverlay() {
  const el = document.getElementById('overlay-display');
  const scrollTop = el.querySelector(':scope.active > .overlay-scroll')?.scrollTop ?? 0;
  el.classList.toggle('active', state.showDisplayOverlay);
  if (!state.showDisplayOverlay) return;

  const locked = state.skinId !== 'default';
  const previewGrid = (cols) => {
    const count = cols * 2;
    return `<div class="mini-grid-preview" style="grid-template-columns:repeat(${cols},1fr);">${Array.from({length:count}).map(()=>'<div class="mini-grid-cell"></div>').join('')}</div>`;
  };

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeDisplayOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin-top:4px;">显示设置</h2>
      <p style="font-size:13px;color:var(--color-on-surface-variant);margin:4px 0 16px;">自定义首页歌单排版密度、导航栏形态与主题色彩偏好</p>

      <div class="display-card">
        <div style="font-size:15px;font-weight:700;">首页歌单卡片列数</div>
        <div style="font-size:12px;color:var(--color-on-surface-variant);margin-top:2px;">根据屏幕尺寸与信息密度选择每行展示数量</div>
        <div class="col-selector">
          ${[2, 3, 4].map(c => `
            <button class="col-option ${state.playlistCols === c ? 'selected' : ''}" onclick="setPlaylistCols(${c})">
              ${previewGrid(c)}
              <span>${c} 列${c === 2 ? '<span class="recommend"> (推荐)</span>' : ''}</span>
            </button>
          `).join('')}
        </div>
      </div>

      <div class="display-card display-switches">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
          <div>
            <div class="switch-name">精简导航栏</div>
            <div class="switch-help">导航与播放器并排，点唱片展开控制</div>
          </div>
          <button class="m3-switch ${state.compactNav ? 'on' : ''}" role="switch" aria-label="精简导航栏" aria-checked="${state.compactNav}" onclick="toggleCompactNav()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
          <div>
            <div class="switch-name">显示平台原名称</div>
            <div class="switch-help">关闭时使用小云、小企等别名</div>
          </div>
          <button class="m3-switch ${state.showOriginalPlatformName ? 'on' : ''}" role="switch" aria-label="显示平台原名称" aria-checked="${state.showOriginalPlatformName}" onclick="toggleOriginalPlatformName()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
          <div>
            <div class="switch-name">显示歌曲评论入口</div>
            <div class="switch-help">在全屏播放页工具栏显示公开评论入口</div>
          </div>
          <button class="m3-switch ${state.showCommentEntry ? 'on' : ''}" role="switch" aria-label="显示歌曲评论入口" aria-checked="${state.showCommentEntry}" onclick="toggleCommentEntry()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
      </div>

      <div class="display-card">
        <div style="font-size:15px;font-weight:700;">外观模式</div>
        <div style="font-size:12px;color:var(--color-on-surface-variant);margin-top:2px;">支持跟随系统、浅色、深色以及适合 OLED 屏的纯黑模式</div>
        <div class="appearance-grid">
          ${[
            { k: 'system', label: '跟随系统', bg: 'linear-gradient(135deg,#F1F2F6 50%,#111215 50%)' },
            { k: 'light', label: '浅色', bg: '#F1F2F6' },
            { k: 'dark', label: '深色', bg: '#1A1B20' },
            { k: 'amoled', label: '纯黑', bg: '#000000' }
          ].map(m => `
            <button class="appearance-option ${state.appearanceMode === m.k ? 'selected' : ''}" onclick="setAppearanceMode('${m.k}')">
              <span class="appearance-swatch" style="background:${m.bg};"></span>
              <span>${m.label}</span>
            </button>
          `).join('')}
        </div>
      </div>

      <div class="display-card">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
          <div>
            <div style="font-size:15px;font-weight:700;">系统动态取色 (Material You)</div>
            <div style="font-size:12px;color:var(--color-on-surface-variant);margin-top:3px;line-height:1.45;">${locked ? '当前由主题皮肤管理，恢复默认后沿用原设置' : 'Android 12+ 自动跟随壁纸取色，低版本自动回退为下方主题色'}</div>
          </div>
          <button class="m3-switch ${state.dynamicColor ? 'on' : ''}" role="switch" aria-label="系统动态取色" ${locked ? 'disabled' : ''} aria-checked="${state.dynamicColor}" onclick="toggleDynamicColor()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
      </div>

      <div class="display-card">
        <div style="display:flex;align-items:center;justify-content:space-between;">
          <div style="font-size:15px;font-weight:700;">主流主题色</div>
          <span style="font-size:11px;color:var(--color-on-surface-variant);">${locked ? '当前由主题皮肤管理' : state.dynamicColor ? '已由动态取色接管' : '点击立即生效'}</span>
        </div>
        <div class="theme-grid ${locked || state.dynamicColor ? 'dimmed' : ''}">
          ${Object.entries(THEME_PRESETS).map(([k, v]) => `
            <button ${locked ? 'disabled' : ''} class="theme-item ${!state.dynamicColor && state.themePreset === k ? 'selected' : ''}" onclick="setThemePreset('${k}')">
              <span class="theme-circle" style="background:${v.swatch};"></span>
              <span>${v.name}</span>
            </button>
          `).join('')}
        </div>
      </div>
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
  el.querySelector('.overlay-scroll').scrollTop = scrollTop;
}

function openDisplayOverlay() { state.showDisplayOverlay = true; syncChromeVisibility(); renderDisplayOverlay(); }
function closeDisplayOverlay() { state.showDisplayOverlay = false; syncChromeVisibility(); renderDisplayOverlay(); }

registerGlobals({
  renderDisplayOverlay,
  openDisplayOverlay,
  closeDisplayOverlay,
});

export {
  renderDisplayOverlay,
  openDisplayOverlay,
  closeDisplayOverlay,
};
