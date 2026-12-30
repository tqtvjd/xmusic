// 浏览和全屏各自维护历史，入口页始终可退回。
export function navigate(history, current, next) {
  const matches = page => page.type === next.type &&
    page.data.platform === next.data.platform && page.data.id === next.data.id;
  if (current && matches(current)) return current;
  const index = history.findIndex(matches);
  if (index >= 0) return history.splice(index)[0];
  if (current) history.push(current);
  if (history.length > 3) history.splice(1, 1);
  return next;
}
