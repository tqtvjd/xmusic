import { registerGlobals } from './registry.js';

/**
 * HTML 特殊字符转义，防止模板插值注入
 */
function escapeHtml(text) {
  return String(text ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

registerGlobals({
  escapeHtml,
});

export {
  escapeHtml,
};
