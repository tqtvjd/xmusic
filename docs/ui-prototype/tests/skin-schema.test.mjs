import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { readIndex, readManifest, readPreview } from '../src/skins/skin-schema.js';
import { paintSkin } from '../src/skins/skin-renderer.js';

const base = new URL('../public/skins/', import.meta.url);
const json = async path => JSON.parse(await readFile(new URL(path, base), 'utf8'));
const index = await json('skins.json');

test('新春本地音乐未选中页签在浅色、深色和纯黑正文底槽上均清晰', async () => {
  const { colors } = await json('spring-2027/manifest.json');
  function luminance(hex) {
    const [r,g,b] = hex.slice(1).match(/../g).map(pair => {
      const v = parseInt(pair, 16) / 255;
      return v <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4;
    });
    return .2126 * r + .7152 * g + .0722 * b;
  }
  for (const palette of [colors.light, colors.dark, { ...colors.dark, ...colors.amoled }]) {
    const a = luminance(palette.onSurfaceVariant), b = luminance(palette.container);
    assert.ok((Math.max(a,b) + .05) / (Math.min(a,b) + .05) >= 4.5);
  }
});

test('目录、清单、版本和全部静态资源一致', async () => {
  const entries = readIndex(index);
  assert.equal(entries.length, index.skins.length);
  const spring = entries.find(e => e.id === 'spring-2027');
  assert.ok(spring);
  assert.equal(spring.version, 7);
  assert.ok(spring.sizeBytes > 0);
  for (const entry of entries.slice(1)) {
    const skin = readManifest(await json(entry.manifest), entry);
    assert.ok(skin.assets.preview, '正式包应包含 preview 图槽');
    assert.equal(Object.keys(skin.assets).length, 31);
    const files = Object.values(skin.assets).map(file => entry.id + '/' + file);
    if (entry.preview && !files.includes(entry.preview)) files.push(entry.preview);
    for (const file of files) {
      const bytes = await readFile(new URL(file, base));
      assert.ok(bytes.length > 0, file);
      if (file.endsWith('.webp')) assert.equal(bytes.toString('ascii', 8, 12), 'WEBP');
    }
  }
});

const entry = { id: 'test', manifest: 'test/manifest.json', version: 1, name: '测试' };
const minimal = { id: entry.id, schemaVersion: 1, version: 1 };

test('二级栏独立选择预设，换肤及缺少材质时保留旧模板回退', t => {
  const phone = { dataset: {}, style: { setProperty() {}, removeProperty() {} } };
  const previous = globalThis.document;
  t.after(() => {
    if (previous === undefined) delete globalThis.document;
    else globalThis.document = previous;
  });
  globalThis.document = { documentElement: { dataset: {} },
    getElementById: id => id === 'phone' ? phone : { removeAttribute() {} } };
  const header = { type: 'linearGradient', colors: ['#006655', '#113322'] };
  const images = { headerLite:'lite.webp', headerHome:'home.webp', headerChart:'chart.webp', headerLibrary:'mine.webp' };
  function apply(scenes, materials = { header }) {
    const skin = readManifest({ ...minimal, materials, components: { scenes } }, entry);
    paintSkin(entry.id, { ...skin, images }, 'light');
    return phone.dataset.secondaryHeader;
  }
  const spring = { secondaryHeader: { preset:'spring' } };
  assert.equal(apply(spring), 'spring');
  assert.equal(phone.dataset.homeScene, undefined);
  assert.equal(apply({ home: { preset:'spring' } }), undefined);
  assert.equal(phone.dataset.homeScene, 'spring');
  assert.match(phone.dataset.materials, /\bheaderLite\b/);
  assert.equal(apply({ secondaryHeader: { preset:'none' } }), 'none');
  assert.equal(apply({ secondaryHeader: { preset:'future' } }), undefined);
  assert.equal(apply(spring, {}), undefined);
  assert.throws(() => apply({ secondaryHeader: { preset:[] } }));
  apply(spring);
  paintSkin('default', null, 'dark');
  assert.equal(phone.dataset.secondaryHeader, undefined);
});

test('布局仅接受应用内预设，忽略未声明的字段，预览按字段覆盖', () => {
  const data = { ...minimal, components: { layout: { feature: 'compact', chartArt: 'covers', width: '100px' } } };
  const patch = { ...minimal, baseVersion: 1, version: 2, components: { layout: { chartArt: 'record' } } };
  assert.deepEqual(readPreview(data, entry, patch).skin.components.layout, { feature: 'compact', chartArt: 'record' });
  const grid = { feature: 'grid', ornamentMotion: 'still' };
  assert.deepEqual(readManifest({ ...minimal, components: { layout: grid } }, entry).components.layout, grid);
  for (const layout of [null, [], 'compact', { feature: 'url(x)' }, { chartArt: ['record'] }, { chartArt: 'custom' }, { ornamentMotion: 'spin()' }]) {
    assert.throws(() => readManifest({ ...minimal, components: { layout } }, entry));
  }
  for (const key of ['chartDecor', 'libraryDecor']) {
    assert.throws(() => readManifest({ ...minimal, assets: { [key]: '../outside.webp' } }, entry));
  }
});

test('底栏只接受颜色，透明度随颜色传入，皮肤不能修改导航模式或尺寸', () => {
  const dock = {
    dockInk: '#271216', dockSurface: '#ffffffe0', dockAccent: '#ab1234',
    dockPanelSurface: '#FFFDF5FA', dockSecondaryInk: '#815453', dockHighlight: '#FFFFFF90',
    dockLine: '#ad772843', dockShadow: '#00000030', dockTint: '#88440013'
  };
  const data = { ...minimal, colors: { light: { ...dock, compactNav: true, dockWidth: '200px' } } };
  assert.deepEqual(readManifest(data, entry).colors.light, dock);
  for (const key of Object.keys(dock)) {
    assert.throws(() => readManifest({ ...minimal, colors: { dark: { [key]: 'url(x)' } } }, entry));
  }
});

test('全局播放器仅允许材质和配色，忽略页面专属布局及动效字段', () => {
  const miniPlayer = { foreground: '#FFFFEE', secondary: '#FFE1BD', progressColor: '#FFE6AE', borderColor: '#AD725940' };
  const manifest = { ...minimal, components: { miniPlayer: { ...miniPlayer, width: 88, animation: 'slide', detailBackground: 'red' } } };
  assert.deepEqual(readManifest(manifest, entry).components.miniPlayer, miniPlayer);
  for (const key of Object.keys(miniPlayer)) {
    assert.throws(() => readManifest({ ...minimal, components: { miniPlayer: { [key]: 'url(x)' } } }, entry));
  }
});

test('播放器默认动态取色，预览可替换整个策略，忽略脚本、动效及额外权重', () => {
  const adaptive = { mode: 'adaptive' };
  const fixed = { mode: 'fixed', baseColor: '#092f44' };
  const data = { ...minimal, playerPalette: fixed };
  const patch = { ...minimal, baseVersion: 1, version: 2 };
  assert.deepEqual(readManifest(minimal, entry).playerPalette, adaptive);
  assert.deepEqual(readPreview(data, entry, patch).skin.playerPalette, fixed);
  assert.deepEqual(readPreview(data, entry, { ...patch, playerPalette: adaptive }).skin.playerPalette, adaptive);
  const blended = { mode: 'blended', baseColor: '#850F1C', themeWeight: { mini: 0, fullscreen: 1 } };
  const playerPalette = {
    ...blended, script: '不可执行', transitionDuration: 20,
    themeWeight: { ...blended.themeWeight, lyrics: 1 }
  };
  assert.deepEqual(readManifest({ ...minimal, playerPalette }, entry).playerPalette, blended);
});

test('播放器拒绝非法模式、透明颜色、缺失或越界权重', () => {
  const fixed = { mode: 'fixed', baseColor: '#092f44' };
  for (const playerPalette of [null, [], 'adaptive', {}, { mode: 'script' }, { mode: 'fixed' },
    { ...fixed, baseColor: '#092f44ff' }, { ...fixed, accentColor: 'url(x)' },
    ...[undefined, null, [], {}, { mini: 1 }, { mini: -1, fullscreen: 1 }, { mini: 0, fullscreen: 1.1 },
      { mini: '1', fullscreen: 0 }, { mini: NaN, fullscreen: 0 }]
      .map(themeWeight => ({ ...fixed, mode: 'blended', themeWeight }))]) {
    assert.throws(() => readManifest({ ...minimal, playerPalette }, entry));
    assert.throws(() => readPreview(minimal, entry, { ...minimal, version: 2, baseVersion: 1, playerPalette }));
  }
});

test('从带装饰的预设切换到纯配色或默认主题，不残留布局与贴图，并支持 onPrimary 映射', async t => {
  const style = new Map();
  const phone = { dataset: {}, style: { setProperty: style.set.bind(style), removeProperty: style.delete.bind(style) } };
  const arm = { removeAttribute() {}, setAttribute() {} };
  const previous = globalThis.document;
  t.after(() => {
    if (previous === undefined) delete globalThis.document;
    else globalThis.document = previous;
  });
  globalThis.document = { documentElement: { dataset: {} }, getElementById: id => id === 'phone' ? phone : arm };
  const tide = await json('../../tests/fixtures/tide.json');
  const skin = readManifest(tide, tide);
  const images = { miniVinyl: 'mini.webp', vinylTexture: 'vinyl.webp', tonearm: 'arm.webp' };
  const layered = { ...skin, materials: { ...skin.materials, header: { type: 'linearGradient', colors: ['#752030', '#902120'] } },
    components: { ...skin.components, scenes: { home: { preset: 'spring' }, player: { preset: 'spring' } } },
    images: { headerHome: 'home.webp', headerChart: 'chart.webp', headerLibrary: 'mine.webp' } };
  // 任意声明 scenes 的皮肤 ID 均可激活，不再依赖硬编码 ID；切至无 scenes 或缺图皮肤立即清理。
  for (const [id, next] of [[tide.id, skin], ['custom-spring', { ...layered, images: {} }], ['default', null]]) {
    paintSkin('custom-spring', layered, 'light');
    assert.equal(phone.dataset.homeScene, 'spring');
    assert.ok(!style.has('--skin-scenes-home'));
    paintSkin(id, next, 'dark');
    assert.equal(phone.dataset.homeScene, undefined);
  }
  const playerOnly = { ...skin, images:{}, materials:{ player:layered.materials.header },
    components: { ...skin.components, scenes: { player: { preset: 'spring' } } } };
  paintSkin('custom-spring', playerOnly, 'light');
  assert.equal(phone.dataset.playerScene, 'spring');
  assert.equal(phone.dataset.homeScene, undefined);
  // 雪花按目标挂载，不能因换肤带入上一个模板的范围或颜色。
  const ambientOverlay = { preset:'snowfall', targets:['playlistDetail'], color:'#AABBCC' };
  paintSkin('snow', { ...skin, components:{ ...skin.components, scenes:{ ambientOverlay } } }, 'light');
  assert.equal(phone.dataset.snowTargets, 'playlistDetail');
  assert.equal(style.get('--snow-color'), '#AABBCC');
  paintSkin(tide.id, skin, 'light');
  assert.equal(phone.dataset.snowTargets, undefined);
  assert.ok(!style.has('--snow-color'));
  assert.equal(phone.dataset.playerScene, undefined);
  paintSkin(tide.id, { ...skin, images, legacyMini: true }, 'dark');
  assert.match(phone.dataset.materials, /\bsplitMini\b/);
  for (const other of [{ ...skin, images }, { ...skin, images: { miniVinyl: 'mini.webp' }, legacyMini: true }]) {
    paintSkin(tide.id, other, 'dark');
    assert.doesNotMatch(phone.dataset.materials, /\bsplitMini\b/);
  }
  const withOnPrimary = { ...skin, colors: { ...skin.colors, dark: { ...skin.colors.dark, onPrimary: '#112233' } } };
  for (const next of [{ ...readManifest(minimal, entry), images: {} }, null]) {
    paintSkin(tide.id, { ...withOnPrimary, images: { chartDecor: 'chart.webp', libraryDecor: 'library.webp' } }, 'dark');
    assert.equal(style.get('--color-on-primary'), '#112233');
    assert.equal(phone.dataset.featureLayout, 'compact');
    assert.equal(phone.dataset.chartArt, 'covers');
    assert.equal(phone.dataset.ornamentMotion, 'still');
    assert.equal(style.get('--skin-chart-decor'), 'url("chart.webp")');
    assert.equal(style.get('--skin-library-decor'), 'url("library.webp")');
    assert.ok(!style.has('--skin-layout-feature'));
    paintSkin(next ? entry.id : 'default', next, 'light');
    assert.equal(phone.dataset.featureLayout, undefined);
    assert.equal(phone.dataset.chartArt, undefined);
    assert.equal(phone.dataset.ornamentMotion, undefined);
    assert.equal(style.size, 0);
  }
});

test('无插图主题可独立定义主视觉，拒绝非法颜色和跨目录插图', async () => {
  const tide = await json('../../tests/fixtures/tide.json');
  const target = { id: tide.id, version: tide.version };
  assert.deepEqual(readManifest(tide, target).components.scene, tide.components.scene);
  assert.throws(() => readManifest({ ...tide, assets: { featureDecor: '../a.webp' } }, target));
  tide.components.scene.start = 'url(x)';
  assert.throws(() => readManifest(tide, target));
});

test('合并后的新春正式包包含 V4–V7 及场景模板配置与 31 张 WebP 资源', async () => {
  const spring = readIndex(index).find(item => item.id === 'spring-2027');
  const data = await json(spring.manifest);
  const skin = readManifest(data, spring);
  assert.deepEqual(skin.playerPalette, {
    mode: 'blended', baseColor: '#850F1C', accentColor: '#FFD889',
    themeWeight: { mini: 0.8, fullscreen: 0.6 }
  });
  assert.deepEqual(skin.components.layout, { feature: 'standard', chartArt: 'record', ornamentMotion: 'reveal' });
  assert.equal(skin.components.scenes.home.preset, 'spring');
  assert.equal(skin.components.scenes.secondaryHeader.preset, 'spring');
  assert.equal(skin.components.scenes.ambientOverlay.preset, 'snowfall');
  assert.equal(skin.components.scenes.player.backdropMode, 'independent');
  assert.equal(skin.colors.light.onPrimary, '#FFFFFF');
  assert.equal(skin.colors.dark.onPrimary, '#450910');
  assert.equal(skin.colors.amoled.background, '#000000');
  assert.equal(skin.colors.light.dockInk, '#501823');
  assert.equal(skin.colors.dark.dockAccent, '#FFD992');
  assert.equal(skin.ratio, data.components.player.coverRatio);
  assert.equal(Object.keys(skin.assets).length, 31);
});

test('scenes 协议校验合法预设、忽略未知字段、支持预览合并并拒绝非法输入', () => {
  const validScenes = {
    home: { preset: 'spring', immersiveStatusBar: true, discoverSky: ['#F4431E', '#5B0925A6'], accentColor: '#FFEFAE', extra: 1 },
    ambientOverlay: { preset: 'snowfall', color: '#FFFFFF', targets: ['minePinned', 'playlistDetail'] },
    player: { preset: 'spring', backdropMode: 'independent', ambientPreset: 'warm_glow', ringPreset: 'golden_pulse', favoriteBurst: 'firework' }
  };
  const parsed = readManifest({ ...minimal, components: { scenes: validScenes } }, entry);
  assert.equal(parsed.components.scenes.home.extra, undefined);
  assert.deepEqual(parsed.components.scenes.ambientOverlay.targets, ['minePinned', 'playlistDetail']);

  const patch = { ...minimal, baseVersion: 1, version: 2, components: { scenes: { player: { favoriteBurst: 'none' } } } };
  const merged = readPreview({ ...minimal, components: { scenes: validScenes } }, entry, patch).skin;
  assert.equal(merged.components.scenes.player.favoriteBurst, 'none');
  assert.equal(merged.components.scenes.player.ambientPreset, 'warm_glow');
  assert.equal(validScenes.player.favoriteBurst, 'firework');

  for (const badScenes of [
    null, [], 'spring',
    { home: { preset: 'unknown' } },
    { home: { immersiveStatusBar: 'yes' } },
    { home: { discoverSky: ['#112233'] } },
    { home: { chartSky: ['#112233', 'red'] } },
    { ambientOverlay: { preset: 'rain' } },
    { ambientOverlay: { targets: ['settings'] } },
    { player: { backdropMode: 'floating' } },
    { player: { ambientPreset: 'aurora' } },
    { player: { ringPreset: 'rainbow' } },
    { player: { favoriteBurst: 'confetti' } }
  ]) {
    assert.throws(() => readManifest({ ...minimal, components: { scenes: badScenes } }, entry));
  }
});

test('支持纯远程索引条目，拒绝非 HTTPS、非法 sha256 及越界 sizeBytes', () => {
  const validRemote = {
    id: 'winter-2027',
    name: '冬雪版',
    version: 2,
    minSchemaVersion: 1,
    maxSchemaVersion: 1,
    minAppVersion: '1.4.0',
    downloadUrl: 'https://cdn.xmusic.app/skins/winter.zip',
    previewUrl: 'https://cdn.xmusic.app/skins/winter-preview.webp',
    sha256: 'a'.repeat(64),
    sizeBytes: 102400
  };
  const badEntries = [
    { ...validRemote, id: 'bad-http', downloadUrl: 'http://cdn.xmusic.app/skins/winter.zip' },
    { ...validRemote, id: 'bad-sha', sha256: '1234' },
    { ...validRemote, id: 'bad-size-zero', sizeBytes: 0 },
    { ...validRemote, id: 'bad-size-huge', sizeBytes: 9 * 1024 * 1024 }
  ];
  const parsed = readIndex({
    schemaVersion: 1,
    skins: [
      { ...validRemote, previewUrl: 'http://cdn.xmusic.app/insecure.webp', minAppVersion: 'invalid' },
      ...badEntries
    ]
  });
  assert.deepEqual(parsed.map(e => e.id), ['default', 'winter-2027']);
  assert.equal(parsed[1].downloadUrl, validRemote.downloadUrl);
  assert.equal(parsed[1].previewUrl, null);
  assert.equal(parsed[1].minAppVersion, null);
});

test('忽略重复、越界和不兼容的目录项，始终保留默认主题', () => {
  const rows = [entry, entry, { ...entry, id: '../x' }, { ...entry, id: 'old', manifest: 'old/manifest.json', minSchemaVersion: 2 }];
  assert.deepEqual(readIndex({ schemaVersion: 1, skins: rows }).map(e => e.id), ['default', 'test']);
});

test('纯配色包无需资源目录，不解析自定义布局和脚本，缺失贴图时 coverRatio 回退 1', () => {
  const skin = readManifest({
    ...minimal,
    colors: { light: { primary: '#006699', width: '50px' } },
    components: { player: { coverRatio: 0.62 }, playButton: { style: 'unknown' } },
    script: '不可执行'
  }, entry);
  assert.deepEqual(skin.colors.light, { primary: '#006699' });
  assert.deepEqual(skin.assets, {});
  assert.equal(skin.script, undefined);
  assert.equal(skin.ratio, 1);
  assert.equal(skin.doubleRing, false);
});

test('拒绝错包、大写图片路径、非静态路径及非法配色参数', () => {
  for (const bad of [{ version: 2 }, { id: 'other' }, { schemaVersion: 2 }, { colors: { light: { primary: 'url(x)' } } },
    { materials: { header: { type: 'linearGradient', colors: ['#ffffff', 'red'] } } },
    { components: { player: { coverRatio: 3 } } }, { assets: [] },
    ...['../a.webp', 'assets/A.webp', 'assets/a.js', 'https://example.org/a.png', 'assets/%2e%2e/a.png'].map(headerHome => ({ assets: { headerHome } }))]) {
    assert.throws(() => readManifest({ ...minimal, ...bad }, entry));
  }
});

test('场景扩展拒绝越界、任意路径、非法动画和过量实例', async () => {
  const entry = index.skins[1];
  const data = await json(entry.manifest);
  const stack = data.components.scenes.layers.discover;
  const lantern = stack.find(l => l.type === 'repeater');
  assert.equal(lantern.points.length,10);
  for (const bad of [{asset:'../x'}, {points:Array(17).fill(lantern.points[0])},
    {motion:{type:'spin', periodSec:0}}, {opacity:NaN}, {motion:{type:'js',periodSec:3}}]) {
    stack[0] = {...lantern,...bad};
    assert.throws(() => readManifest(data,entry));
  }
  stack[0] = lantern;
  data.assets.sceneMoon = '../paths.png';
  assert.throws(() => readManifest(data,entry));
});

test('无春节预设的图层包可使用自定义槽位，限制合计文件数', () => {
  const data = {schemaVersion:1,id:'moon',version:1,assets:{sceneMoon:'assets/moon.webp'},
    components:{scenes:{layers:{playerBackdrop:[{type:'image',asset:'sceneMoon',
      motion:{type:'drift',periodSec:10}}]}}}};
  const skin = readManifest(data,data);
  assert.equal(skin.components.scenes.layers.playerBackdrop[0].asset,'sceneMoon');
  for (let i=0; i<49; i++) data.assets['sceneCloud'+i] = 'assets/cloud'+i+'.webp';
  assert.throws(() => readManifest(data,data));
});
