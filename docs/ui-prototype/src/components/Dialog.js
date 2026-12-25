import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { DISCOVER_PLATFORMS, PLATFORM_DISCOVER_CONFIG } from '../state/mock/tracks.js';
import { state } from '../state/store.js';

/**
 * 关闭通用居中弹窗
 */
function closeDialog() {
  document.getElementById('dialog-scrim').classList.remove('active');
  const field = document.querySelector('.import-dialog .search-input');
  if (field) field.value = '';
}

/**
 * 切换音乐平台选择器（委托给 openPlatformSheet）
 */
function togglePlatform(target) {
  openPlatformSheet(target);
}

/**
 * 打开歌单标签筛选抽屉
 */
function openTagSheet() {
  const cfg = PLATFORM_DISCOVER_CONFIG[state.platformPlaylist] || PLATFORM_DISCOVER_CONFIG['网易云音乐'];
  const sheet = document.getElementById('tag-sheet');
  sheet.innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px;">
      <h3 style="margin:0;font-size:17px;">歌单筛选 · ${state.platformPlaylist}</h3>
      ${state.playlistTag !== '默认' ? `<button class="text-action-btn" onclick="selectPlaylistTag('默认')">恢复默认</button>` : ''}
    </div>
    <div class="tag-section-title">热门标签</div>
    <div class="tag-grid">
      ${['默认', ...cfg.hotTags].map(t => `<button class="chip ${state.playlistTag === t ? 'selected' : ''}" onclick="selectPlaylistTag('${t}')">${t}</button>`).join('')}
    </div>
    ${cfg.tagGroups.map(g => `
      <div class="tag-section-title">${g.name}</div>
      <div class="tag-grid">
        ${g.tags.map(t => `<button class="chip ${state.playlistTag === t ? 'selected' : ''}" onclick="selectPlaylistTag('${t}')">${t}</button>`).join('')}
      </div>
    `).join('')}
  `;
  document.getElementById('tag-sheet-scrim').classList.add('active');
}

/**
 * 关闭歌单标签筛选抽屉
 */
function closeTagSheet() {
  document.getElementById('tag-sheet-scrim').classList.remove('active');
}

/**
 * 选择歌单标签并衔接前后工具栏变形动画
 */
function selectPlaylistTag(tag, directClear = false) {
  closeTagSheet();
  if (state.playlistTag === tag) return;
  const bar = document.querySelector('.tag-name-preview .discover-head .filter-toolbar');
  const old = bar?.querySelector('.tag-filter-btn');
  const from = old && {
    width: old.offsetWidth, color: getComputedStyle(old).backgroundColor,
    padding: bar.querySelector('.unified-tab-item') && getComputedStyle(bar.querySelector('.unified-tab-item')).paddingLeft,
    indicatorWidth: bar.querySelector('.unified-tab-item.active')?.offsetWidth,
    indicator: bar.querySelector('.unified-tab-indicator')?.style.transform
  };
  state.playlistTag = tag;
  requestPlaylist();
  // 请求会重建标题栏，仅在用户切换标签时衔接前后两次布局。
  if (!from?.width || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const toolbar = document.querySelector('.discover-head .filter-toolbar');
  const button = toolbar.querySelector('.tag-filter-btn');
  const duration = tag === '默认' ? 180 : 220;
  const delay = directClear ? 0 : 90;
  const motion = { duration, delay, fill: 'backwards', easing: 'cubic-bezier(.4,0,.2,1)' };
  const items = toolbar.querySelectorAll('.unified-tab-item');
  const indicator = toolbar.querySelector('.unified-tab-indicator');
  const width = button.offsetWidth;
  const color = getComputedStyle(button).backgroundColor;
  if (items.length && from.padding) {
    const target = getComputedStyle(items[0]).paddingLeft;
    const endWidth = toolbar.querySelector('.unified-tab-item.active').offsetWidth;
    const end = indicator.style.transform;
    items.forEach(item => item.animate([{ paddingInline: from.padding }, { paddingInline: target }], motion));
    indicator.animate([{ width: from.indicatorWidth + 'px', transform: from.indicator }, { width: endWidth + 'px', transform: end }], motion);
  }
  const morph = button.animate([
    { width: from.width + 'px', backgroundColor: from.color, clipPath: 'inset(0 round 99px)' },
    { width: width + 'px', backgroundColor: color, clipPath: 'inset(0 round 99px)' }
  ], motion);
  // 离场的 × 与新漏斗位置相近，收起途中不响应第二次轻触。
  if (directClear) {
    button.inert = true;
    morph.onfinish = morph.oncancel = () => { button.inert = false; };
  }
  for (const child of button.children) {
    child.animate([{ opacity: 0 }, { opacity: 1 }], { duration: duration - 50, delay: delay + 50, fill: 'backwards' });
  }
  // 旧内容在原位淡出，不参与新按钮的排版和点击。
  old.removeAttribute('onclick');
  old.inert = true;
  old.style.cssText = 'position:absolute;right:0;top:50%;transform:translateY(-50%);background:transparent;pointer-events:none';
  const overlay = document.createElement('div');
  overlay.className = 'filter-toolbar';
  overlay.style.cssText = 'position:absolute;right:var(--space-lg);bottom:6px;margin:0;width:0';
  overlay.append(old);
  toolbar.after(overlay);
  old.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 120, delay, fill: 'both' }).onfinish = () => overlay.remove();
}

/**
 * 发现/排行榜页顶栏音乐平台下拉选择器（对应 Compose XMusicPlatformSelector）
 */
function platformPopupHtml(target, currentName) {
  const isOpen = state.platformPopupTarget === target;
  return `
    <div id="platform-backdrop-${target}" class="search-source-backdrop ${isOpen ? 'open' : ''}" onclick="closePlatformSheet()"></div>
    <div class="platform-popup-wrap">
      <button class="platform-trigger" aria-controls="platform-popup-${target}" aria-expanded="${isOpen}" onclick="openPlatformSheet('${target}')">${getPlatformDisplayName(currentName)}${ICONS.chevronDown}</button>
      <div id="platform-popup-${target}" class="platform-popup-menu ${isOpen ? 'open' : ''}">
        <div class="search-source-header">
          <span>选择音乐平台</span>
          <span>点击切换</span>
        </div>
        <div class="search-source-grid">
          ${DISCOVER_PLATFORMS.map(p => {
            const isSelected = p === currentName;
            return `
              <button class="search-source-option ${isSelected ? 'active' : ''}" onclick="selectDiscoverPlatform('${target}', '${p}')">
                <span>${getPlatformDisplayName(p)}</span>
                ${isSelected ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
              </button>
            `;
          }).join('')}
        </div>
      </div>
    </div>
  `;
}

/**
 * 打开/切换音乐平台下拉弹层
 */
function openPlatformSheet(target) {
  const nextOpen = state.platformPopupTarget === target ? null : target;
  state.platformPopupTarget = nextOpen;
  ['playlist', 'board'].forEach(t => {
    const open = nextOpen === t;
    document.querySelector(`[aria-controls="platform-popup-${t}"]`)?.setAttribute('aria-expanded', String(open));
    document.getElementById(`platform-popup-${t}`)?.classList.toggle('open', open);
    document.getElementById(`platform-backdrop-${t}`)?.classList.toggle('open', open);
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

/**
 * 关闭音乐平台下拉弹层
 */
function closePlatformSheet() {
  state.platformPopupTarget = null;
  ['playlist', 'board'].forEach(t => {
    document.querySelector(`[aria-controls="platform-popup-${t}"]`)?.setAttribute('aria-expanded', 'false');
    document.getElementById(`platform-popup-${t}`)?.classList.remove('open');
    document.getElementById(`platform-backdrop-${t}`)?.classList.remove('open');
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

/**
 * 切换发现页/排行榜页的音乐平台
 */
function selectDiscoverPlatform(target, name) {
  const cfg = PLATFORM_DISCOVER_CONFIG[name] || PLATFORM_DISCOVER_CONFIG['网易云音乐'];
  state.platformPopupTarget = null;
  if (target === 'playlist') {
    state.platformPlaylist = name;
    state.sortPlaylist = cfg.sorts[0].id;
    state.playlistTag = '默认';
    requestPlaylist();
  } else {
    state.platformBoard = name;
    state.selectedBoard = cfg.boards[0].id;
    requestLeaderboard();
  }
}

registerGlobals({
  closeDialog,
  togglePlatform,
  openTagSheet,
  closeTagSheet,
  selectPlaylistTag,
  platformPopupHtml,
  openPlatformSheet,
  closePlatformSheet,
  selectDiscoverPlatform,
});

export {
  closeDialog,
  togglePlatform,
  openTagSheet,
  closeTagSheet,
  selectPlaylistTag,
  platformPopupHtml,
  openPlatformSheet,
  closePlatformSheet,
  selectDiscoverPlatform,
};
