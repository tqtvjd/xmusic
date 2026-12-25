import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { COVER_GRADIENTS, TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

/* ============================================================
   外部平台歌单链接 / ID 导入弹窗（原型演示）
   ============================================================ */
const EXTERNAL_IMPORT_PLATFORMS = [
  { id: 'auto', label: '自动识别' },
  { id: 'wy', label: '小云音乐' },
  { id: 'tx', label: '小企音乐' },
  { id: 'kw', label: '小蜗音乐' },
  { id: 'kg', label: '小枸音乐' },
  { id: 'mg', label: '小咪音乐' }
];
let importPlaylistStep = 'input'; // input | preview
let importPlaylistInput = '';
let importPlaylistPlatform = 'auto';
let importPlaylistPreview = null;
let importPlaylistGroupName = '';
let playlistParseTimer;

function setImportPlaylistGroupName(val) {
  importPlaylistGroupName = val;
}

function setImportPlaylistStep(step) {
  importPlaylistStep = step;
  renderImportPlaylistDialog();
}

function clearImportPlaylistInput() {
  importPlaylistInput = '';
  renderImportPlaylistDialog();
}

function setImportPlaylistPlatform(platformId) {
  importPlaylistPlatform = platformId;
  renderImportPlaylistDialog();
}

function detectExternalPlaylist(raw) {
  const text = (raw || '').trim();
  if (!text) return null;
  const wyMatch = text.match(/(?:music\.163\.com|163cn\.tv)[^\s]*?[?&]id=(\d+)/i) || text.match(/music\.163\.com\/playlist\/(\d+)/i);
  if (wyMatch) return { platform: 'wy', platformName: '小云音乐', listId: wyMatch[1] };
  const txMatch = text.match(/y\.qq\.com[^\s]*?(?:details\/|playlist\/|[?&]id=)(\d+)/i);
  if (txMatch) return { platform: 'tx', platformName: '小企音乐', listId: txMatch[1] };
  const kwMatch = text.match(/kuwo\.cn\/playlist_detail\/(\d+)/i);
  if (kwMatch) return { platform: 'kw', platformName: '小蜗音乐', listId: kwMatch[1] };
  const kgMatch = text.match(/kugou\.com[^\s]*?(?:special\/single\/|collection\/|gcid=)(\w+)/i);
  if (kgMatch) return { platform: 'kg', platformName: '小枸音乐', listId: kgMatch[1] };
  const mgMatch = text.match(/music\.migu\.cn[^\s]*?playlist\/(\d+)/i);
  if (mgMatch) return { platform: 'mg', platformName: '小咪音乐', listId: mgMatch[1] };
  if (/^\d{5,20}$/.test(text)) {
    const manual = importPlaylistPlatform === 'auto' ? null : EXTERNAL_IMPORT_PLATFORMS.find(p => p.id === importPlaylistPlatform);
    return { platform: manual ? manual.id : null, platformName: manual ? manual.label : null, listId: text, isRawId: true };
  }
  return null;
}

function openImportPlaylistDialog() {
  clearTimeout(playlistParseTimer);
  importPlaylistStep = 'input';
  importPlaylistInput = '';
  importPlaylistPlatform = 'auto';
  importPlaylistPreview = null;
  importPlaylistGroupName = '';
  renderImportPlaylistDialog();
  document.getElementById('import-playlist-scrim')?.classList.add('active');
}

function closeImportPlaylistDialog() {
  clearTimeout(playlistParseTimer);
  document.getElementById('import-playlist-scrim')?.classList.remove('active');
}

function fillSamplePlaylistLink(kind) {
  if (kind === 'tx') {
    importPlaylistInput = '分享歌单「华语经典深夜电台」https://y.qq.com/n/ryqq/playlist/7812345678';
  } else {
    importPlaylistInput = '分享创建的歌单「通勤循环 · 华语精选」https://music.163.com/playlist?id=24381616';
  }
  importPlaylistPlatform = 'auto';
  renderImportPlaylistDialog();
}

function parseExternalPlaylistInput() {
  if (importPlaylistStep === 'parsing') return;
  importPlaylistStep = 'parsing';
  renderImportPlaylistDialog();
  playlistParseTimer = setTimeout(finishPlaylistParse, 850);
}

function finishPlaylistParse() {
  importPlaylistStep = 'input';
  const detected = detectExternalPlaylist(importPlaylistInput);
  if (!detected) {
    renderImportPlaylistDialog();
    showResultDialog('导入失败', '未能识别有效的公开歌单链接或 ID，请检查后重试');
    return;
  }
  const resolvedPlatformId = importPlaylistPlatform !== 'auto' ? importPlaylistPlatform : detected.platform;
  if (!resolvedPlatformId) {
    renderImportPlaylistDialog();
    showResultDialog('导入失败', '检测到纯歌单 ID，请在下方选择对应的来源平台');
    return;
  }
  const platformObj = EXTERNAL_IMPORT_PLATFORMS.find(p => p.id === resolvedPlatformId) || { id: 'wy', label: '小云音乐' };
  const titleMatch = importPlaylistInput.match(/「([^」]+)」/);
  const name = titleMatch ? titleMatch[1] : `${platformObj.label}导入歌单 #${detected.listId.slice(-4)}`;
  importPlaylistPreview = {
    platformId: platformObj.id,
    platformName: platformObj.label,
    listId: detected.listId,
    name,
    author: '公开分享歌单',
    grad: resolvedPlatformId === 'tx' ? 2 : 0,
    tracks: [...TRACKS]
  };
  importPlaylistGroupName = name;
  importPlaylistStep = 'preview';
  renderImportPlaylistDialog();
}

function confirmImportExternalPlaylist() {
  if (!importPlaylistPreview) return;
  const targetName = (importPlaylistGroupName || '').trim() || importPlaylistPreview.name;
  const created = createFavoriteCategory(targetName);
  if (!created) return;
  created.trackIds = importPlaylistPreview.tracks.map(t => t.id);
  state.selectedFavCategoryId = created.id;
  state.favTab = 'tracks';
  syncFavoriteIdsFromCategories();
  closeImportPlaylistDialog();
  renderAll();
  showResultDialog('导入成功', `已导入歌单「${created.name}」（${created.trackIds.length} 首）`);
}

function renderImportPlaylistDialog() {
  const sheet = document.getElementById('import-playlist-sheet');
  if (!sheet) return;
  if (importPlaylistStep === 'parsing') {
    sheet.innerHTML = `<h3 style="margin:0">导入外部歌单</h3>
      <div class="import-progress" role="status">解析中…</div>
      <div class="fav-actions"><button class="text-action-btn" onclick="closeImportPlaylistDialog()">取消</button></div>`;
    return;
  }
  if (importPlaylistStep === 'preview' && importPlaylistPreview) {
    const p = importPlaylistPreview;
    const previewTracks = p.tracks.slice(0, 4);
    const remainCount = Math.max(0, p.tracks.length - previewTracks.length);
    sheet.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <h3 style="margin:0;font-size:18px;font-weight:700;">确认导入歌单</h3>
        <button class="icon-btn" style="width:32px;height:32px;" onclick="closeImportPlaylistDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
      </div>
      <div class="import-preview-card">
        <div class="cover" style="width:52px;height:52px;border-radius:12px;flex-shrink:0;background:${COVER_GRADIENTS[p.grad % COVER_GRADIENTS.length]};display:flex;align-items:center;justify-content:center;color:#fff;font-size:18px;font-weight:700;">♪</div>
        <div style="flex:1;min-width:0;">
          <div style="font-size:14px;font-weight:700;color:var(--color-on-surface);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(p.name)}</div>
          <div style="display:flex;align-items:center;gap:6px;margin-top:4px;">
            <span class="source-platform-badge">${p.platformName}</span>
            <span style="font-size:12px;color:var(--color-on-surface-variant);">共 ${p.tracks.length} 首歌曲</span>
          </div>
        </div>
      </div>
      <div class="import-preview-tracks">
        ${previewTracks.map((t, idx) => `
          <div class="import-preview-track-item">
            <span style="width:16px;color:var(--color-on-surface-variant);opacity:0.65;flex-shrink:0;">${idx + 1}</span>
            <span style="font-weight:600;color:var(--color-on-surface);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${t.name}</span>
            <span style="color:var(--color-on-surface-variant);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;flex-shrink:1;">- ${t.artist}</span>
          </div>
        `).join('')}
        ${remainCount > 0 ? `<div style="font-size:11px;color:var(--color-on-surface-variant);opacity:0.78;padding-top:2px;">以及其余 ${remainCount} 首歌曲…</div>` : ''}
      </div>
      <div style="margin-bottom:14px;">
        <div style="font-size:12px;font-weight:600;color:var(--color-on-surface-variant);margin-bottom:6px;">导入后的收藏分组名称</div>
        <input class="import-input-single" type="text" value="${escapeHtml(importPlaylistGroupName)}" placeholder="输入收藏分组名称" oninput="setImportPlaylistGroupName(this.value)" />
      </div>
      <div style="display:flex;justify-content:flex-end;gap:8px;">
        <button class="btn-tonal-pill" style="height:38px;padding:0 16px;" onclick="setImportPlaylistStep('input')">上一步</button>
        <button class="btn-primary-pill" style="height:38px;padding:0 18px;" onclick="confirmImportExternalPlaylist()">导入为分组 (${p.tracks.length}首)</button>
      </div>
    `;
    return;
  }

  sheet.innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">导入外部歌单</h3>
      <button class="icon-btn" style="width:32px;height:32px;" onclick="closeImportPlaylistDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <p style="margin:6px 0 10px;font-size:12px;line-height:1.45;color:var(--color-on-surface-variant);">粘贴小云音乐、小企音乐、小蜗音乐、小枸音乐、小咪音乐、小汽音乐的公开歌单分享文案、链接或纯歌单 ID</p>
    <textarea class="import-playlist-textarea" placeholder="例如：分享歌单「通勤循环」https://music.163.com/playlist?id=24381616" oninput="updatePlaylistText(this)">${escapeHtml(importPlaylistInput)}</textarea>
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-top:8px;">
      <div class="playlist-hints" style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">${playlistHintsHtml()}</div>
      <button type="button" class="source-filter-chip clear-link" ${importPlaylistInput ? '' : 'hidden'} onclick="clearImportPlaylistInput()">清空</button>
    </div>
    <div class="source-filter-row" style="margin-top:4px;">
      ${EXTERNAL_IMPORT_PLATFORMS.map(p => `
        <button class="source-filter-chip ${importPlaylistPlatform === p.id ? 'active' : ''}" onclick="setImportPlaylistPlatform('${p.id}')">${p.label}</button>
      `).join('')}
    </div>
    <div style="display:flex;justify-content:flex-end;gap:8px;margin-top:14px;">
      <button class="btn-tonal-pill" style="height:38px;padding:0 18px;" onclick="closeImportPlaylistDialog()">取消</button>
      <button class="btn-primary-pill" style="height:38px;padding:0 20px;" ${importPlaylistInput.trim() ? '' : 'disabled'} onclick="parseExternalPlaylistInput()">解析歌单</button>
    </div>
  `;
}

function playlistHintsHtml() {
  const platform = detectExternalPlaylist(importPlaylistInput)?.platformName;
  return platform
    ? `<span class="import-detect-pill">${ICONS.check} 已识别：${escapeHtml(platform)}</span>`
    : `<button type="button" class="source-filter-chip" onclick="fillSamplePlaylistLink('wy')">示例：小云歌单</button>
       <button type="button" class="source-filter-chip" onclick="fillSamplePlaylistLink('tx')">示例：小企歌单</button>`;
}

function updatePlaylistText(input) {
  importPlaylistInput = input.value;
  const sheet = document.getElementById('import-playlist-sheet');
  sheet.querySelector('.playlist-hints').innerHTML = playlistHintsHtml();
  sheet.querySelector('.clear-link').hidden = !importPlaylistInput;
  sheet.querySelector('.btn-primary-pill').disabled = !importPlaylistInput.trim();
}

registerGlobals({
  setImportPlaylistGroupName,
  setImportPlaylistStep,
  clearImportPlaylistInput,
  setImportPlaylistPlatform,
  detectExternalPlaylist,
  openImportPlaylistDialog,
  closeImportPlaylistDialog,
  fillSamplePlaylistLink,
  parseExternalPlaylistInput,
  finishPlaylistParse,
  confirmImportExternalPlaylist,
  renderImportPlaylistDialog,
  playlistHintsHtml,
  updatePlaylistText,
});

export {
  EXTERNAL_IMPORT_PLATFORMS,
  setImportPlaylistGroupName,
  setImportPlaylistStep,
  clearImportPlaylistInput,
  setImportPlaylistPlatform,
  detectExternalPlaylist,
  openImportPlaylistDialog,
  closeImportPlaylistDialog,
  fillSamplePlaylistLink,
  parseExternalPlaylistInput,
  finishPlaylistParse,
  confirmImportExternalPlaylist,
  renderImportPlaylistDialog,
  playlistHintsHtml,
  updatePlaylistText,
};
