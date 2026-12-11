const { EVENT_NAMES, on, send, request } = globalThis.lx;

if (sessionMode === 'pendingInit') {
  request('https://mock.local/session-init', () => {});
} else {
  on(EVENT_NAMES.request, () => {
    if (sessionMode === 'pendingRequest') {
      return new Promise(() => request('https://mock.local/session-request', () => {}));
    }
    return Promise.resolve('https://mock.local/session-ready.mp3');
  });
  send(EVENT_NAMES.inited, {
    sources: { kw: { name: '测试源', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
  });
}
