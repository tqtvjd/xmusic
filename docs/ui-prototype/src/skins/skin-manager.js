import { state, applyThemeTokens } from '../state/store.js';
import { THEME_PRESETS } from '../state/mock/tracks.js';
import { builtin } from './skin-schema.js';
import { loadIndex, loadSkin } from './skin-loader.js';
import { paintSkin } from './skin-renderer.js';

const storageKey = 'xmusic.skin.v1';
const installedStorageKey = 'xmusic.skin.installed.v1';

let current = null;
let sequence = 0;
export let entries = [builtin];
export let pending = '';
export let warning = '';
export let missingSkinHint = null; // { id, name }
export let simFailNext = false;

// 已安装记录：{ [id]: { version } }
const installed = new Map();
// 在途下载/安装状态：{ [id]: { status: 'downloading'|'installing'|'failed', progress: number, error: string, timer?: number } }
const tasks = new Map();
// 模拟远程有更新的版本增量：{ [id]: number }
const remoteBump = new Map();

export function getPlayerPalette() {
  return current?.playerPalette ?? { mode: 'adaptive' };
}

function loadInstalled() {
  installed.clear();
  try {
    const raw = JSON.parse(localStorage.getItem(installedStorageKey));
    if (raw && typeof raw === 'object') {
      for (const [id, info] of Object.entries(raw)) {
        if (info && Number.isSafeInteger(info.version) && info.version >= 1) {
          installed.set(id, { version: info.version });
        }
      }
    }
  } catch { /* 无存储时从空本地库开始。 */ }
}

function saveInstalled() {
  try {
    const obj = {};
    for (const [id, info] of installed.entries()) obj[id] = info;
    localStorage.setItem(installedStorageKey, JSON.stringify(obj));
  } catch { /* 忽略私密模式写入失败。 */ }
}

// 只在皮肤生效期间保存底层配色，刷新后仍可恢复用户原先的选择。
function rememberBase() {
  const { appearanceMode, themePreset, dynamicColor } = state;
  try {
    if (current) localStorage.setItem(storageKey + '.base', JSON.stringify({ appearanceMode, themePreset, dynamicColor }));
    else localStorage.removeItem(storageKey + '.base');
  } catch { /* 私密模式下仍保留内存中的偏好。 */ }
}

function restoreBase() {
  let saved;
  try { saved = JSON.parse(localStorage.getItem(storageKey + '.base')); }
  catch { return; }
  if (!saved || !['system', 'light', 'dark', 'amoled'].includes(saved.appearanceMode) ||
      !Object.hasOwn(THEME_PRESETS, saved.themePreset) || typeof saved.dynamicColor !== 'boolean') return;
  state.appearanceMode = saved.appearanceMode;
  state.themePreset = saved.themePreset;
  state.dynamicColor = saved.dynamicColor;
  applyThemeTokens();
}

export function getEffectiveVersion(entry) {
  return entry.version + (remoteBump.get(entry.id) ?? 0);
}

export function getSkinState(id) {
  if (id === builtin.id) {
    return { status: state.skinId === builtin.id ? 'active' : 'builtin', progress: 0, hasUpdate: false };
  }
  const entry = entries.find(e => e.id === id);
  if (!entry) return { status: 'available', progress: 0, hasUpdate: false };
  const task = tasks.get(id);
  if (task && (task.status === 'downloading' || task.status === 'installing')) {
    return { status: task.status, progress: task.progress, hasUpdate: false };
  }
  if (task && task.status === 'failed') {
    return { status: 'failed', progress: 0, hasUpdate: false, error: task.error };
  }
  const local = installed.get(id);
  if (!local) return { status: 'available', progress: 0, hasUpdate: false };
  const hasUpdate = getEffectiveVersion(entry) > local.version;
  return {
    status: state.skinId === id ? 'active' : 'installed',
    progress: 100,
    hasUpdate,
    installedVersion: local.version
  };
}

export function repaintSkin() {
  if (current) rememberBase();
  const list = document.getElementById('screen-playlist');
  const offset = list.scrollTop;
  const atBottom = offset > 0 && list.scrollHeight - list.clientHeight - offset <= 1;
  const phone = document.getElementById('phone');
  const gridOnly = phone.dataset.featureLayout === 'grid';
  paintSkin(state.skinId, current, state.themeMode);
  phone.classList.toggle('music-palette', !!current?.hasPalette);
  // 纯网格的首项必须回到列表，保留唯一的详情转场锚点。
  if (gridOnly !== (phone.dataset.featureLayout === 'grid')) renderPlaylist();
  // 已触底时贴住新底部，否则抵消因卡片换行产生的浏览器自动位移。
  if (atBottom) list.scrollTop = list.scrollHeight;
  else if (list.scrollTop !== offset) list.scrollTop = offset;
  state.skinCoverRatio = current?.images.vinylTexture ? current.ratio : 1;
  document.dispatchEvent(new Event('skinpaint'));
  const locked = !!current;
  document.getElementById('ctrl-dynamic-btn').disabled = locked;
  document.getElementById('console-theme-pills').inert = locked;
  document.getElementById('console-theme-pills').style.opacity = locked ? '.5' : '';
}

function refresh() {
  document.dispatchEvent(new Event('skinchange'));
}

export async function selectSkin(id, { preview = false } = {}) {
  const entry = entries.find(e => e.id === id);
  if (!entry) return false;
  if (!preview && id !== builtin.id && !installed.has(id)) {
    return downloadSkin(id, { autoActivate: true });
  }
  const request = ++sequence;
  pending = id;
  warning = '';
  refresh();
  try {
    const skin = id === builtin.id ? null : await loadSkin(entry);
    if (request !== sequence) return false;
    if (!preview && id !== builtin.id && !installed.has(id)) return false;
    const switchingToBuiltin = id === builtin.id && current !== null;
    if (switchingToBuiltin) restoreBase();
    current = skin;
    state.skinId = id;
    state.skinName = entry.name;
    if (id !== builtin.id) missingSkinHint = null;
    repaintSkin();
    if (skin && Object.keys(skin.images).length < Object.keys(skin.assets).length) {
      warning = '部分装饰不可用，已使用默认样式';
    }
    if (!current) rememberBase();
    if (preview) return true;
    try { localStorage.setItem(storageKey, id); }
    catch { warning = '浏览器未允许保存，本次选择仅在当前页面生效'; }
    return true;
  } catch {
    if (request === sequence) warning = '无法加载皮肤，已保留当前主题。请检查资源包后重试。';
    return false;
  } finally {
    if (request === sequence) {
      pending = '';
      refresh();
    }
  }
}

export function downloadSkin(id, { autoActivate = false, isUpdate = false } = {}) {
  const entry = entries.find(e => e.id === id);
  if (!entry || id === builtin.id) return false;
  const existing = tasks.get(id);
  if (existing && (existing.status === 'downloading' || existing.status === 'installing')) return false;

  warning = '';
  const task = { status: 'downloading', progress: 0, error: '' };
  tasks.set(id, task);
  refresh();

  const stepMs = 90;
  task.timer = setInterval(async () => {
    if (tasks.get(id) !== task || task.status !== 'downloading') {
      clearInterval(task.timer);
      return;
    }
    if (simFailNext && task.progress >= 36) {
      clearInterval(task.timer);
      simFailNext = false;
      task.status = 'failed';
      task.error = '资源包校验失败（SHA-256 不匹配），请重试';
      warning = task.error;
      refresh();
      return;
    }
    task.progress = Math.min(100, task.progress + 18);
    if (task.progress < 100) {
      refresh();
      return;
    }
    clearInterval(task.timer);
    task.status = 'installing';
    refresh();

    setTimeout(async () => {
      if (tasks.get(id) !== task) return;
      installed.set(id, { version: getEffectiveVersion(entry) });
      saveInstalled();
      tasks.delete(id);
      if (missingSkinHint?.id === id) missingSkinHint = null;
      if (autoActivate || (isUpdate && state.skinId === id)) {
        await selectSkin(id);
      } else {
        refresh();
      }
    }, 180);
  }, stepMs);

  return true;
}

export function cancelDownload(id) {
  const task = tasks.get(id);
  if (!task || task.status !== 'downloading') return;
  clearInterval(task.timer);
  tasks.delete(id);
  warning = '已取消下载';
  refresh();
}

export function updateSkin(id) {
  return downloadSkin(id, { isUpdate: true });
}

export async function deleteSkin(id) {
  if (id === builtin.id) return false;
  ++sequence;
  const task = tasks.get(id);
  if (task?.timer) clearInterval(task.timer);
  tasks.delete(id);
  installed.delete(id);
  saveInstalled();
  remoteBump.delete(id);
  if (state.skinId === id) {
    await selectSkin(builtin.id);
    warning = '已移除本地皮肤并恢复默认主题';
  } else {
    warning = '已删除本地皮肤释放空间';
  }
  refresh();
  return true;
}

export function dismissMissingHint() {
  missingSkinHint = null;
  refresh();
}

export function toggleSimFail() {
  simFailNext = !simFailNext;
  refresh();
}

export function toggleSimUpdate(id = 'spring-2027') {
  if (!installed.has(id)) installed.set(id, { version: 1 });
  if (remoteBump.has(id)) remoteBump.delete(id);
  else remoteBump.set(id, 1);
  saveInstalled();
  refresh();
}

export async function simulateMissingSkin(id = 'spring-2027') {
  const entry = entries.find(e => e.id === id);
  if (!entry) return;
  ++sequence;
  installed.delete(id);
  saveInstalled();
  if (state.skinId === id) {
    await selectSkin(builtin.id);
  }
  missingSkinHint = { id: entry.id, name: entry.name };
  warning = '';
  refresh();
}

export async function initializeSkins() {
  loadInstalled();
  let saved;
  try { saved = localStorage.getItem(storageKey); } catch { /* 无存储时从默认主题开始。 */ }
  try {
    entries = await loadIndex();
    // 独立动效预览仅加载本地示例，不修改已安装列表或用户上次选择。
    if (['spring-motion','spring-settings'].includes(new URLSearchParams(location.search).get('preview'))) {
      return selectSkin('spring-2027', { preview:true });
    }
    if (saved && saved !== builtin.id) {
      const target = entries.find(e => e.id === saved);
      if (target && installed.has(saved)) {
        restoreBase();
        return selectSkin(saved);
      }
      if (target) {
        // MissingInstalledSkin：安全降级为默认主题并重置持久化字段，仅记录引导提示。
        try { localStorage.setItem(storageKey, builtin.id); } catch { /* ignore */ }
        missingSkinHint = { id: target.id, name: target.name };
      } else {
        warning = '之前的皮肤不可用，已恢复默认主题';
      }
    }
  } catch {
    warning = '皮肤目录不可用，仍可使用默认主题';
  }
  refresh();
}
