/**
 * 全局动作与跨模块桥接注册表
 *
 * - 将模块导出的函数统一挂载到 globalThis，兼容现有 HTML 模板中的内联事件（onclick/oninput 等）
 * - 同时提供 actions 命名空间，方便模块间按需调用而避免 ES Module 循环依赖
 */
export const actions = Object.create(null);

export function registerGlobals(map) {
  for (const [key, value] of Object.entries(map)) {
    actions[key] = value;
    globalThis[key] = value;
  }
}
