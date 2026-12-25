import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { AGREEMENT_META } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

function renderFirstLaunch() {
  const el = document.getElementById('first-launch');
  el.classList.toggle('active', state.firstLaunchVisible);
  if (!state.firstLaunchVisible) return;

  if (state.agreementRejected) {
    el.innerHTML = `
      <div class="agreement-exit">
        ${getLogoSvg('vinyl-wave', 64)}
        <div class="agreement-exit-title">已退出 XMusic</div>
        <div class="agreement-exit-desc">您未同意《用户许可协议与免责声明》，应用无法继续使用。</div>
        <button type="button" class="agreement-primary-btn" style="width:100%;max-width:300px;margin-top:10px;" onclick="reopenAgreement()">重新阅读协议</button>
      </div>
    `;
    return;
  }

  el.innerHTML = `
    <div class="agreement-hero">
      ${getLogoSvg('vinyl-wave', 56)}
      <div class="agreement-app-name">XMusic</div>
      <div class="agreement-title">用户许可协议与免责声明</div>
      <div class="agreement-sub">首次使用前请完整阅读以下条款。同意后方可使用本软件。</div>
    </div>
    <div class="agreement-scroll">
      <div class="agreement-doc">${agreementDocumentHtml()}</div>
    </div>
    <div class="first-launch-actions">
      <button type="button" class="agreement-primary-btn" onclick="acceptAgreement()">同意并继续</button>
      <button type="button" class="agreement-text-btn" onclick="rejectAgreement()">不同意，退出应用</button>
    </div>
  `;
}

function acceptAgreement() {
  state.agreementAccepted = true;
  state.agreementRejected = false;
  state.firstLaunchVisible = false;
  renderAll();
}

function rejectAgreement() {
  state.agreementRejected = true;
  renderFirstLaunch();
}

function reopenAgreement() {
  state.agreementRejected = false;
  renderFirstLaunch();
}

function renderAgreementOverlay() {
  const el = document.getElementById('overlay-agreement');
  el.classList.toggle('active', state.showAgreementOverlay);
  if (!state.showAgreementOverlay) return;

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeAgreementOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin:4px 0 10px;">用户许可协议</h2>
      <p class="settings-caption" style="margin:0 0 12px;">当前状态：${state.agreementAccepted ? '已同意' : '未同意'} · 协议版本 ${AGREEMENT_META.version}</p>
      <div class="agreement-doc">${agreementDocumentHtml()}</div>
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
}

function openAgreementOverlay() {
  state.showAgreementOverlay = true;
  syncChromeVisibility();
  renderAgreementOverlay();
}

function closeAgreementOverlay() {
  state.showAgreementOverlay = false;
  syncChromeVisibility();
  renderAgreementOverlay();
}

registerGlobals({
  renderFirstLaunch,
  acceptAgreement,
  rejectAgreement,
  reopenAgreement,
  renderAgreementOverlay,
  openAgreementOverlay,
  closeAgreementOverlay,
});

export {
  renderFirstLaunch,
  acceptAgreement,
  rejectAgreement,
  reopenAgreement,
  renderAgreementOverlay,
  openAgreementOverlay,
  closeAgreementOverlay,
};
