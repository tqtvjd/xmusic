import { registerGlobals } from '../../core/registry.js';
import { escapeHtml } from '../../core/utils.js';
import { ICONS } from '../../components/icons.js';
import { CACHE_LIMITS, SOURCES } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

import { skinSummary } from './theme-skins.js';

function bindSettingsFilter(el, previousQuery, wasOpen) {
  const trigger = el.querySelector('.settings-search-trigger');
  const field = el.querySelector('.settings-filter');
  const input = el.querySelector('.settings-filter input');
  const clear = el.querySelector('.settings-filter button');
  const status = el.querySelector('.settings-miss');
  const groups = Array.from(el.querySelectorAll('.settings-card'), card => ({
    card, label: card.previousElementSibling, rows: card.querySelectorAll('.settings-row')
  }));
  function filter() {
    const keyword = input.value.trim().toLowerCase();
    clear.hidden = !input.value;
    trigger.classList.toggle('filtered', Boolean(keyword));
    trigger.setAttribute('aria-label', keyword ? `搜索设置，已筛选「${input.value}」` : '搜索设置');
    let total = 0;
    for (const { card, label, rows } of groups) {
      let visible = 0;
      for (const row of rows) {
        const match = (label.textContent + ' ' + row.textContent).toLowerCase().includes(keyword);
        row.hidden = !match;
        const divider = row.previousElementSibling;
        if (divider?.classList.contains('settings-divider')) divider.hidden = !match || !visible;
        if (match) visible++;
      }
      card.hidden = !visible;
      label.hidden = !visible || card.classList.contains('appearance-pair');
      total += visible;
    }
    status.hidden = total > 0;
  }
  function showSearch(open) {
    field.hidden = !open;
    trigger.setAttribute('aria-expanded', String(open));
  }
  showSearch(wasOpen);
  trigger.onclick = () => {
    showSearch(field.hidden);
    if (!field.hidden) input.focus();
    else trigger.focus();
  };
  input.value = previousQuery;
  input.oninput = () => {
    filter();
    el.querySelector('.overlay-scroll').scrollTop = 0;
  };
  clear.onclick = () => { input.value = ''; input.oninput(); input.focus(); };
  input.onkeydown = event => {
    if (event.key === 'Escape') {
      event.stopPropagation();
      trigger.click();
    }
  };
  filter();
}

function renderSettings() {
  const el = document.getElementById('overlay-settings');
  el.classList.toggle('active', state.showSettingsOverlay);
  if (!state.showSettingsOverlay) return;

  const wasOpen = el.querySelector('.settings-search-trigger')?.getAttribute('aria-expanded') === 'true';
  const previousQuery = el.querySelector('.settings-filter input')?.value || '';
  const activeSrc = SOURCES.find(s => s.active);
  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeSettingsOverlay()" aria-label="返回我的">${ICONS.backRounded}</button>
      <h2 class="settings-title">设置</h2>
      <div class="settings-filter" id="settings-filter" hidden>
        <input class="search-input" type="search" placeholder="搜索设置" aria-label="搜索设置">
        <button type="button" aria-label="清除搜索" hidden>${ICONS.closeRounded}</button>
      </div>
      <button class="icon-btn settings-search-trigger" aria-controls="settings-filter">${ICONS.searchRounded(20)}</button>
    </div>
    <div class="overlay-scroll">
      <p class="settings-miss" role="status" hidden>未找到相关设置，试试其他关键词</p>

    <div class="group-label" hidden>外观与显示</div>
    <div class="settings-card appearance-pair">
      <button type="button" class="settings-row" onclick="openDisplayOverlay()">
        <div class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 3a9 9 0 1 0 0 18c1.1 0 1.8-.7 1.8-1.6 0-.5-.2-.9-.4-1.3-.3-.4-.4-.7-.4-1.1 0-.9.7-1.6 1.6-1.6h1.9A4.5 4.5 0 0 0 21 11c0-4.4-4-8-9-8z" fill="currentColor" fill-opacity="0.14"/>
            <circle cx="8.5" cy="10" r="1.2" fill="currentColor" stroke="none"/>
            <circle cx="12" cy="7.5" r="1.2" fill="currentColor" stroke="none"/>
            <circle cx="15.8" cy="10" r="1.2" fill="currentColor" stroke="none"/>
            <circle cx="8.8" cy="14.2" r="1.2" fill="currentColor" stroke="none"/>
          </svg>
        </div>
        <div style="flex:1;min-width:0;">
          <div class="track-title">显示设置</div>
          <div class="track-sub">歌单 ${state.playlistCols} 列 · ${state.compactNav ? '精简' : '普通'}</div>
        </div>
        ${ICONS.chevronRight}
      </button>
      <button type="button" class="settings-row" onclick="openSkinOverlay()">
        <span class="settings-icon-box">
          <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round">
            <path d="M8 3 2 6l2 5 3-1v11h10V10l3 1 2-5-6-3a4 4 0 0 1-8 0Z"/>
          </svg>
        </span>
        <span style="flex:1;text-align:left"><span class="track-title" style="display:block">主题皮肤</span>
          <span class="track-sub" id="skin-summary">${escapeHtml(skinSummary())}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
    </div>

    <div class="group-label">音源与音质</div>
    <div class="settings-card">
      <button type="button" class="settings-row" onclick="openSourceOverlay()">
        <div class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M13 4.5a2 2 0 1 1 2.8 2.8l-.3.2H17a2.5 2.5 0 0 1 2.5 2.5v1.5a2 2 0 1 1 0 3.5V17a2.5 2.5 0 0 1-2.5 2.5h-2a2 2 0 1 0-3.5 0H7A2.5 2.5 0 0 1 4.5 17v-2a2 2 0 1 1 0-3.5V10A2.5 2.5 0 0 1 7 7.5h1.5l-.2-.2a2 2 0 1 1 2.8-2.8" fill="currentColor" fill-opacity="0.14"/>
          </svg>
        </div>
        <div style="flex:1;min-width:0;">
          <div class="track-title">自定义音源管理</div>
          <div class="track-sub">${state.sourceImported ? escapeHtml(activeSrc.name) + (state.sourceInitFailed ? ' · 初始化失败' : state.sourceLoading ? ' · 加载中' : '') : '未导入音源（点击导入 .js 脚本）'}</div>
        </div>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openQualityDialog()">
        <div class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <rect x="3.5" y="4.5" width="17" height="15" rx="4.5" fill="currentColor" fill-opacity="0.14"/>
            <path d="M8 14.5v-5M12 15.8v-7.6M16 13.5v-3"/>
          </svg>
        </div>
        <div style="flex:1;min-width:0;">
          <div class="track-title">偏好音质</div>
          <div class="track-sub">${getQualityDisplayLabel(state.quality)}</div>
        </div>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openMobileQualityDialog()">
        <span class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <rect x="3.5" y="4.5" width="17" height="15" rx="4.5" fill="currentColor" fill-opacity="0.14"/>
            <path d="M7.5 15.5v-2.2M11.2 15.5v-4.6M14.9 15.5v-7M17.5 8.5l-1.3-1.3M17.5 8.5l1.3-1.3"/>
          </svg>
        </span>
        <span class="settings-row-copy">
          <span class="track-title">移动网络音质</span>
          <span class="track-sub">${getMobileQualitySummary()}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
    </div>
    <div class="group-label">播放与缓存</div>
    <div class="settings-card">
      <button type="button" class="settings-row" onclick="openAudioEffectsOverlay(false)">
        <span class="settings-icon-box">${ICONS.audioEffects}</span>
        <span class="settings-row-copy">
          <span class="track-title">播放音效</span>
          <span class="track-sub">${getAudioEffectsSummary()}</span>
        </span>
        <span class="settings-caption" role="status" style="flex-shrink:0;color:var(--color-${isAnyAudioEffectEnabled() ? 'primary' : 'on-surface-variant'})">${isAnyAudioEffectEnabled() ? '已开启' : '未开启'}</span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row settings-switch-row" role="switch" aria-labelledby="offload-label" aria-describedby="offload-description" aria-checked="${state.audioOffload}" onclick="toggleSettingsSwitch(this, state, 'audioOffload')">
        <span class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <rect x="2.5" y="6" width="17" height="12" rx="3.5" fill="currentColor" fill-opacity="0.14"/>
            <path d="M22 10.5v3M6.5 12h2l2-3 1.5 6 1.5-3h2"/>
          </svg>
        </span>
        <span class="settings-row-copy">
          <span class="track-title" id="offload-label">省电播放</span>
          <span class="track-sub" id="offload-description">设备支持时优先使用低功耗播放</span>
        </span>
        <span class="m3-switch ${state.audioOffload ? 'on' : ''}" aria-hidden="true"><span class="m3-switch-thumb"></span></span>
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row settings-switch-row" role="switch" aria-labelledby="autoplay-label" aria-describedby="autoplay-description" aria-checked="${state.autoPlayOnLaunch}" onclick="toggleSettingsSwitch(this, state, 'autoPlayOnLaunch')">
        <span class="settings-icon-box">${ICONS.playCircle}</span>
        <span class="settings-row-copy">
          <span class="track-title" id="autoplay-label">下次进入自动播放</span>
          <span class="track-sub" id="autoplay-description">启动时恢复进度并自动续播</span>
        </span>
        <span class="m3-switch ${state.autoPlayOnLaunch ? 'on' : ''}" aria-hidden="true"><span class="m3-switch-thumb"></span></span>
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openAutoSwitchSourceDialog()">
        <span class="settings-icon-box">${ICONS.autoSwitchSource}</span>
        <span class="settings-row-copy">
          <span class="track-title">自动换源播放</span>
          <span class="track-sub">${getAutoSwitchSourceMeta(state.autoSwitchSourceMode).label}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row settings-switch-row" role="switch" aria-labelledby="smart-skip-label" aria-describedby="smart-skip-description" aria-checked="${state.smartSkipDurationMismatch}" onclick="toggleSettingsSwitch(this, state, 'smartSkipDurationMismatch')">
        <span class="settings-icon-box">${ICONS.smartSkip}</span>
        <span class="settings-row-copy">
          <span class="track-title" id="smart-skip-label">智能跳过</span>
          <span class="track-sub" id="smart-skip-description">时长相差 30 秒及以上且重试失败时跳过</span>
        </span>
        <span class="m3-switch ${state.smartSkipDurationMismatch ? 'on' : ''}" aria-hidden="true"><span class="m3-switch-thumb"></span></span>
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openCacheDialog()">
        <span class="settings-icon-box">${ICONS.storage}</span>
        <span class="settings-row-copy">
          <span class="track-title">本地缓存</span>
          <span class="track-sub">总计已用 ${state.cacheAudioUsedMb + state.cacheOtherUsedMb} MB · ${state.cacheLimit === '关闭' ? '音频缓存已关闭' : `音频上限 ${state.cacheLimit}`}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openBgProtectionOverlay()">
        <span class="settings-icon-box">${ICONS.backgroundProtection}</span>
        <span class="settings-row-copy">
          <span class="track-title">后台播放保护</span>
          <span class="track-sub">${getBgProtectionSummary()}</span>
        </span>
        <span class="settings-caption" role="status" style="flex-shrink:0;color:var(--color-${isBgProtectionReady() ? 'primary' : 'on-surface-variant'})">${isBgProtectionReady() ? '已保护' : '待配置'}</span>
        ${ICONS.chevronRight}
      </button>
    </div>
    <div class="group-label">桌面与车载</div>
    <div class="settings-card">
      <button type="button" class="settings-row" onclick="openWidgetDialog()">
        <span class="settings-icon-box">${ICONS.desktopWidget}</span>
        <span class="settings-row-copy">
          <span class="track-title">桌面播放挂件</span>
          <span class="track-sub">4×1 紧凑版 · 4×2 展开版</span>
        </span>
        <span class="settings-caption" role="status" style="flex-shrink:0;color:var(--color-${state.widgetAdded ? 'primary' : 'on-surface-variant'})">${state.widgetAdded ? '已添加' : '未添加'}</span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openDesktopLyricDialog()">
        <span class="settings-icon-box">${ICONS.desktopLyric}</span>
        <span class="settings-row-copy">
          <span class="track-title">桌面歌词</span>
          <span class="track-sub">${state.desktopLyricEnabled ? (state.desktopLyricLocked ? '已锁定 · 触摸穿透底层应用' : `${state.desktopLyricDoubleLine ? '双行' : '单行'} · ${state.desktopLyricFontSize}sp · 回到前台自动暂隐`) : '退至后台时悬浮于其他应用上层'}</span>
        </span>
        <span class="settings-caption" role="status" style="flex-shrink:0;color:var(--color-${state.desktopLyricEnabled ? 'primary' : 'on-surface-variant'})">${state.desktopLyricEnabled ? (state.desktopLyricLocked ? '已锁定' : '已开启') : '已关闭'}</span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" role="switch" aria-checked="${state.bluetoothLyricEnabled}" onclick="state.bluetoothLyricEnabled=!state.bluetoothLyricEnabled;renderSettings();showProtoToast(state.bluetoothLyricEnabled ? '已开启蓝牙车载歌词推送' : '已关闭蓝牙车载歌词推送');">
        <span class="settings-icon-box">${ICONS.bluetoothLyric}</span>
        <span class="settings-row-copy">
          <span class="track-title">蓝牙车载歌词</span>
          <span class="track-sub">连接蓝牙播放时通过 AVRCP 推送歌词（同步显示于通知栏）</span>
        </span>
        <span class="m3-switch ${state.bluetoothLyricEnabled ? 'on' : ''}" aria-hidden="true"><span class="m3-switch-thumb"></span></span>
      </button>

    </div>

    <div class="group-label">数据与同步</div>
    <div class="settings-card">
      <button type="button" class="settings-row" onclick="openWebDavOverlay()">
        <span class="settings-icon-box">${ICONS.cloudTransfer}</span>
        <span class="settings-row-copy">
          <span class="track-title">WebDAV 备份与恢复</span>
          <span class="track-sub">${isWebDavConfigured() ? '已配置 · 管理备份与恢复' : '未配置 · 设置服务器与备份'}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openLocalBackupOverlay()">
        <span class="settings-icon-box">${ICONS.backupTransfer}</span>
        <span class="settings-row-copy">
          <span class="track-title">本地导入与导出</span>
          <span class="track-sub">本地备份恢复，兼容洛雪歌单</span>
        </span>
        ${ICONS.chevronRight}
      </button>
    </div>

    <div class="group-label">关于</div>
    <div class="settings-card">
      <div class="settings-row" style="cursor:default;">
        <div class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round">
            <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
            <path d="M12 11.2v5"/>
            <circle cx="12" cy="8.2" r="1.1" fill="currentColor" stroke="none"/>
          </svg>
        </div>
        <div style="flex:1;min-width:0;">
          <div class="track-title">XMusic${state.appVersionName ? ` v${state.appVersionName}` : ''}</div>
          <div class="track-sub">KMP + Compose Multiplatform · 空壳本地沙箱播放器</div>
        </div>
      </div>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" id="check-update" onclick="checkUpdate()">
        <span class="settings-icon-box">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14" stroke="none"/>
            <path d="M20 9a8.5 8.5 0 1 0 0 6M20 4v5h-5M12 8v8m-3-3 3 3 3-3"/>
          </svg>
        </span>
        <span class="settings-row-copy">
          <span class="track-title">检查更新</span>
          <span class="track-sub" role="status" id="update-status">${state.updateStatus}</span>
        </span>
        ${ICONS.chevronRight}
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row settings-switch-row" role="switch" aria-label="自动检查更新" aria-checked="${state.autoUpdate}" onclick="toggleSettingsSwitch(this, state, 'autoUpdate')">
        <span class="settings-icon-box">
            ${ICONS.autoUpdate}
        </span>
        <span class="settings-row-copy">
          <span class="track-title">自动检查更新</span>
          <span class="track-sub">启动时检查，每 24 小时最多一次</span>
        </span>
        <span class="m3-switch ${state.autoUpdate ? 'on' : ''}" aria-hidden="true"><span class="m3-switch-thumb"></span></span>
      </button>
      <div class="settings-divider"></div>
      <button type="button" class="settings-row" onclick="openAgreementOverlay()">
        <span class="settings-icon-box">${ICONS.agreement}</span>
        <span class="settings-row-copy">
          <span class="track-title">用户许可协议</span>
          <span class="track-sub">许可协议、免责声明与缓存规则</span>
        </span>
        ${ICONS.chevronRight}
      </button>
    </div>
    <div class="detail-scroll-spacer"></div>
    </div>
  `;
  bindSettingsFilter(el, previousQuery, wasOpen);
}

function openSettingsOverlay() { state.showSettingsOverlay = true; syncChromeVisibility(); renderSettings(); }
function closeSettingsOverlay() {
  const input = document.querySelector('#overlay-settings .settings-filter input');
  if (input) input.value = '';
  document.querySelector('.settings-search-trigger')?.setAttribute('aria-expanded', 'false');
  state.showSettingsOverlay = false;
  syncChromeVisibility();
  renderSettings();
}

function openImportDialog(title, body, action, onConfirm) {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `<div class="import-dialog" role="dialog" aria-modal="true" aria-labelledby="import-title">
    <h3 id="import-title">${title}</h3>${body}
    <div class="fav-actions">
      <button class="text-action-btn" onclick="closeDialog()">取消</button>
      <button class="btn-primary-pill" id="import-confirm">${action}</button>
    </div>
  </div>`;
  const confirm = card.querySelector('#import-confirm');
  confirm.onclick = onConfirm;
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('input, textarea, button').focus();
  return confirm;
}

function toggleSettingsSwitch(button, preferences, key) {
  preferences[key] = !preferences[key];
  button.setAttribute('aria-checked', preferences[key]);
  const indicator = button.querySelector('.m3-switch') || button;
  indicator.classList.toggle('on', preferences[key]);
}

let updateTimer;
const downloadRoutes = [
  {host:'ghfast.top', label:'加速线路一', tag:'推荐'},
  {host:'gh-proxy.org', label:'加速线路二', tag:'备用'},
  {host:'github.com', label:'GitHub 官方直连', tag:''}
];
const routeKey = 'xmusic.prototype.downloadHost';
let selectedRoute = downloadRoutes[0];
try {
  const host = localStorage.getItem(routeKey);
  selectedRoute = downloadRoutes.find(route => route.host === host) || selectedRoute;
} catch { /* 浏览器禁用存储时，只记住本次预览的选择。 */ }

function getSelectedRoute() { return selectedRoute; }

function previewUpdate(result) {
  closeDialog();
  jumpTo('settings');
  document.querySelector('#overlay-settings .overlay-scroll').scrollTop = 100000;
  checkUpdate(result);
}
function updateStatus(message) {
  state.updateStatus = message;
  document.getElementById('update-status').textContent = message;
}
function renderRoutePicker(expanded, focus = true) {
  const picker = document.getElementById('update-routes');
  const rows = expanded ? downloadRoutes : [selectedRoute];
  picker.innerHTML = rows.map(route => {
    const checked = route === selectedRoute;
    const action = expanded ? `chooseRoute(${downloadRoutes.indexOf(route)})` : 'renderRoutePicker(true)';
    const attr = expanded ? `aria-pressed="${checked}"` : 'aria-expanded="false"';
    return `<button class="update-route" ${attr} onclick="${action}">
      <span><strong>${route.label}</strong> ${route.tag ? `<small>${route.tag}</small>` : ''}
      <span class="settings-caption">${route.host}</span></span>
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        ${expanded ? (checked ? '<path d="m5 12 4 4L19 6"/>' : '') : '<path d="m6 9 6 6 6-6"/>'}
      </svg>
    </button>`;
  }).join('');
  document.getElementById('route-hint').textContent = selectedRoute.host === 'github.com'
    ? '将在浏览器中从 GitHub 直接下载' : '将在浏览器中通过第三方加速服务下载';
  if (focus) picker.querySelector('[aria-pressed="true"], [aria-expanded]').focus({preventScroll:true});
}
function chooseRoute(index) {
  selectedRoute = downloadRoutes[index];
  try { localStorage.setItem(routeKey, selectedRoute.host); }
  catch { /* 当前页面仍保留选择。 */ }
  renderRoutePicker(false);
}
function updateKey(event) {
  if (event.key !== 'Escape') return;
  event.stopPropagation();
  if (document.querySelector('#update-routes [aria-pressed]')) renderRoutePicker(false);
  else closeDialog();
}
function showUpdatePrompt(content) {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `<div class="update-prompt" role="dialog" aria-modal="true" aria-labelledby="update-title" onkeydown="updateKey(event)">${content}</div>`;
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('h3').focus({preventScroll:true});
}
// 仅模拟可信清单、签名异常和网络失败。原型不发起真实下载。
function checkUpdate(result = 'available') {
  clearTimeout(updateTimer);
  updateStatus('正在检查更新…');
  document.getElementById('check-update').disabled = true;
  updateTimer = setTimeout(() => {
    document.getElementById('check-update').disabled = false;
    if (result === 'latest') return updateStatus('已是最新版本 · v1.1.4');
    if (result === 'error') return updateStatus('检查失败，请检查网络后点击重试');
    if (!state.showSettingsOverlay) return updateStatus('当前版本 v1.1.4');
    if (result === 'invalid') {
      updateStatus('版本清单验签失败，点击重试');
      return showUpdatePrompt(`
        <h3 class="settings-dialog-title" id="update-title" tabindex="-1">无法验证更新来源</h3>
        <p class="update-explanation">版本清单的签名缺失或无效，已停止本次更新。请稍后重试。</p>
        <div class="settings-dialog-actions">
          <button class="settings-dialog-action" onclick="closeDialog()">关闭</button>
          <button class="settings-dialog-action update-primary" onclick="closeDialog();checkUpdate()">重新检查</button>
        </div>`);
    }
    updateStatus('发现新版本 v1.1.5');
    showUpdatePrompt(`
      <h3 class="settings-dialog-title" id="update-title" tabindex="-1">发现新版本 v1.1.5</h3>
      <p class="settings-caption">当前 v1.1.4 · 安装包 4.9 MB</p>
      <ul class="update-notes">
        <li><span class="update-note-text">发现与全局搜索改版：底栏精简为「发现 / 排行榜 / 我的」，三页标题旁新增圆形搜索入口并支持双向展开收起过渡动画；统一分类、筛选与收藏标签高度，支持筛选条件名称收放与一键清除。</span></li>
        <li><span class="update-note-text">自动换源策略与播放体验升级：新增「能播优先 / 音质优先 / 禁止换源」三选一策略与双向音质回退；重构换源匹配与兜底流程，支持同曲伴奏与异版本识别、原源 2.5s 宽限、分级放行与 30 秒试听自愈清理。</span></li>
        <li><span class="update-note-text">随机模式与队列回退修复：随机模式改为完整洗牌序列并保留已听历史至洗牌前半段；引入播放历史游标，修复跨模式切换后的上一首回退异常、乒乓循环及桌面小组件状态漏传问题。</span></li>
        <li><span class="update-note-text">播放器架构与缓存治理：桌面小组件、通知栏、封面补全与音源脚本自举全面解耦，后台切歌改为前台按需拉词；设置页升级为「本地缓存」，清晰拆分展示音频缓存与图片/数据占用明细并支持一键全清。</span></li>
        <li><span class="update-note-text">新增两条加速线路并保留 GitHub 直连，自动记住上次选择的下载线路，并在检查更新时强制校验版本清单签名。</span></li>
      </ul>
      <div class="update-verified">
        <svg width="17" height="17" viewBox="0 0 24 24" stroke="currentColor" fill="none" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true">
          <path d="M12 2 4 5v6q0 7 8 11 8-4 8-11V5Z"/><path d="m8 11 3 3 5-5"/>
        </svg>版本清单签名已验证
      </div>
      <div class="update-label" id="route-label">下载线路</div>
      <div id="update-routes" role="group" aria-labelledby="route-label"></div>
      <p class="settings-caption" id="route-hint" aria-live="polite"></p>
      <div class="settings-dialog-actions update-actions">
        <button class="settings-dialog-action" onclick="updateStatus('已跳过 v1.1.5，点击可重新查看');closeDialog()">跳过此版本</button>
        <button class="settings-dialog-action" onclick="closeDialog()">稍后提醒</button>
        <button class="settings-dialog-action update-primary" onclick="updateStatus('模拟下载 · '+getSelectedRoute().host);closeDialog()">立即更新</button>
      </div>`);
    renderRoutePicker(result === 'routes', false);
  }, 650);
}

function showSettingsDialog(title, content) {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="settings-dialog-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <h3 class="settings-dialog-title" id="settings-dialog-title">${title}</h3>
      ${content}
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('input:checked').focus();
}

function previewAutoStart() {
  window.alert('已开启挂件自愈：开机或应用更新后自动校正桌面小组件。接下来打开系统自启动管理，请为 XMusic 允许后台自启动。若无法直达，请在系统设置中搜索“自启动”。');
}

function openWidgetDialog(size = '4×1') {
  showSettingsDialog('桌面播放挂件', `
    <div class="cache-option-grid" style="grid-template-columns:1fr 1fr;margin:16px 0" role="radiogroup" aria-label="小组件尺寸">
      ${['4×1', '4×2'].map((value, i) => `
        <label class="quality-option-card ${size === value ? 'active' : ''}">
          <input type="radio" name="widget-size" value="${value}" ${size === value ? 'checked' : ''} onchange="openWidgetDialog(this.value)">
          <span class="quality-option-title">${value} ${i ? '展开版' : '紧凑版'}</span>
        </label>`).join('')}
    </div>
    <p class="settings-caption">部分手机划掉 XMusic 后会停止播放，桌面小组件会在下次操作时同步。点下方入口会同时开启应用内的挂件自愈（开机、应用更新后自动校正），并打开系统自启动设置。</p>
    <button type="button" class="settings-dialog-action autostart-link" onclick="previewAutoStart()"><span>开启后台自启并去系统配置</span>${ICONS.chevronRight}</button>
    <div class="settings-dialog-actions" style="justify-content:flex-end;gap:16px">
      <button class="settings-dialog-action" onclick="closeDialog()">取消</button>
      <button class="btn-primary-pill" style="padding:0 16px;height:40px" onclick="closeDialog();showSettingsDialogPreview('${size}')">添加到桌面</button>
    </div>
  `);
}

function showSettingsDialogPreview(size) {
  document.getElementById('dialog-card').innerHTML = `
    <h3 class="settings-dialog-title">添加 ${size} 桌面播放挂件</h3>
    <p class="settings-caption">确认将 XMusic 播放挂件添加到桌面？如果系统不支持，请长按桌面空白处，在小组件中找到 XMusic。</p>
    <div class="settings-dialog-actions">
      <button type="button" class="settings-dialog-action" onclick="closeDialog()">取消</button>
      <button type="button" class="settings-dialog-action" onclick="state.widgetAdded = true; closeDialog(); renderSettings()">确认添加</button>
    </div>`;
  document.getElementById('dialog-scrim').classList.add('active');
}

function openCacheDialog() {
  const totalUsedMb = state.cacheAudioUsedMb + state.cacheOtherUsedMb;
  showSettingsDialog('本地缓存设置', `
    <button type="button" class="icon-btn cache-dialog-close" onclick="closeDialog()" aria-label="关闭弹窗">${ICONS.closeRounded}</button>
    <p class="settings-caption cache-usage" style="margin-bottom:4px;">总计已占用 <strong>${totalUsedMb} MB</strong></p>
    <p class="settings-caption" style="margin:0 0 14px;">音频 ${state.cacheAudioUsedMb} MB · 图片与数据 ${state.cacheOtherUsedMb} MB</p>
    <p class="settings-caption" style="margin:0 0 8px;font-weight:600;">音频缓存上限</p>
    <div class="cache-option-grid" role="radiogroup" aria-label="音频缓存上限">
      ${CACHE_LIMITS.map(limit => {
        const selected = state.cacheLimit === limit;
        return `
          <label class="quality-option-card ${selected ? 'active' : ''}">
            <input type="radio" name="cache-limit" value="${limit}" ${selected ? 'checked' : ''} onclick="setCacheLimit(this.value)" />
            <span class="quality-option-title">${limit}</span>
            ${selected ? `<span class="search-source-check" aria-hidden="true">${ICONS.check}</span>` : ''}
          </label>
        `;
      }).join('')}
    </div>
    <div class="settings-dialog-actions">
      <button type="button" class="settings-dialog-action cache-clear-action" onclick="requestCacheClear()">${ICONS.trashRounded}清空缓存</button>
    </div>
  `);
}

function setCacheLimit(limit) {
  state.cacheLimit = limit;
  if (limit === '关闭') state.cacheAudioUsedMb = 0;
  closeDialog();
  renderSettings();
}

function requestCacheClear() {
  showActionDialog('清空缓存？', '将清除音频、图片与歌词等本地缓存，不影响收藏和试听记录。',
    '<button class="btn-primary-pill fav-danger" onclick="clearAudioCache()">确认清空</button>');
}

function clearAudioCache() {
  state.cacheAudioUsedMb = 0;
  state.cacheOtherUsedMb = 0;
  closeDialog();
  renderSettings();
}

function getQualityDisplayLabel(key) {
  const item = qualities.find(q => q.k === key);
  return item ? item.label : key;
}

const MOBILE_QUALITY_OPTIONS = [
  { k: 'FOLLOW_PREFERRED', badge: '默认', label: '跟随偏好音质', desc: '与 Wi-Fi 下偏好音质保持一致', highlight: false },
  { k: '128k', badge: '128k', label: '标准音质 128k（推荐）', desc: '省流量，弱网与通勤场景最流畅', highlight: true },
  { k: '320k', badge: 'HQ', label: '高品音质 320k', desc: '兼顾听感与移动流量消耗', highlight: false },
  { k: 'FLAC', badge: 'SQ', label: '无损音质 FLAC', desc: '单曲约 30-50MB，仅在流量充足时建议开启', highlight: false }
];

function getMobileQualitySummary() {
  const opt = MOBILE_QUALITY_OPTIONS.find(o => o.k === state.mobileNetworkQuality) || MOBILE_QUALITY_OPTIONS[0];
  if (opt.k === 'FOLLOW_PREFERRED') {
    return `跟随偏好 · ${getQualityDisplayLabel(state.quality)}`;
  }
  return `${opt.label.replace('（推荐）', '')}`;
}

function selectMobileNetworkQuality(key) {
  state.mobileNetworkQuality = key;
  closeDialog();
  renderAll();
  const opt = MOBILE_QUALITY_OPTIONS.find(o => o.k === key);
  if (opt) showProtoToast(`移动网络音质已设为：${opt.label.replace('（推荐）', '')}`);
}

function openMobileQualityDialog() {
  document.getElementById('dialog-card').innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:4px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">移动网络音质</h3>
      <button class="icon-btn" style="width:28px;height:28px;" onclick="closeDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <p style="margin:0 0 14px;font-size:12px;color:var(--color-on-surface-variant);">仅在使用蜂窝移动网络时生效，Wi-Fi 下仍使用偏好音质</p>
    <div class="quality-card-list" role="radiogroup" aria-label="移动网络音质">
      ${MOBILE_QUALITY_OPTIONS.map(opt => {
        const active = state.mobileNetworkQuality === opt.k;
        return `
          <button type="button" class="quality-option-card ${active ? 'active' : ''}" style="width:100%;text-align:left;" role="radio" aria-checked="${active ? 'true' : 'false'}" onclick="selectMobileNetworkQuality('${opt.k}')">
            <span class="quality-badge ${opt.highlight ? '' : 'neutral'}">${opt.badge}</span>
            <span style="flex:1;min-width:0;">
              <span class="quality-option-title" style="display:block;">${opt.label}</span>
              <span class="quality-option-desc" style="display:block;">${opt.desc}</span>
            </span>
            ${active ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
          </button>
        `;
      }).join('')}
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

function selectPreferredQuality(key) {
  state.quality = key;
  state.weakDowngradedTrackId = null;
  state.weakHintDismissedTrackId = null;
  closeDialog();
  renderAll();
}

function openQualityDialog() {
  document.getElementById('dialog-card').innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:4px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">选择偏好音质</h3>
      <button class="icon-btn" style="width:28px;height:28px;" onclick="closeDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <p style="margin:0 0 14px;font-size:12px;color:var(--color-on-surface-variant);">播放时将按所选音质优先解析，不可用时自动降级</p>
    <div class="quality-card-list">
      ${qualities.map(q => {
        const active = state.quality === q.k;
        return `
          <div class="quality-option-card ${active ? 'active' : ''}" onclick="selectPreferredQuality('${q.k}')">
            <span class="quality-badge ${q.highlight ? '' : 'neutral'}">${q.badge}</span>
            <div style="flex:1;min-width:0;">
              <div class="quality-option-title">${q.label}</div>
              <div class="quality-option-desc">${q.desc}</div>
            </div>
            ${active ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
          </div>
        `;
      }).join('')}
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

const AUTO_SWITCH_SOURCE_OPTIONS = [
  { k: 'PLAYABLE_FIRST', label: '能播优先', desc: '优先保证完整播放，不可用或仅试听时自动尝试其他音质与音源' },
  { k: 'QUALITY_FIRST', label: '音质优先', desc: '优先在各平台查找当前偏好音质，均不可用时再回退其他音质' },
  { k: 'DISABLED', label: '禁止换源', desc: '仅在原平台解析播放，不自动切换到其他平台音源' }
];

function getAutoSwitchSourceMeta(mode) {
  return AUTO_SWITCH_SOURCE_OPTIONS.find(o => o.k === mode) || AUTO_SWITCH_SOURCE_OPTIONS[0];
}

function selectAutoSwitchSourceMode(mode) {
  state.autoSwitchSourceMode = mode;
  state.autoSwitchSource = mode !== 'DISABLED';
  closeDialog();
  renderAll();
}

function openAutoSwitchSourceDialog() {
  const currentMode = state.autoSwitchSourceMode || (state.autoSwitchSource ? 'PLAYABLE_FIRST' : 'DISABLED');
  document.getElementById('dialog-card').innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:4px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">自动换源策略</h3>
      <button class="icon-btn" style="width:28px;height:28px;" onclick="closeDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <p style="margin:0 0 14px;font-size:12px;color:var(--color-on-surface-variant);">歌曲无法播放或仅支持试听时的自动处理方式</p>
    <div class="quality-card-list" role="radiogroup" aria-label="自动换源策略">
      ${AUTO_SWITCH_SOURCE_OPTIONS.map(opt => {
        const active = currentMode === opt.k;
        return `
          <div class="quality-option-card ${active ? 'active' : ''}" role="radio" aria-checked="${active ? 'true' : 'false'}" onclick="selectAutoSwitchSourceMode('${opt.k}')">
            <div style="flex:1;min-width:0;">
              <div class="quality-option-title">${opt.label}</div>
              <div class="quality-option-desc">${opt.desc}</div>
            </div>
            ${active ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
          </div>
        `;
      }).join('')}
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

registerGlobals({
  renderSettings,
  openSettingsOverlay,
  closeSettingsOverlay,
  openImportDialog,
  toggleSettingsSwitch,
  getSelectedRoute,
  previewUpdate,
  updateStatus,
  renderRoutePicker,
  chooseRoute,
  updateKey,
  showUpdatePrompt,
  checkUpdate,
  showSettingsDialog,
  previewAutoStart,
  openWidgetDialog,
  showSettingsDialogPreview,
  openCacheDialog,
  setCacheLimit,
  requestCacheClear,
  clearAudioCache,
  getQualityDisplayLabel,
  getMobileQualitySummary,
  selectMobileNetworkQuality,
  openMobileQualityDialog,
  selectPreferredQuality,
  openQualityDialog,
  getAutoSwitchSourceMeta,
  selectAutoSwitchSourceMode,
  openAutoSwitchSourceDialog,
});

export {
  renderSettings,
  openSettingsOverlay,
  closeSettingsOverlay,
  openImportDialog,
  toggleSettingsSwitch,
  getSelectedRoute,
  previewUpdate,
  updateStatus,
  renderRoutePicker,
  chooseRoute,
  updateKey,
  showUpdatePrompt,
  checkUpdate,
  showSettingsDialog,
  previewAutoStart,
  openWidgetDialog,
  showSettingsDialogPreview,
  openCacheDialog,
  setCacheLimit,
  requestCacheClear,
  clearAudioCache,
  getQualityDisplayLabel,
  getMobileQualitySummary,
  selectMobileNetworkQuality,
  openMobileQualityDialog,
  selectPreferredQuality,
  openQualityDialog,
  getAutoSwitchSourceMeta,
  selectAutoSwitchSourceMode,
  openAutoSwitchSourceDialog,
};
