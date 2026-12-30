import test from 'node:test';
import assert from 'node:assert/strict';
import { navigate } from '../src/state/detail-history.js';

const page = (id, type = 'artist', platform = '甲') => ({type, data: {id, platform}});

test('同页不重复入栈，歌手与专辑循环复用原快照', () => {
  const history = [];
  const artist = {...page('1'), scroll: 222};
  assert.equal(navigate(history, artist, page('1')), artist);
  const album = navigate(history, artist, page('1', 'album'));
  assert.equal(history.length, 1);
  assert.equal(navigate(history, album, page('1')), artist);
  assert.equal(history.length, 0);
});

test('跨平台同编号和深层跳转保留入口及最近两条历史', () => {
  const history = [];
  let current = navigate(history, page('1'), page('1', 'artist', '乙'));
  assert.equal(history.length, 1);
  for (let i = 2; i <= 10; i++) current = navigate(history, current, page(String(i)));
  assert.deepEqual(history.map(p => p.data.id), ['1', '8', '9']);
});

test('播放器内详情退出后恢复原浏览层、搜索、简介和位置', async () => {
  globalThis.location = {search: ''};
  const { state } = await import('../src/state/store.js');
  const { visitDetail, backDetail } = await import('../src/state/detail-navigation.js');
  const list = {scrollTop: 0};
  globalThis.document = {querySelector: () => list};
  globalThis.syncChromeVisibility = globalThis.renderAlbumDetail = globalThis.renderArtistDetail = () => {};
  visitDetail('album', page('A').data);
  state.albumDetailSearchOpen = true;
  state.albumDetailSearchQuery = '试听';
  state.albumBioExpanded = true;
  list.scrollTop = 306;
  state.isFullPlayerOpen = true;
  visitDetail('artist', page('B').data);
  state.artistDetailTab = 'albums';
  list.scrollTop = 90;
  visitDetail('album', page('A').data);
  backDetail();
  assert.equal(state.artistDetailTab, 'albums');
  assert.equal(list.scrollTop, 90);
  assert.ok(state.playerOrigin);
  backDetail();
  assert.equal(state.playerOrigin, null);
  assert.equal(state.isFullPlayerOpen, true);
  assert.equal(state.selectedAlbumDetail.id, 'A');
  assert.equal(state.albumDetailSearchQuery, '试听');
  assert.equal(state.albumDetailSearchOpen, true);
  assert.equal(state.albumBioExpanded, true);
  assert.equal(list.scrollTop, 306);
});
