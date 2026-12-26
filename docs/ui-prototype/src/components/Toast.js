import { registerGlobals } from '../core/registry.js';
import { escapeHtml } from '../core/utils.js';

let protoToastTimer = null;

/**
 * 底部轻量提示条（原型全局 Toast / Snackbar，可选带操作按钮）
 */
function showProtoToast(msg, action = null) {
  const el = document.getElementById('proto-toast');
  if (!el) return;
  clearTimeout(protoToastTimer);
  el.classList.remove('has-action');
  if (action && action.label && typeof action.onClick === 'function') {
    el.classList.add('has-action');
    el.innerHTML = `<span class="proto-toast-msg">${escapeHtml(msg)}</span><button type="button" class="proto-toast-action">${escapeHtml(action.label)}</button>`;
    const btn = el.querySelector('.proto-toast-action');
    if (btn) {
      btn.onclick = () => {
        clearTimeout(protoToastTimer);
        el.classList.remove('show', 'has-action');
        action.onClick();
      };
    }
    el.classList.add('show');
    protoToastTimer = setTimeout(() => {
      el.classList.remove('show', 'has-action');
    }, 4500);
    return;
  }
  el.textContent = msg;
  el.classList.add('show');
  protoToastTimer = setTimeout(() => el.classList.remove('show'), 1800);
}

registerGlobals({
  showProtoToast,
});

export {
  showProtoToast,
};
