import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

// 只演示本地备份识别和确认，不访问设备文件。
function previewBackup(lx) {
  const lists = [
    { name:'我喜欢', count:6, target:' · 合并入默认收藏' },
    { name:'周末散步', count:8, target:'' },
    { name:'夜间电台', count:4, target:'' }
  ];
  const content = lx ? `
    <p class="fav-caption">将以安全合并模式导入所选歌单（同名分组去重追加，不会清空本地数据）。</p>
    ${lists.map(item => `<label class="fav-choice">
      <input type="checkbox" checked value="${item.count}">
      <span>${item.name}<small>${item.count} 首曲目${item.target}</small></span>
    </label>`).join('')}
    <p class="fav-caption">已自动跳过 1 首本地文件或不支持平台的曲目。</p>`
    : `<p class="fav-caption">已识别 XMusic 完整备份，包含 3 个收藏分组（12 首曲目）、1 个收藏歌单、4 条试听记录和应用偏好设置。</p>
      <label class="fav-choice"><input type="radio" name="restore" value="合并恢复" checked>
        <span>合并恢复<small>保留本地数据，将收藏与历史记录去重合并。</small></span></label>
      <label class="fav-choice"><input type="radio" name="restore" value="覆盖恢复">
        <span>覆盖恢复<small>用备份完全替换本地收藏、历史与偏好设置。</small></span></label>`;
  const confirm = openImportDialog(lx ? '导入洛雪歌单' : '确认恢复 XMusic 备份', content,
    lx ? '导入' : '开始恢复', () => {
      const checked = selections.filter(input => input.checked);
      state.localBackup.error = false;
      state.localBackup.notice = '';
      const message = lx
        ? `已导入洛雪歌单：${checked.length} 个歌单、${count()} 首曲目，跳过 1 首本地曲目`
        : `已${checked[0].value} XMusic 备份（3 个分组，12 首曲目）`;
      renderLocalBackupOverlay();
      showResultDialog('导入成功', message);
    });
  const selections = [...document.querySelectorAll('.import-dialog input')];
  const count = () => selections.reduce((sum, input) => sum + (input.checked ? Number(input.value) : 0), 0);
  function updateSelection() {
    confirm.disabled = count() === 0;
    confirm.textContent = `导入 (${count()} 首)`;
  }
  if (lx) {
    selections.forEach(input => input.onchange = updateSelection);
    updateSelection();
  }
}

function renderLocalBackupOverlay() {
  const el = document.getElementById('overlay-local-backup');
  el.classList.toggle('active', state.showLocalBackupOverlay);
  if (!state.showLocalBackupOverlay) return;

  const lb = state.localBackup;
  const isXMusic = lb.exportFormat === 'xmusic';
  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeLocalBackupOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin:4px 0 12px;">本地导入与导出</h2>
      <p class="webdav-notice ${lb.error ? 'error' : ''}" role="status" ${lb.notice ? '' : 'hidden'}>${lb.notice}</p>

      <div class="group-label">导出备份</div>
      <div class="settings-card" style="padding:14px;">
        <div style="display:flex;gap:8px;margin-bottom:12px;">
          <button type="button" class="search-source-option ${isXMusic ? 'active' : ''}" style="flex:1;justify-content:center;" onclick="state.localBackup.exportFormat='xmusic';renderLocalBackupOverlay()">XMusic 完整备份 (.json)</button>
          <button type="button" class="search-source-option ${!isXMusic ? 'active' : ''}" style="flex:1;justify-content:center;" onclick="state.localBackup.exportFormat='lx';renderLocalBackupOverlay()">洛雪兼容歌单 (.lxmc)</button>
        </div>
        ${isXMusic ? `
          <p class="settings-caption" style="margin:0 0 10px;">与 WebDAV 云端备份同构，包含收藏分组、收藏歌单、试听记录、显示与播放偏好及播放进度。</p>
          <div class="webdav-script-row" style="margin-bottom:12px;">
            <div class="settings-row-copy">
              <span>备份包含已导入音源脚本</span>
              <p class="settings-caption">勾选后将一并导出自定义 .js 音源脚本</p>
            </div>
            <button type="button" class="m3-switch ${lb.includeScripts ? 'on' : ''}" role="switch" aria-checked="${lb.includeScripts}" onclick="toggleSettingsSwitch(this, state.localBackup, 'includeScripts')"><span class="m3-switch-thumb" aria-hidden="true"></span></button>
          </div>
          <button type="button" class="btn-primary-pill" style="width:100%;justify-content:center;" onclick="state.localBackup.error=false;state.localBackup.notice='已导出 XMusic 完整备份：xmusic-backup.json';renderLocalBackupOverlay()">导出完整备份</button>
        ` : `
          <p class="settings-caption" style="margin:0 0 10px;">导出标准 LX Music v2 格式（.lxmc），可直接导入洛雪音乐桌面版或移动版。不支持的平台（如汽水音乐）将自动跳过。</p>
          <div class="webdav-script-row" style="margin-bottom:12px;">
            <div class="settings-row-copy">
              <span>包含试听记录（映射为试听列表）</span>
              <p class="settings-caption">默认仅导出「默认收藏」与自定义收藏分组</p>
            </div>
            <button type="button" class="m3-switch ${lb.lxIncludeHistory ? 'on' : ''}" role="switch" aria-checked="${lb.lxIncludeHistory}" onclick="toggleSettingsSwitch(this, state.localBackup, 'lxIncludeHistory')"><span class="m3-switch-thumb" aria-hidden="true"></span></button>
          </div>
          <button type="button" class="btn-primary-pill" style="width:100%;justify-content:center;" onclick="state.localBackup.error=false;state.localBackup.notice='已导出洛雪兼容歌单：xmusic-lx-playlist.lxmc';renderLocalBackupOverlay()">导出洛雪歌单</button>
        `}
      </div>

      <div class="group-label">导入恢复</div>
      <div class="settings-card" style="padding:14px;">
        <p class="settings-caption" style="margin:0 0 12px;">自动识别 XMusic 完整备份（.json）与洛雪音乐导出文件（.lxmc / .json），导入前将展示预览确认。</p>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          <button type="button" class="btn-primary-pill" style="flex:1;justify-content:center;" onclick="previewBackup(false)">选择文件导入</button>
          <button type="button" class="btn-tonal-pill" onclick="previewBackup(true)">演示导入 .lxmc</button>
          <button type="button" class="text-action-btn" onclick="showResultDialog('导入失败','无法识别备份文件，请选择有效的 .json 或 .lxmc 文件。')">演示导入失败</button>
        </div>
      </div>
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
}

function openLocalBackupOverlay() {
  state.showLocalBackupOverlay = true;
  state.localBackup.notice = '';
  state.localBackup.error = false;
  syncChromeVisibility();
  renderLocalBackupOverlay();
}

function closeLocalBackupOverlay() {
  state.showLocalBackupOverlay = false;
  syncChromeVisibility();
  renderLocalBackupOverlay();
  renderSettings();
}

registerGlobals({
  previewBackup,
  renderLocalBackupOverlay,
  openLocalBackupOverlay,
  closeLocalBackupOverlay,
});

export {
  previewBackup,
  renderLocalBackupOverlay,
  openLocalBackupOverlay,
  closeLocalBackupOverlay,
};
