import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { SOURCES } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

const sourceHealthChecks = new Map();
const sourceRuntimeReports = new Map();

function openSourceActions(id, anchorEl) {
  const source = SOURCES.find(item => item.id === id);
  if (!source) return;
  openAnchoredMenu(anchorEl, source.name, `
    <div class="track-more-list">
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openSourceDiagnostics('${id}')">${lineIcon('M3 12h4l3-8 4 16 3-8h4')}诊断与日志</button>
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openSourceUpdateAlertDialog('${id}')">${lineIcon('M12 16V4m0 0-4 4m4-4 4 4M4 20h16')}预览更新提示</button>
      <button class="track-more-item" role="menuitem" style="color:var(--color-error)" onclick="closeTrackMoreSheet();openDeleteSourceDialog('${id}')">${ICONS.trashRounded}删除脚本</button>
    </div>`);
}

function renderSourceOverlay() {
  const el = document.getElementById('overlay-source');
  el.classList.toggle('active', state.showSourceOverlay);
  if (!state.showSourceOverlay) return;

  const listHtml = !state.sourceImported
    ? `<div class="state-box source-empty-state">
        <div class="state-icon">${ICONS.sourceImport(26)}</div>
        <p class="state-title">还没有可用的音源脚本</p>
        <p class="state-desc">XMusic 不内置音源。导入兼容 LX 的自定义源脚本（.js）后，才能搜索、解析并播放歌曲。</p>
        <button type="button" class="btn-primary-pill" style="height:38px;padding:0 18px;font-size:13px;" onclick="focusSourceImport()">去导入音源</button>
        <p class="source-guide-path">支持本地文件、URL 导入或粘贴脚本</p>
      </div>`
    : SOURCES.map(s => `
      <div class="source-card ${s.active ? 'active-source' : ''}">
        <div class="source-line">
          <div class="track-meta">
            <div class="track-title">${escapeHtml(maybeLong(s.name))}</div>
            <div class="track-sub">${escapeHtml(s.version)} · ${escapeHtml(s.author)}</div>
          </div>
          <button class="icon-btn" onclick="openSourceActions('${s.id}', this)" aria-label="更多操作 · ${escapeHtml(s.name)}">${ICONS.moreVert}</button>
        </div>
        <div class="source-card-footer">
          <div class="source-caps">${s.caps.map(c => `<span class="quality-badge neutral">${escapeHtml(c)}</span>`).join('')}</div>
          ${s.active ? sourceLoadStatusHtml(s) : `<button class="btn-tonal-pill" onclick="activateSource('${s.id}')">启用</button>`}
        </div>
      </div>
    `).join('');

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeSourceOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin-top:4px;">自定义音源</h2>
      <p class="settings-caption">支持导入 LX 自定义源脚本，脚本在本地沙箱中运行。</p>
      <div class="import-actions">
        <button class="import-tile" onclick="previewLocalScript()">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="var(--color-primary)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7a2.5 2.5 0 0 1 2.5-2.5h3.2l1.8 2h6A2.5 2.5 0 0 1 20 9v8a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4 17V7z"/></svg>
          <span>本地文件</span>
        </button>
        <button class="import-tile" onclick="openUrlImportDialog()">
            ${ICONS.importLink(22)}
          <span>URL 导入</span>
        </button>
        <button class="import-tile" onclick="openPasteImportDialog()">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="var(--color-primary)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8.5 8L4.5 12l4 4M15.5 8l4 4-4 4M13 6l-2 12"/></svg>
          <span>粘贴脚本</span>
        </button>
      </div>
      <div style="font-size:13px;font-weight:600;color:var(--color-on-surface-variant);margin-bottom:10px;">已导入脚本 (${state.sourceImported ? SOURCES.length : 0})</div>
      ${listHtml}
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
}

function previewLocalScript() {
  openImportDialog('从本地文件导入', '<p class="fav-caption">示例音源.js · 仅演示文件选择后的确认步骤，不读取或运行脚本。</p>',
    '导入并启用', () => activateDemoScript('file', '本地文件音源'));
}

function openSourceUpdateAlertDialog(sourceId) {
  const target = SOURCES.find(s => s.id === sourceId);
  if (!target) return;
  const card = document.getElementById('dialog-card');
  const demoLog = '1. 修复部分平台解析失效问题\n2. 优化高音质链接获取稳定性';
  const demoUrl = 'https://example.com/lx-source-release';
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="source-update-alert-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <h3 id="source-update-alert-title" class="settings-dialog-title">音源更新提示</h3>
      <p class="settings-caption" style="margin-bottom:8px;">来自「${escapeHtml(target.name)}」</p>
      <div class="settings-caption" style="max-height:180px;overflow:auto;white-space:pre-wrap;line-height:1.5;margin-bottom:8px;">${escapeHtml(demoLog)}</div>
      <p class="settings-caption" style="font-size:12px;opacity:.78;word-break:break-all;">更新地址：${escapeHtml(demoUrl)}</p>
      <div class="settings-dialog-actions">
        <button type="button" class="settings-dialog-action" onclick="closeDialog()">稍后</button>
        <button type="button" class="settings-dialog-action" id="confirm-open-source-update-btn">前往查看</button>
      </div>
    </div>`;
  card.querySelector('#confirm-open-source-update-btn').onclick = () => {
    closeDialog();
    showProtoToast('已打开更新链接');
  };
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function openDeleteSourceDialog(sourceId) {
  const target = SOURCES.find(s => s.id === sourceId);
  if (!target) return;
  const card = document.getElementById('dialog-card');
  const activeHint = target.active ? '该脚本当前正在使用，删除后将停止解析新曲目。' : '删除后需重新导入才能再次使用。';
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="delete-source-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <h3 id="delete-source-title" class="settings-dialog-title">删除音源脚本？</h3>
      <p class="settings-caption">将永久移除「${target.name}」。${activeHint}</p>
      <div class="settings-dialog-actions">
        <button type="button" class="settings-dialog-action" onclick="closeDialog()">取消</button>
        <button type="button" class="settings-dialog-action danger" id="confirm-delete-source-btn">删除</button>
      </div>
    </div>`;
  card.querySelector('#confirm-delete-source-btn').onclick = () => {
    const idx = SOURCES.findIndex(s => s.id === sourceId);
    if (idx >= 0) SOURCES.splice(idx, 1);
    if (SOURCES.length === 0) state.sourceImported = false;
    closeDialog();
    renderSourceOverlay();
  };
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function sampleSourceRuntime(mode) {
  if (mode === 'failed') {
    return { initialization: '初始化失败 · 24 毫秒', parse: '未执行', failed: 'initialization' };
  }
  if (mode === 'resolve-timeout') {
    return { initialization: '加载成功 · 32 毫秒', parse: '超时 · 15000 毫秒', failed: 'parse' };
  }
  if (mode === 'loading') return { initialization: '加载中', parse: '未执行' };
  return { initialization: '加载成功 · 32 毫秒', parse: '未执行' };
}

function sourceLoadStatusHtml(source) {
  if (!source.active) return '<span class="source-load-status">未加载</span>';
  if (state.sourceLoading) return '<span class="source-load-status">加载中</span>';
  if (state.sourceInitFailed) return '<span class="source-load-status failed">初始化失败</span>';
  return '<span class="source-load-status ready">已启用</span>';
}

function openSourceDiagnostics(id) {
  const source = SOURCES.find(item => item.id === id);
  if (!source || !state.sourceImported) return;
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <section class="source-diagnostics" data-source-id="${id}" role="dialog" aria-modal="true" aria-labelledby="source-diagnostics-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <div class="source-diagnostics-header">
        <h3 id="source-diagnostics-title">诊断与日志</h3>
        <button class="icon-btn" type="button" onclick="closeDialog()" aria-label="关闭诊断">${ICONS.closeRounded}</button>
      </div>
      <p class="settings-caption">${source.name} · ${source.version}</p>
      <div class="source-card-footer">${sourceLoadStatusHtml(source)}</div>
      <section class="source-diagnostics-section" aria-live="polite">
        <h4>最近一次运行</h4>
        <div class="source-runtime-results"></div>
      </section>
      <section class="source-diagnostics-section">
        <h4>健康检查</h4>
        <div class="source-diagnostics-results" role="status" aria-live="polite"></div>
        <button class="btn-primary-pill source-check-button" type="button" onclick="runSourceHealthCheck('${id}')">开始检查</button>
      </section>
      <section class="source-diagnostics-section">
        <h4>最近报错</h4>
        <div class="source-error-log"></div>
      </section>
    </section>`;
  document.getElementById('dialog-scrim').classList.add('active');
  renderSourceDiagnostics(source);
  card.querySelector('.source-diagnostics-header button').focus();
}

function renderSourceDiagnostics(source) {
  const panel = document.querySelector(`#dialog-scrim.active .source-diagnostics[data-source-id="${source.id}"]`);
  if (!panel) return;
  const check = sourceHealthChecks.get(source.id);
  const runtime = sourceRuntimeReports.get(source.id);
  panel.querySelector('.source-runtime-results').innerHTML = runtime
    ? `<ul class="source-check-list">
        <li><span>脚本初始化</span><strong class="${runtime.failed === 'initialization' ? 'source-check-failed' : ''}">${runtime.initialization}</strong></li>
        <li><span>播放地址解析</span><strong class="${runtime.failed === 'parse' ? 'source-check-failed' : ''}">${runtime.parse}</strong></li>
      </ul>`
    : '<p class="settings-caption">尚未运行</p>';
  const result = panel.querySelector('.source-diagnostics-results');
  if (check?.status === 'running') {
    result.textContent = '检查中…';
  } else if (check) {
    const failed = check.status === 'failed';
    const timedOut = check.status === 'timeout';
    result.innerHTML = `<ul class="source-check-list">
      <li><span>脚本初始化</span><strong class="${failed ? 'source-check-failed' : ''}">${failed ? '失败' : '通过'}</strong></li>
      <li><span>网络连通性</span><strong class="${timedOut ? 'source-check-failed' : ''}">${failed ? '未执行' : timedOut ? '超时 · 15 秒' : '可用 · 186 毫秒'}</strong></li>
    </ul>`;
  } else {
    result.innerHTML = '<p class="settings-caption" style="margin-top:6px;">尚未检查</p>';
  }
  const button = panel.querySelector('.source-check-button');
  button.disabled = check?.status === 'running' || (source.active && state.sourceLoading);
  button.textContent = check?.status === 'running' ? '检查中…' : check ? '重新检查' : '开始检查';

  const log = panel.querySelector('.source-error-log');
  const runtimeError = runtime?.failed === 'initialization'
    ? ['运行 · 脚本初始化', '示例脚本语法错误', 'ScriptInitError: 示例脚本语法错误\n    at init (source-demo.js:12:5)']
    : runtime?.failed === 'parse' ? ['运行 · 播放地址解析', '解析播放地址超时（15000ms）', '暂无堆栈信息'] : null;
  const checkError = check?.lastError === 'failed'
    ? ['健康检查 · 初始化', '示例脚本语法错误', '暂无堆栈信息']
    : check?.lastError === 'timeout' ? ['健康检查 · 连通性', '网络请求超时', '暂无堆栈信息'] : null;
  const errors = [runtimeError, checkError].filter(Boolean);
  const signature = JSON.stringify(errors);
  if (log.dataset.failure === signature) return;
  log.dataset.failure = signature;
  log.innerHTML = errors.length ? errors.map(([stage, message, stack]) =>
    `<details><summary><span>${stage}</span><small>${message}</small></summary><pre>${stack}</pre></details>`
  ).join('') : '<p class="settings-caption">暂无报错</p>';
}

function runSourceHealthCheck(id) {
  const source = SOURCES.find(item => item.id === id);
  const previous = sourceHealthChecks.get(id);
  if (!source || !state.sourceImported || previous?.status === 'running' || (source.active && state.sourceLoading)) return;
  const expectedStatus = source.active && state.sourceInitFailed ? 'failed' : id === 's2' ? 'timeout' : 'passed';
  const check = { status: 'running', lastError: previous?.lastError };
  sourceHealthChecks.set(id, check);
  renderSourceDiagnostics(source);
  // HTML 只演示检查过程，使用本地样例结果。
  setTimeout(() => {
    if (sourceHealthChecks.get(id) !== check) return;
    check.status = expectedStatus;
    check.lastError = expectedStatus === 'passed' ? undefined : expectedStatus;
    renderSourceDiagnostics(source);
  }, 700);
}

function openSourceOverlay() { state.showSourceOverlay = true; syncChromeVisibility(); renderSourceOverlay(); }
function closeSourceOverlay() { state.showSourceOverlay = false; syncChromeVisibility(); renderSourceOverlay(); }

function openUrlImportDialog() { openScriptImport('url'); }
function openPasteImportDialog() { openScriptImport('paste'); }

// 仅使用固定样例，不读取本地文件、不保存用户输入。
function activateDemoScript(kind, name) {
  const id = 'demo-' + kind;
  if (!SOURCES.some(item => item.id === id)) {
    SOURCES.unshift({ id, name, author:'本地演示', version:'v1.0', caps:['LX'], active:false });
  }
  closeDialog();
  state.sourceImported = true;
  setPlaybackError(null);
  activateSource(id);
  document.querySelectorAll('[data-ctrl="source"]').forEach(b => b.classList.toggle('active', b.dataset.val === 'ok'));
  showProtoToast('音源已导入并启用');
}

function openScriptImport(kind) {
  const url = kind === 'url';
  const title = url ? '从 URL 导入音源脚本' : '粘贴音源 JS 代码';
  const field = url
    ? '<input class="search-input" type="url" required pattern="https?://.+" aria-label="脚本直链 (http/https)" placeholder="脚本直链 (http/https)">'
    : '<textarea class="search-input" required aria-label="粘贴完整 LX 自定义源脚本" placeholder="粘贴完整 LX 自定义源脚本"></textarea>';
  const confirm = openImportDialog(title, `
    <p class="fav-caption">仅演示导入流程，不下载或执行脚本。</p>
    ${field}<div role="alert" hidden></div>`, '导入并启用', () => {
    if (!input.checkValidity()) {
      error.textContent = '请填写有效的 HTTP 或 HTTPS 脚本直链';
      error.hidden = false;
      return;
    }
    activateDemoScript(kind, url ? 'URL 导入音源' : '粘贴导入音源');
  });
  const input = document.querySelector('.import-dialog .search-input');
  const error = document.querySelector('.import-dialog [role=alert]');
  confirm.disabled = true;
  input.oninput = () => {
    confirm.disabled = !input.value.trim();
    error.hidden = true;
  };
}

registerGlobals({
  sourceHealthChecks,
  sourceRuntimeReports,
  openSourceActions,
  renderSourceOverlay,
  previewLocalScript,
  openSourceUpdateAlertDialog,
  openDeleteSourceDialog,
  sampleSourceRuntime,
  sourceLoadStatusHtml,
  openSourceDiagnostics,
  renderSourceDiagnostics,
  runSourceHealthCheck,
  openSourceOverlay,
  closeSourceOverlay,
  openUrlImportDialog,
  openPasteImportDialog,
  activateDemoScript,
  openScriptImport,
});

export {
  sourceHealthChecks,
  sourceRuntimeReports,
  openSourceActions,
  renderSourceOverlay,
  previewLocalScript,
  openSourceUpdateAlertDialog,
  openDeleteSourceDialog,
  sampleSourceRuntime,
  sourceLoadStatusHtml,
  openSourceDiagnostics,
  renderSourceDiagnostics,
  runSourceHealthCheck,
  openSourceOverlay,
  closeSourceOverlay,
  openUrlImportDialog,
  openPasteImportDialog,
  activateDemoScript,
  openScriptImport,
};
