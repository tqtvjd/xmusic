import { registerGlobals } from '../../core/registry.js';
import { state } from '../../state/store.js';

function renderNetworkStatusBanner() {
  const wrap = document.getElementById('network-banner-wrap');
  const banner = document.getElementById('network-status-banner');
  const statusIcons = document.getElementById('status-bar-icons');
  if (!wrap || !banner) return;

  if (statusIcons) {
    statusIcons.innerHTML = state.networkMode === 'offline'
      ? '<span>无网络</span><span>94%</span>'
      : state.networkMode === 'portal'
        ? '<span>Wi-Fi !</span><span>94%</span>'
        : state.networkMode === 'weak-lossless'
          ? '<span>4G 弱</span><span>94%</span>'
          : '<span>5G</span><span>Wi-Fi</span><span>94%</span>';
  }

  if (state.firstLaunchVisible || (state.networkMode !== 'offline' && state.networkMode !== 'portal')) {
    wrap.classList.remove('open');
    banner.innerHTML = '';
    banner.className = 'network-banner';
    return;
  }

  if (state.networkMode === 'offline') {
    banner.className = 'network-banner offline';
    banner.innerHTML = `
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="M2 2l20 20M8.5 16.5a5 5 0 0 1 7 0M5 12.8a10 10 0 0 1 5.2-2.6M15.8 10.6a10 10 0 0 1 3.2 2.2M12 20h.01"/>
      </svg>
      <span class="network-banner-text">当前无网络连接，已缓存歌曲仍可播放</span>
    `;
  } else {
    banner.className = 'network-banner portal';
    banner.innerHTML = `
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <circle cx="12" cy="12" r="9"/><path d="M12 8v4.5M12 16h.01"/>
      </svg>
      <span class="network-banner-text">当前 Wi-Fi 需要登录认证</span>
      <button type="button" class="network-banner-action" onclick="showProtoToast('正在打开系统 Wi-Fi 认证页面…')">去认证</button>
    `;
  }
  wrap.classList.add('open');
}

function renderWeakQualityHint(track) {
  const hint = document.getElementById('fp-weak-quality-hint');
  const errNotice = document.getElementById('full-playback-notice');
  if (!hint) return;
  const errVisible = errNotice && !errNotice.hidden;
  const isLossless = state.quality === 'FLAC' || state.quality === '24bit';
  const shouldShow = !errVisible &&
    state.networkMode === 'weak-lossless' &&
    isLossless &&
    state.weakDowngradedTrackId !== track.id &&
    state.weakHintDismissedTrackId !== track.id;
  if (!shouldShow) {
    hint.hidden = true;
    hint.innerHTML = '';
    return;
  }
  hint.hidden = false;
  hint.innerHTML = `
    <span class="fp-weak-hint-icon" aria-hidden="true">
      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round">
        <path d="M4 18h2M9 14v4M14 10v8M19 6v12" opacity="0.35"/><path d="M4 18h2M9 14v4"/>
      </svg>
    </span>
    <span class="fp-weak-hint-text">网络较慢，建议降低音质</span>
    <button type="button" class="fp-weak-hint-btn" onclick="downgradeCurrentTrackToLowerQuality()">降低音质</button>
    <button type="button" class="fp-weak-hint-close" onclick="dismissWeakQualityHint()" aria-label="关闭提示">
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M18 6 6 18M6 6l12 12"/></svg>
    </button>
  `;
}

function downgradeCurrentTrackToLowerQuality() {
  const t = currentTrack();
  const lowerOrder = ['128k', '320k', 'FLAC'].filter(k => {
    const order = ['128k', '320k', 'FLAC', '24bit'];
    return order.indexOf(k) < order.indexOf(state.quality);
  });
  const targetKey = lowerOrder[0];
  if (!targetKey) {
    state.weakHintDismissedTrackId = t.id;
    renderMiniAndFullPlayer();
    showProtoToast('暂无可用的更低音质，已保持当前音质');
    return;
  }
  state.weakDowngradedTrackId = t.id;
  state.weakDowngradedQuality = targetKey;
  renderMiniAndFullPlayer();
  showProtoToast(`已为当前曲目切换至${getQualityDisplayLabel(targetKey)}，不影响默认偏好`);
}

function dismissWeakQualityHint() {
  const t = currentTrack();
  state.weakHintDismissedTrackId = t.id;
  renderMiniAndFullPlayer();
}

function setNetworkDemo(mode, btn) {
  const wasOffline = state.networkMode === 'offline' || state.networkMode === 'portal';
  state.networkMode = mode;
  state.weakHintDismissedTrackId = null;
  state.weakDowngradedTrackId = null;
  document.querySelectorAll('[data-ctrl="network-demo"]').forEach(el => {
    el.classList.toggle('active', el.dataset.val === mode);
  });
  if (state.firstLaunchVisible) {
    state.firstLaunchVisible = false;
  }
  if (mode === 'weak-lossless') {
    state.quality = 'FLAC';
    setSourceDemo('ok');
    showPlayer('cover', true);
  } else if (mode === 'online' && wasOffline) {
    showProtoToast('网络已恢复');
  }
  renderAll();
}

registerGlobals({
  renderNetworkStatusBanner,
  renderWeakQualityHint,
  downgradeCurrentTrackToLowerQuality,
  dismissWeakQualityHint,
  setNetworkDemo,
});

export {
  renderNetworkStatusBanner,
  renderWeakQualityHint,
  downgradeCurrentTrackToLowerQuality,
  dismissWeakQualityHint,
  setNetworkDemo,
};
