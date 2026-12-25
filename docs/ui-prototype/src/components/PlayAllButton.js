import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { escapeHtml } from '../core/utils.js';

/**
 * 全站统一「播放全部 / 播放匹配」主色胶囊按钮（对应 Compose XMusicPlayAllButton）
 *
 * @param {Object} options
 * @param {string} [options.label='播放全部'] 主文案
 * @param {string} [options.countText=''] 可选数量副文案（如 "36 首" 或 "(12)"）
 * @param {string} [options.onclick=''] 点击回调表达式
 * @param {string} [options.id=''] 按钮 DOM id
 * @param {string} [options.extraClass=''] 追加样式类名
 * @param {boolean} [options.disabled=false] 是否禁用
 */
function playAllButtonHtml({
  label = '播放全部',
  countText = '',
  onclick = '',
  id = '',
  extraClass = '',
  disabled = false,
} = {}) {
  const idAttr = id ? ` id="${escapeHtml(id)}"` : '';
  const cls = ['play-all-pill', extraClass].filter(Boolean).join(' ');
  const disabledAttr = disabled ? ' disabled' : '';
  const onclickAttr = onclick ? ` onclick="${onclick}"` : '';
  const countHtml = countText
    ? `<span style="opacity:0.86;font-weight:500;">${escapeHtml(countText)}</span>`
    : '';
  return `<button type="button"${idAttr} class="${cls}"${disabledAttr}${onclickAttr}>${ICONS.playRounded(13)}<span>${escapeHtml(label)}</span>${countHtml}</button>`;
}

registerGlobals({
  playAllButtonHtml,
});

export {
  playAllButtonHtml,
};
