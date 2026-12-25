import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

function isBgProtectionReady() {
  return state.bgBatteryOptimizationIgnored && state.bgNotificationEnabled;
}

function getBgProtectionSummary() {
  if (state.bgBatteryOptimizationIgnored && state.bgNotificationEnabled) {
    return '电池优化与播放通知已就绪';
  }
  if (!state.bgBatteryOptimizationIgnored && !state.bgNotificationEnabled) {
    return '息屏断播或切歌卡顿时可在此配置';
  }
  if (!state.bgBatteryOptimizationIgnored) {
    return '建议忽略电池优化，减少息屏断播';
  }
  return '建议开启播放通知，防止后台被回收';
}

function toggleBgBatteryOptimization() {
  state.bgBatteryOptimizationIgnored = !state.bgBatteryOptimizationIgnored;
  renderBackgroundProtectionOverlay();
  renderAudioEffectsOverlay();
  renderSettings();
  showProtoToast(
    state.bgBatteryOptimizationIgnored
      ? '已忽略电池优化（原型模拟）'
      : '已恢复系统默认电池优化（原型模拟）'
  );
}

function toggleBgNotificationPermission() {
  state.bgNotificationEnabled = !state.bgNotificationEnabled;
  renderBackgroundProtectionOverlay();
  renderAudioEffectsOverlay();
  renderSettings();
  showProtoToast(
    state.bgNotificationEnabled
      ? '已开启媒体播放通知权限（原型模拟）'
      : '已关闭媒体播放通知权限（原型模拟）'
  );
}

function openBgAutoStartGuide() {
  showProtoToast('正在跳转系统自启动管理（不支持直达时自动打开应用信息）');
}

function openBgAppInfoGuide() {
  showProtoToast('正在打开系统应用信息（可在「耗电管理」中设为无限制）');
}

function renderBackgroundProtectionOverlay() {
  const el = document.getElementById('overlay-bg-protection');
  el.classList.toggle('active', state.showBgProtectionOverlay);
  if (!state.showBgProtectionOverlay) return;

  const missingCount = (state.bgBatteryOptimizationIgnored ? 0 : 1) + (state.bgNotificationEnabled ? 0 : 1);
  const ready = missingCount === 0;

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeBgProtectionOverlay()" aria-label="返回设置">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">返回设置</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin-top:4px;">后台播放保护</h2>
      <p style="font-size:13px;line-height:1.55;color:var(--color-on-surface-variant);margin:4px 0 14px;">部分系统在息屏或后台时会限制网络与进程，导致切歌失败、卡顿或意外暂停。完成以下核心配置可显著提升稳定性。</p>

      <div class="bg-protect-summary ${ready ? 'ready' : ''}">
        <div class="bg-protect-summary-icon">${ICONS.backgroundProtection}</div>
        <div style="flex:1;min-width:0;">
          <div class="bg-protect-summary-title">${ready ? '核心保护已就绪' : `还有 ${missingCount} 项核心权限建议开启`}</div>
          <div class="bg-protect-summary-sub">${ready ? '电池优化与媒体通知均已就绪，可按需补设自启动或任务加锁。' : '点击下方按钮直接前往系统设置，配置后返回自动刷新状态。'}</div>
        </div>
      </div>

      <div class="group-label" style="margin-top:4px;">系统权限与白名单</div>
      <div class="settings-card">
        <div class="bg-protect-item">
          <div class="bg-protect-item-head">
            <div class="bg-protect-item-title-row">
              <span class="bg-protect-item-title">忽略电池优化</span>
              <span class="bg-protect-badge">推荐</span>
            </div>
            ${state.bgBatteryOptimizationIgnored
              ? `<button type="button" class="bg-protect-done-btn" onclick="toggleBgBatteryOptimization()">${ICONS.check}<span>已开启</span></button>`
              : `<button type="button" class="btn-primary-pill bg-protect-action-btn" onclick="toggleBgBatteryOptimization()">去开启</button>`}
          </div>
          <p class="bg-protect-item-desc">跳过系统省电与 Doze 网络限制，避免息屏后切歌、自动换源超时或播放中断。</p>
        </div>
        <div class="settings-divider"></div>
        <div class="bg-protect-item">
          <div class="bg-protect-item-head">
            <div class="bg-protect-item-title-row">
              <span class="bg-protect-item-title">媒体播放通知</span>
            </div>
            ${state.bgNotificationEnabled
              ? `<button type="button" class="bg-protect-done-btn" onclick="toggleBgNotificationPermission()">${ICONS.check}<span>已开启</span></button>`
              : `<button type="button" class="btn-primary-pill bg-protect-action-btn" onclick="toggleBgNotificationPermission()">去开启</button>`}
          </div>
          <p class="bg-protect-item-desc">保持通知栏与锁屏媒体控制常驻，降低系统在后台回收播放服务的概率。</p>
        </div>
        <div class="settings-divider"></div>
        <div class="bg-protect-item">
          <div class="bg-protect-item-head">
            <div class="bg-protect-item-title-row">
              <span class="bg-protect-item-title">允许后台自启动</span>
            </div>
            <button type="button" class="btn-tonal-pill bg-protect-action-btn" onclick="openBgAutoStartGuide()">去设置</button>
          </div>
          <p class="bg-protect-item-desc">将 XMusic 加入系统自启动白名单，保障息屏、蓝牙按键与桌面挂件随时恢复播放。</p>
        </div>
      </div>

      <div class="group-label">防误杀小贴士</div>
      <div class="bg-protect-tip-card">
        <div class="bg-protect-tip-title">如仍偶发后台断播，可顺手检查两处</div>
        <ul class="bg-protect-tip-list">
          <li><strong>最近任务加锁</strong>：打开多任务界面，下拉或点击 XMusic 卡片菜单选择「锁定」，避免一键清理中断播放。</li>
          <li><strong>耗电策略设为无限制</strong>：在系统应用信息的「耗电管理」中允许完全后台运行，或关闭睡眠待机优化。</li>
        </ul>
        <div class="bg-protect-tip-footer">
          <span style="font-size:12px;color:var(--color-on-surface-variant);">找不到耗电管理入口？</span>
          <button type="button" class="btn-tonal-pill" style="min-height:36px;padding:0 12px;font-size:12px;flex-shrink:0;" onclick="openBgAppInfoGuide()">打开应用信息</button>
        </div>
      </div>
    </div>
  `;
}

function openBgProtectionOverlay() { state.showBgProtectionOverlay = true; syncChromeVisibility(); renderBackgroundProtectionOverlay(); }
function closeBgProtectionOverlay() { state.showBgProtectionOverlay = false; syncChromeVisibility(); renderBackgroundProtectionOverlay(); renderSettings(); }

registerGlobals({
  isBgProtectionReady,
  getBgProtectionSummary,
  toggleBgBatteryOptimization,
  toggleBgNotificationPermission,
  openBgAutoStartGuide,
  openBgAppInfoGuide,
  renderBackgroundProtectionOverlay,
  openBgProtectionOverlay,
  closeBgProtectionOverlay,
});

export {
  isBgProtectionReady,
  getBgProtectionSummary,
  toggleBgBatteryOptimization,
  toggleBgNotificationPermission,
  openBgAutoStartGuide,
  openBgAppInfoGuide,
  renderBackgroundProtectionOverlay,
  openBgProtectionOverlay,
  closeBgProtectionOverlay,
};
