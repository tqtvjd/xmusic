import './theme-skins.css';
import { registerGlobals } from '../../core/registry.js';
import { escapeHtml } from '../../core/utils.js';
import { ICONS } from '../../components/icons.js';
import { THEME_PRESETS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';
import {
  entries, pending, warning, missingSkinHint, simFailNext,
  getSkinState, getEffectiveVersion,
  selectSkin, downloadSkin, cancelDownload, updateSkin, deleteSkin,
  dismissMissingHint, toggleSimFail, toggleSimUpdate, simulateMissingSkin, repaintSkin
} from '../../skins/skin-manager.js';
import { resourceUrl } from '../../skins/skin-loader.js';

const panel = document.getElementById('overlay-skins');

export function skinSummary() {
  if (state.skinId !== 'default') return state.skinName;
  const color = state.dynamicColor ? '动态取色' : THEME_PRESETS[state.themePreset].name;
  return `默认 · ${color}`;
}

function formatSize(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return '';
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function preview(entry) {
  if (entry.preview) {
    return '<img alt="" src="' + escapeHtml(resourceUrl(entry.preview, entry.version)) + '">';
  }
  if (entry.previewUrl) {
    return '<img alt="" src="' + escapeHtml(entry.previewUrl) + '">';
  }
  return '';
}

function renderPackageMetaLine(item, skinState) {
  if (item.id === 'default') return '';
  const ver = skinState.installedVersion
    ? (skinState.hasUpdate ? `v${skinState.installedVersion} → v${getEffectiveVersion(item)}` : `v${skinState.installedVersion}`)
    : `v${getEffectiveVersion(item)}`;
  const size = formatSize(item.sizeBytes);
  return [ver, size].filter(Boolean).join(' · ');
}

function formatReleaseCountdown(releaseAt, fallbackLabel) {
  if (!releaseAt) return fallbackLabel || '待发布';
  const targetMs = Date.parse(releaseAt);
  if (!Number.isFinite(targetMs)) return fallbackLabel || '待发布';
  const diffMs = targetMs - Date.now();
  if (diffMs <= 0) return fallbackLabel || '待发布';
  const totalMinutes = Math.max(1, Math.ceil(diffMs / 60000));
  if (totalMinutes >= 24 * 60) {
    const days = Math.floor(totalMinutes / (24 * 60));
    return `还有 ${days} 天上线`;
  }
  if (totalMinutes >= 60) {
    const hours = Math.floor(totalMinutes / 60);
    const mins = totalMinutes % 60;
    return mins > 0 ? `${hours} 小时 ${mins} 分钟后上线` : `${hours} 小时后上线`;
  }
  return `${totalMinutes} 分钟后上线`;
}

function renderActions(item, skinState) {
  const id = item.id;
  if (item.status === 'coming_soon' && !skinState.installedVersion) {
    const label = formatReleaseCountdown(item.releaseAt, item.statusText);
    return `<span class="skin-coming-pill">${escapeHtml(label)}</span>`;
  }
  if (skinState.status === 'builtin') {
    return `<button type="button" class="skin-action-btn" data-skin-action="use" data-skin-id="${id}">使用</button>`;
  }
  if (skinState.status === 'available') {
    return `<button type="button" class="skin-action-btn primary" data-skin-action="download" data-skin-id="${id}">下载</button>`;
  }
  if (skinState.status === 'downloading') {
    return `<span class="skin-progress-pill">${skinState.progress}%</span>
      <button type="button" class="skin-action-btn subtle" data-skin-action="cancel" data-skin-id="${id}">取消</button>`;
  }
  if (skinState.status === 'installing') {
    return `<span class="skin-status-tag">校验安装中…</span>`;
  }
  if (skinState.status === 'failed') {
    return `<button type="button" class="skin-action-btn primary" data-skin-action="download" data-skin-id="${id}">重试</button>`;
  }
  if (skinState.status === 'active') {
    const isDefault = id === 'default';
    return `${skinState.hasUpdate ? `<button type="button" class="skin-action-btn primary" data-skin-action="update" data-skin-id="${id}">更新</button>` : ''}
      <span class="skin-active-tag">✓ 使用中</span>
      ${!isDefault ? `<button type="button" class="skin-action-btn danger-ghost" data-skin-action="delete" data-skin-id="${id}" aria-label="删除 ${escapeHtml(item.name)}">删除</button>` : ''}`;
  }
  // installed
  return `${skinState.hasUpdate ? `<button type="button" class="skin-action-btn primary" data-skin-action="update" data-skin-id="${id}">更新</button>` : ''}
    <button type="button" class="skin-action-btn" data-skin-action="use" data-skin-id="${id}">${pending === id ? '加载中…' : '使用'}</button>
    <button type="button" class="skin-action-btn danger-ghost" data-skin-action="delete" data-skin-id="${id}" aria-label="删除 ${escapeHtml(item.name)}">删除</button>`;
}

function renderSkinOverlay() {
  panel.classList.toggle('active', state.showSkinOverlay);
  if (!state.showSkinOverlay) return;
  const active = entries.find(e => e.id === state.skinId) ?? entries[0];
  const scrollTop = panel.querySelector('.overlay-scroll')?.scrollTop || 0;
  const focus = panel.contains(document.activeElement) && document.activeElement.dataset.skinId;
  panel.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeSkinOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <h2 class="settings-title">主题皮肤</h2>
      <button type="button" class="icon-btn" onclick="repaintSkin()" aria-label="刷新主题列表" title="刷新主题列表">${ICONS.refreshScan(19)}</button>
    </div>
    <div class="overlay-scroll">
      ${missingSkinHint ? `
        <div class="skin-missing-banner" role="region" aria-label="缺失主题提示">
          <div class="skin-missing-text">
            <strong>原主题「${escapeHtml(missingSkinHint.name)}」尚未下载</strong>
            <small>已安全切回默认主题，可一键下载恢复</small>
          </div>
          <div class="skin-missing-actions">
            <button type="button" class="skin-action-btn primary" data-skin-action="restore" data-skin-id="${escapeHtml(missingSkinHint.id)}">下载恢复</button>
            <button type="button" class="skin-action-btn subtle" data-skin-action="dismiss-missing">忽略</button>
          </div>
        </div>` : ''}
      <div class="group-label">正在使用</div>
      <div class="skin-banner" aria-label="${escapeHtml(active.name)}">
        <strong>${escapeHtml(active.name)}</strong>
        <span class="skin-swatches" aria-hidden="true"><i></i><i></i><i></i></span>
      </div>
      <div class="group-label">可用皮肤</div>
      <div class="settings-card">
        ${entries.map(item => {
          const skinState = getSkinState(item.id);
          const selected = skinState.status === 'active';
          const desc = (item.description || '').trim();
          const pkgMeta = renderPackageMetaLine(item, skinState);
          return `<div class="settings-row skin-row" data-skin-choice="${item.id}" aria-current="${selected ? 'true' : 'false'}">
            <span class="skin-thumb">${preview(item)}</span>
            <span class="skin-label">
              <span class="skin-title-row"><strong>${escapeHtml(item.name)}</strong>${item.badge ? `<span class="skin-badge">${escapeHtml(item.badge)}</span>` : ''}</span>
              ${desc ? `<small class="skin-desc">${escapeHtml(desc)}</small>` : ''}
              ${pkgMeta ? `<small class="skin-pkg-meta">${escapeHtml(pkgMeta)}</small>` : ''}
              ${skinState.status === 'downloading' ? `<span class="skin-progress-bar"><i style="width:${skinState.progress}%"></i></span>` : ''}
            </span>
            <span class="skin-actions">${renderActions(item, skinState)}</span>
          </div>`;
        }).join('')}
      </div>
      <p role="status" class="skin-status">${escapeHtml(warning)}</p>
    </div>`;
  panel.querySelector('.overlay-scroll').scrollTop = scrollTop;
  if (focus) panel.querySelector(`[data-skin-id="${focus}"]`)?.focus({ preventScroll: true });
}

panel.addEventListener('error', e => {
  if (e.target instanceof HTMLImageElement) e.target.remove();
}, true);

panel.addEventListener('click', e => {
  const btn = e.target.closest('[data-skin-action]');
  if (!btn) return;
  const action = btn.dataset.skinAction;
  const id = btn.dataset.skinId;
  if (action === 'download') downloadSkin(id);
  else if (action === 'restore') downloadSkin(id, { autoActivate: true });
  else if (action === 'cancel') cancelDownload(id);
  else if (action === 'update') updateSkin(id);
  else if (action === 'delete') deleteSkin(id);
  else if (action === 'use' && id !== pending) selectSkin(id);
  else if (action === 'dismiss-missing') dismissMissingHint();
});

function openSkinOverlay() {
  state.showSkinOverlay = true;
  renderSkinOverlay();
  syncChromeVisibility();
  panel.querySelector('.icon-btn').focus({ preventScroll: true });
}
function closeSkinOverlay() {
  state.showSkinOverlay = false;
  renderSkinOverlay();
  syncChromeVisibility();
  document.getElementById('skin-summary')?.closest('button')?.focus({ preventScroll: true });
}

// 控制台只切换材质，不触发导航，可在播放、弹窗和滚动中检查切换。
const shortcuts = document.getElementById('console-skins');
let simBar = document.getElementById('console-skin-sim');
if (!simBar && shortcuts?.parentElement) {
  simBar = document.createElement('div');
  simBar.id = 'console-skin-sim';
  simBar.className = 'ctrl-pills';
  simBar.style.marginTop = '6px';
  shortcuts.after(simBar);
}

shortcuts.addEventListener('click', e => {
  const id = e.target.closest('[data-quick-skin]')?.dataset.quickSkin;
  if (id && id !== pending) selectSkin(id);
});
simBar?.addEventListener('click', e => {
  const sim = e.target.closest('[data-skin-sim]')?.dataset.skinSim;
  if (sim === 'fail') toggleSimFail();
  else if (sim === 'update') toggleSimUpdate('spring-2027');
  else if (sim === 'missing') simulateMissingSkin('spring-2027');
});

document.addEventListener('appearancechange', repaintSkin);
document.addEventListener('skinchange', () => {
  shortcuts.innerHTML = entries.map(entry =>
    `<button class="ctrl-btn ${entry.id === state.skinId ? 'active' : ''}" data-quick-skin="${entry.id}"
      aria-pressed="${entry.id === state.skinId}">${escapeHtml(entry.name)}${pending === entry.id ? '…' : ''}</button>`
  ).join('');
  if (simBar) {
    const springState = getSkinState('spring-2027');
    simBar.innerHTML = `
      <button class="ctrl-btn ${simFailNext ? 'active' : ''}" data-skin-sim="fail">模拟下载失败</button>
      <button class="ctrl-btn ${springState.hasUpdate ? 'active' : ''}" data-skin-sim="update">模拟新版更新</button>
      <button class="ctrl-btn ${missingSkinHint ? 'active' : ''}" data-skin-sim="missing">模拟缺失恢复</button>`;
  }
  const summary = document.getElementById('skin-summary');
  if (summary) summary.textContent = skinSummary();
  renderSkinOverlay();
  if (state.showDisplayOverlay) renderDisplayOverlay();
});
registerGlobals({ openSkinOverlay, closeSkinOverlay, renderSkinOverlay });
