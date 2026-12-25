import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { WEBDAV_RESTORE_MODES } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

function renderWebDavOverlay() {
  const el = document.getElementById('overlay-webdav');
  el.classList.toggle('active', state.showWebDavOverlay);
  if (!state.showWebDavOverlay) return;

  const { includeScripts } = state.webDav;
  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeWebDavOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <div class="sync-title">
        <h2 class="page-title">WebDAV 同步</h2>
        <span id="dav-state" class="source-load-status" role="status"></span>
      </div>
      <p class="webdav-notice" role="status" hidden></p>
      <div class="webdav-notice error" id="webdav-credential-recovery" ${state.webDavCredentialsUnavailable ? '' : 'hidden'}>
        <p role="status">WebDAV 凭据无法读取，请重新输入用户名与密码。服务器地址和远程备份目录已保留。</p>
        <button id="webdav-save-credentials" onclick="restoreWebDavCredentials()"><span class="btn-tonal-pill">保存凭据</span></button>
      </div>
      <div class="settings-card">
        <fieldset class="webdav-form" aria-label="WebDAV 服务器配置" ${state.webDavBusy ? 'disabled' : ''}>
          <strong>服务器与账户</strong>
          <div class="webdav-field">
            <input id="webdav-server" name="serverUrl" type="url" placeholder="https://example.com/dav/" autocomplete="off" />
            <label for="webdav-server">服务器地址</label>
          </div>
          <div class="webdav-field">
            <input id="webdav-username" name="username" type="text" autocomplete="off" />
            <label for="webdav-username">用户名</label>
          </div>
          <div class="webdav-field">
            <input id="webdav-password" name="password" type="password" autocomplete="off" />
            <label for="webdav-password">密码 / 应用专用密码</label>
            <button type="button" class="icon-btn" onclick="toggleWebDavPassword(this)"></button>
          </div>
        </fieldset>
      </div>
      <div class="settings-card">
        <fieldset class="webdav-form" aria-label="备份选项">
          <strong>备份选项</strong>
          <div class="webdav-field">
            <input id="webdav-directory" name="remoteDir" type="text" placeholder="/XMusic" autocomplete="off" />
            <label for="webdav-directory">远程备份目录</label>
          </div>
          <div class="webdav-script-row">
            <div class="settings-row-copy">
              <span id="webdav-scripts-label">备份包含已导入音源脚本</span>
              <p class="settings-caption" id="webdav-scripts-description">勾选后将同步自定义 .js 音源元数据（不含密码）</p>
            </div>
            <button type="button" class="m3-switch ${includeScripts ? 'on' : ''}" role="switch" aria-labelledby="webdav-scripts-label" aria-describedby="webdav-scripts-description" aria-checked="${includeScripts}" onclick="toggleSettingsSwitch(this, state.webDav, 'includeScripts')"><span class="m3-switch-thumb" aria-hidden="true"></span></button>
          </div>
        </fieldset>
      </div>
      <div class="webdav-actions">
        <button class="btn-primary-pill webdav-outlined" onclick="simulateWebDav('配置成功，WebDAV 服务器可用')">测试连接</button>
        <button class="btn-primary-pill" onclick="simulateWebDav('备份成功，已同步收藏、偏好与进度到云端')">${ICONS.cloud('M12 16v-6m-2.5 2.5L12 10l2.5 2.5', 18)}立即备份</button>
        <button class="btn-primary-pill webdav-outlined" onclick="openWebDavRestoreDialog()">${ICONS.cloud('M12 10v6m-2.5-2.5L12 16l2.5-2.5', 18)}从云端恢复</button>
      </div>
      <p class="settings-caption">备份文件将保存在远程目录下的 xmusic-backup.json，包含收藏分组、试听记录、显示与播放偏好、最近播放进度。账号密码仅保存在本地，不会上传到云端。</p>
      <div class="detail-scroll-spacer"></div>
    </div>
  `;

  el.querySelectorAll('input').forEach(input => {
    input.value = state.webDav[input.name];
    input.addEventListener('input', () => {
      state.webDav[input.name] = input.value;
      state.webDavNotice = '';
      state.webDavError = false;
      updateWebDavFeedback();
    });
  });
  setWebDavPasswordVisibility(el.querySelector('.webdav-field .icon-btn'));
  updateWebDavFeedback();
}

function openWebDavOverlay() {
  state.showWebDavOverlay = true;
  state.webDavNotice = '';
  state.webDavError = false;
  syncChromeVisibility();
  renderWebDavOverlay();
}

function closeWebDavOverlay() {
  state.showWebDavOverlay = false;
  state.webDavPasswordVisible = false;
  syncChromeVisibility();
  renderWebDavOverlay();
  renderSettings();
}

function isWebDavConfigured() {
  return Boolean(!state.webDavCredentialsUnavailable && state.webDav.serverUrl.trim() && state.webDav.username.trim());
}

function previewWebDavCredentialRecovery() {
  Object.assign(state.webDav, {
    serverUrl: 'https://example.invalid/dav/',
    remoteDir: '/XMusic',
    username: '',
    password: ''
  });
  state.webDavCredentialsUnavailable = true;
  state.webDavNotice = '';
  state.webDavError = false;
  jumpTo('webdav');
}

function restoreWebDavCredentials() {
  if (!state.webDav.username.trim()) return;
  state.webDavCredentialsUnavailable = false;
  document.getElementById('webdav-credential-recovery').hidden = true;
  updateWebDavFeedback();
}

function setWebDavPasswordVisibility(button) {
  const visible = state.webDavPasswordVisible;
  document.getElementById('webdav-password').type = visible ? 'text' : 'password';
  button.setAttribute('aria-label', visible ? '隐藏密码' : '显示密码');
  button.innerHTML = ICONS.visibility(visible);
}

function toggleWebDavPassword(button) {
  state.webDavPasswordVisible = !state.webDavPasswordVisible;
  setWebDavPasswordVisibility(button);
}

function updateWebDavFeedback() {
  const el = document.getElementById('overlay-webdav');
  const notice = el.querySelector('.webdav-notice');
  notice.textContent = state.webDavNotice;
  notice.hidden = !state.webDavNotice || state.webDavNotice.startsWith('模拟结果');
  notice.classList.toggle('error', state.webDavError);
  el.querySelectorAll('.webdav-form').forEach(group => group.disabled = state.webDavBusy);
  const status = el.querySelector('#dav-state');
  const ready = state.webDavNotice.startsWith('模拟结果');
  status.textContent = state.webDavCredentialsUnavailable ? '需验证' : state.webDavBusy ? '连接中'
    : ready ? '已连接' : isWebDavConfigured() ? '待测试' : '未配置';
  status.classList.toggle('ready', ready);
  status.classList.toggle('failed', state.webDavCredentialsUnavailable || state.webDavError);
  el.querySelector('#webdav-save-credentials').disabled = !state.webDav.username.trim();
  el.querySelectorAll('.webdav-actions button').forEach(button => {
    button.disabled = state.webDavBusy || state.webDavCredentialsUnavailable;
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

function simulateWebDav(successMessage, confirmed = false) {
  if (state.webDavBusy) return;
  if (!confirmed && isWebDavConfigured() && /^http:\/\//i.test(state.webDav.serverUrl.trim())) {
    openWebDavHttpDialog(successMessage);
    return;
  }
  state.webDavError = !isWebDavConfigured();
  state.webDavNotice = state.webDavError ? '请先填写 WebDAV 服务器地址和用户名' : '正在处理…';
  state.webDavBusy = !state.webDavError;
  updateWebDavFeedback();
  document.querySelector('#overlay-webdav .overlay-scroll').scrollTop = 0;
  if (state.webDavError) return;

  // 原型仅预览反馈，不发起请求或保存凭据。
  setTimeout(() => {
    state.webDavBusy = false;
    state.webDavNotice = `模拟结果 · ${successMessage}`;
    if (state.showWebDavOverlay) {
      updateWebDavFeedback();
      const [title, detail] = successMessage.split('，');
      showResultDialog(detail ? title : '从云端恢复成功', detail || successMessage);
    }
  }, 450);
}

function openWebDavHttpDialog(successMessage) {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="webdav-http-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <h3 id="webdav-http-title" class="settings-dialog-title">使用 HTTP 连接？</h3>
      <p class="settings-caption">HTTP 不加密。继续后，WebDAV 用户名、密码和备份数据可能在传输途中被读取。服务器支持 HTTPS 时，请先修改地址。</p>
      <div class="settings-dialog-actions">
        <button class="settings-dialog-action" onclick="closeDialog()">取消</button>
        <button class="settings-dialog-action" id="webdav-http-confirm">继续连接</button>
      </div>
    </div>`;
  card.querySelector('#webdav-http-confirm').onclick = () => {
    closeDialog();
    simulateWebDav(successMessage, true);
  };
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function openWebDavRestoreDialog() {
  showSettingsDialog('选择恢复模式', `
    <form onsubmit="event.preventDefault(); closeDialog(); simulateWebDav('恢复成功（' + this.elements.restoreMode.value + '）')">
      ${WEBDAV_RESTORE_MODES.map(([name, description], index) => `
        <label class="settings-dialog-option">
          <input type="radio" name="restoreMode" value="${name}" ${index === 0 ? 'checked' : ''} />
          <span>${name}<span class="settings-caption" style="display:block;">${description}</span></span>
        </label>
      `).join('')}
      <div class="settings-dialog-actions">
        <button type="button" class="settings-dialog-action" onclick="closeDialog()">取消</button>
        <button type="submit" class="settings-dialog-action">开始恢复</button>
      </div>
    </form>
  `);
}

registerGlobals({
  renderWebDavOverlay,
  openWebDavOverlay,
  closeWebDavOverlay,
  isWebDavConfigured,
  previewWebDavCredentialRecovery,
  restoreWebDavCredentials,
  setWebDavPasswordVisibility,
  toggleWebDavPassword,
  updateWebDavFeedback,
  simulateWebDav,
  openWebDavHttpDialog,
  openWebDavRestoreDialog,
});

export {
  renderWebDavOverlay,
  openWebDavOverlay,
  closeWebDavOverlay,
  isWebDavConfigured,
  previewWebDavCredentialRecovery,
  restoreWebDavCredentials,
  setWebDavPasswordVisibility,
  toggleWebDavPassword,
  updateWebDavFeedback,
  simulateWebDav,
  openWebDavHttpDialog,
  openWebDavRestoreDialog,
};
