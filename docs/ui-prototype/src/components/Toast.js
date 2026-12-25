import { registerGlobals } from '../core/registry.js';

let protoToastTimer = null;

/**
 * 底部轻量提示条（原型全局 Toast）
 */
function showProtoToast(msg) {
  const el = document.getElementById('proto-toast');
  if (!el) return;
  el.textContent = msg;
  el.classList.add('show');
  clearTimeout(protoToastTimer);
  protoToastTimer = setTimeout(() => el.classList.remove('show'), 1800);
}

registerGlobals({
  showProtoToast,
});

export {
  showProtoToast,
};
