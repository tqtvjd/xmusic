// 资源与样式一律按角色读取，包内未知字段不透传给页面。
export const builtin = { id: 'default', name: '默认主题', description: '跟随显示设置', builtin: true };
const validId = /^[a-z][a-z0-9-]{0,47}$/;
const imagePath = /^assets\/[a-z0-9_-]+\.(webp|png)$/;
const hex = /^#[\da-f]{6}([\da-f]{2})?$/i;
const sha256Re = /^[0-9a-f]{64}$/i;
const semverRe = /^(0|[1-9]\d{0,2})\.(0|[1-9]\d?)\.(0|[1-9]\d?)(?:-(alpha|beta|rc)([1-9]\d?))?$/;
const httpsUrl = url => {
  if (typeof url !== 'string') return false;
  try { return new URL(url).protocol === 'https:'; } catch { return false; }
};
const maxZipBytes = 8 * 1024 * 1024;
const roles = ['primary', 'onPrimary', 'background', 'surface', 'onSurface', 'onSurfaceVariant',
  'selectedContainer', 'onSelected', 'container', 'high',
  'dockSurface', 'dockInk', 'dockAccent', 'dockLine', 'dockShadow', 'dockTint',
  'dockPanelSurface', 'dockSecondaryInk', 'dockHighlight'];
const slots = ['preview', 'headerHome', 'headerLite', 'playerDecor', 'vinylTexture', 'vinylFrame', 'tonearm', 'miniVinyl',
  'headerChart', 'headerLibrary', 'coverA', 'coverB', 'coverC', 'emptyDecor', 'featureDecor', 'chartDecor', 'libraryDecor',
  'sceneChartHanging', 'sceneMineHanging'];
// 只在应用已有的呈现方式间选择。主题不能定义尺寸、元素或事件。
const layoutPresets = {
  feature: ['standard', 'compact', 'grid'], chartArt: ['covers', 'record'], ornamentMotion: ['still', 'reveal']
};
const scenePresets = {
  home: ['none', 'spring'],
  ambientOverlay: ['none', 'snowfall', 'petals', 'stardust'],
  ambientTargets: ['minePinned', 'playlistDetail'],
  player: ['none', 'spring'],
  backdropMode: ['legacy', 'independent'],
  ambientPreset: ['wave', 'warm_glow'],
  ringPreset: ['interlace', 'golden_pulse'],
  favoriteBurst: ['none', 'firework']
};
const componentKeys = {
  categorySelector: ['selectedText'], miniPlayer: ['borderColor', 'progressColor', 'foreground', 'secondary'],
  playButton: ['ringColor', 'glowColor'], lyrics: ['activeColor', 'inactiveColor'],
  player: ['foreground', 'accent'], header: ['foreground', 'glass', 'outline'],
  scene: ['start', 'end', 'foreground', 'highlight']
};

function check(ok) {
  if (!ok) throw Error('皮肤配置无效或版本不兼容');
}

export function readIndex(data) {
  check(data?.schemaVersion === 1 && Array.isArray(data.skins));
  const entries = [builtin];
  for (const item of data.skins) {
    if (!item || typeof item.id !== 'string' || !validId.test(item.id) ||
        entries.some(e => e.id === item.id) || typeof item.name !== 'string' || !item.name.trim()) continue;
    const minSchema = item.minSchemaVersion ?? 1;
    const maxSchema = item.maxSchemaVersion ?? minSchema;
    if (!Number.isSafeInteger(item.version) || item.version < 1 ||
        minSchema !== 1 || !Number.isSafeInteger(maxSchema) || maxSchema < minSchema) continue;

    const publishStatus = item.status === 'coming_soon' || item.status === 'deprecated'
      ? item.status
      : 'available';
    if (publishStatus === 'deprecated') continue;

    const hasLocal = item.manifest === item.id + '/manifest.json';
    const hasRemote = Boolean(item.downloadUrl) || Boolean(item.sha256) ||
      (Number.isSafeInteger(item.sizeBytes) && item.sizeBytes > 0);
    if (!hasLocal && !hasRemote && publishStatus !== 'coming_soon') continue;
    if (hasRemote) {
      if (!httpsUrl(item.downloadUrl) || typeof item.sha256 !== 'string' || !sha256Re.test(item.sha256) ||
          !Number.isSafeInteger(item.sizeBytes) || item.sizeBytes < 1 || item.sizeBytes > maxZipBytes) continue;
    }

    const preview = typeof item.preview === 'string' && item.preview.startsWith(item.id + '/') &&
      imagePath.test(item.preview.slice(item.id.length + 1)) ? item.preview : null;
    const previewUrl = item.previewUrl !== undefined && httpsUrl(item.previewUrl) ? item.previewUrl : null;
    const sortOrder = Number.isSafeInteger(item.sortOrder) ? item.sortOrder : 100;
    entries.push({
      id: item.id,
      name: item.name.slice(0, 40),
      description: String(item.description ?? '').slice(0, 80),
      status: publishStatus,
      statusText: typeof item.statusText === 'string' && item.statusText.trim() ? item.statusText.trim().slice(0, 30) : null,
      badge: typeof item.badge === 'string' && item.badge.trim() ? item.badge.trim().slice(0, 12) : null,
      sortOrder,
      releaseAt: typeof item.releaseAt === 'string' && item.releaseAt.trim() ? item.releaseAt.trim() : null,
      version: item.version,
      minSchemaVersion: minSchema,
      maxSchemaVersion: maxSchema,
      minAppVersion: typeof item.minAppVersion === 'string' && semverRe.test(item.minAppVersion) ? item.minAppVersion : null,
      manifest: hasLocal ? item.manifest : null,
      preview,
      previewUrl,
      downloadUrl: hasRemote ? item.downloadUrl : null,
      sha256: hasRemote ? item.sha256.toLowerCase() : null,
      sizeBytes: hasRemote ? item.sizeBytes : null,
      updatedAt: typeof item.updatedAt === 'string' ? item.updatedAt : null
    });
  }
  const [first, ...rest] = entries;
  rest.sort((a, b) => (a.sortOrder ?? 100) - (b.sortOrder ?? 100));
  return [first, ...rest];
}

function palette(obj, keys) {
  const result = {};
  for (const key of keys) {
    if (obj?.[key] === undefined) continue;
    check(typeof obj[key] === 'string' && hex.test(obj[key]));
    result[key] = obj[key];
  }
  return result;
}

// 只接收不透明色和有限权重。取色算法、可读性保护和过渡时长由播放器控制。
function readPlayerPalette(value) {
  if (value === undefined) return { mode: 'adaptive' };
  check(value && typeof value === 'object' && !Array.isArray(value));
  const { mode, themeWeight } = value;
  check(['adaptive', 'blended', 'fixed'].includes(mode));
  const colors = palette(value, ['baseColor', 'accentColor']);
  check(Object.values(colors).every(color => color.length === 7));
  check(mode === 'adaptive' || colors.baseColor);
  const policy = { mode, ...colors };
  if (mode === 'blended' || themeWeight !== undefined) {
    check(themeWeight && typeof themeWeight === 'object' && !Array.isArray(themeWeight));
    const { mini, fullscreen } = themeWeight;
    check([mini, fullscreen].every(n => Number.isFinite(n) && n >= 0 && n <= 1));
    policy.themeWeight = { mini, fullscreen };
  }
  return policy;
}

function readSkyStops(value) {
  if (value === undefined) return undefined;
  check(Array.isArray(value) && (value.length === 0 || (value.length >= 2 && value.length <= 6)) &&
    value.every(c => typeof c === 'string' && hex.test(c)));
  return [...value];
}

const sceneSlot = /^scene[A-Z][a-zA-Z0-9]{1,31}$/;
const tabs = ['discover','chart','mine'];
const record = v => v && typeof v === 'object' && !Array.isArray(v);
const between = (v,a,b) => Number.isFinite(v) && v >= a && v <= b;
function ranges(obj, rules) {
  check(record(obj));
  for (const [keys,a,b] of rules) for (const key of keys.split(' ')) {
    if (obj[key] !== undefined) check(between(obj[key],a,b));
  }
}
function numbers(list, max, a, b) {
  check(Array.isArray(list) && list.length <= max && list.every(v => between(v,a,b)));
}
function validateLayer(l) {
  ranges(l, [['left top offsetYWidth',-2,2],['anchorX inset opacity',0,1],['widthRatio',.01,3],
    ['maxWidthDp',1,2048],['aspectRatio',.1,20],['narrowScale',.1,1]]);
  const {type, asset, colors=[], points=[], motion:m, effect:e, gradient='vertical',tile=false} = l;
  check(['image','repeater','gradient','effect'].includes(type) && typeof tile === 'boolean');
  check(['vertical','horizontal','radial'].includes(gradient));
  check(Array.isArray(colors) && colors.length <= 8 && colors.every(c => typeof c === 'string' && hex.test(c)));
  check(!tile || type === 'image');
  numbers(l.ropes ?? [],8,-512,512);
  if (type === 'image' || type === 'repeater') check(typeof asset === 'string' && (slots.includes(asset) || sceneSlot.test(asset)));
  else check(asset === undefined && m === undefined && colors.length >= 2);
  check(Array.isArray(points) && points.length <= 16 && (type === 'repeater') === !!points.length);
  for (const p of points) {
    ranges(p, [['scale',.1,4],['phaseSec',-120,120],['periodSec',.2,120]]);
    check(between(p.xRatio,-1,2) && between(p.yRatio,-1,2));
  }
  if (m !== undefined) {
    ranges(m, [['pivotX pivotY minAlpha',0,1],['minScale',.1,1],['minDeg maxDeg',-360,360],['phaseSec',-120,120]]);
    check(['sway','breathe','burstCycle','spin','drift'].includes(m.type) && between(m.periodSec,.2,120));
    check(typeof (m.onlyWhenPlaying ?? false) === 'boolean');
    numbers(m.clip ?? [],32,0,1);
    check(!m.clip?.length || (m.clip.length >= 6 && m.clip.length % 2 === 0));
  }
  check((type === 'effect') === (e !== undefined));
  if (e !== undefined) {
    ranges(e, [['count',1,144],['sizeDp',.1,64],['wind',-128,128],['fadeStart fadeEnd',0,1],
      ['periodSec',.2,120],['jitterSec',0,30]]);
    check(Number.isInteger(e.count ?? 24) && (e.fadeStart ?? .78) < (e.fadeEnd ?? 1));
    check(['fallingParticles','fireworks','bezierGlow','ambientGlow','pulseRing'].includes(e.type));
    check(['snow','petals','leaves','rain','stardust','confetti'].includes(e.shape ?? 'snow'));
    numbers(e.regions ?? [],16,0,1);
    numbers(e.curve ?? [],8,-2,2);
    check(!(e.regions?.length % 4) && (e.type !== 'bezierGlow' || e.curve?.length === 8));
  }
}

function readScenes(value) {
  if (value === undefined) return undefined;
  check(value && typeof value === 'object' && !Array.isArray(value));
  const result = {};
  if (value.secondaryHeader !== undefined) {
    check(record(value.secondaryHeader));
    const { preset } = value.secondaryHeader;
    check(preset === undefined || typeof preset === 'string');
    // 未知预设按未声明处理，不将任意清单字符串注入页面属性。
    if (preset === 'spring' || preset === 'none') result.secondaryHeader = { preset };
  }
  if (value.home !== undefined) {
    const h = value.home;
    check(h && typeof h === 'object' && !Array.isArray(h));
    const home = {};
    if (h.preset !== undefined) { check(scenePresets.home.includes(h.preset)); home.preset = h.preset; }
    if (h.immersiveStatusBar !== undefined) { check(typeof h.immersiveStatusBar === 'boolean'); home.immersiveStatusBar = h.immersiveStatusBar; }
    for (const skyKey of ['discoverSky', 'chartSky', 'mineSky']) {
      const stops = readSkyStops(h[skyKey]);
      if (stops !== undefined) home[skyKey] = stops;
    }
    if (h.accentColor !== undefined) { check(typeof h.accentColor === 'string' && hex.test(h.accentColor)); home.accentColor = h.accentColor; }
    for (const key of ['titleShadow','controlSurface']) if (h[key] !== undefined) {
      check(typeof h[key] === 'string' && hex.test(h[key]));
      home[key] = h[key];
    }
    if (h.bottomPaddingDp !== undefined) {
      check(record(h.bottomPaddingDp));
      for (const [tab,dp] of Object.entries(h.bottomPaddingDp)) check(tabs.includes(tab) && Number.isInteger(dp) && between(dp,0,96));
      home.bottomPaddingDp = h.bottomPaddingDp;
    }
    result.home = home;
  }
  if (value.layers !== undefined) {
    check(record(value.layers));
    for (const [key, stack] of Object.entries(value.layers)) {
      check([...tabs,'playerBackdrop'].includes(key) && Array.isArray(stack) && between(stack.length,1,20));
      stack.forEach(validateLayer);
    }
    result.layers = value.layers;
  }
  if (value.ambientOverlay !== undefined) {
    const a = value.ambientOverlay;
    check(a && typeof a === 'object' && !Array.isArray(a));
    const ambientOverlay = {};
    if (a.preset !== undefined) { check(scenePresets.ambientOverlay.includes(a.preset)); ambientOverlay.preset = a.preset; }
    if (a.color !== undefined) { check(typeof a.color === 'string' && hex.test(a.color)); ambientOverlay.color = a.color; }
    if (a.targets !== undefined) {
      check(Array.isArray(a.targets) && a.targets.length <= 8 && a.targets.every(t => scenePresets.ambientTargets.includes(t)));
      ambientOverlay.targets = [...a.targets];
    }
    result.ambientOverlay = ambientOverlay;
  }
  if (value.player !== undefined) {
    const p = value.player;
    check(p && typeof p === 'object' && !Array.isArray(p));
    const player = {};
    if (p.preset !== undefined) { check(scenePresets.player.includes(p.preset)); player.preset = p.preset; }
    if (p.backdropMode !== undefined) { check(scenePresets.backdropMode.includes(p.backdropMode)); player.backdropMode = p.backdropMode; }
    if (p.ambientPreset !== undefined) { check(scenePresets.ambientPreset.includes(p.ambientPreset)); player.ambientPreset = p.ambientPreset; }
    if (p.ringPreset !== undefined) { check(scenePresets.ringPreset.includes(p.ringPreset)); player.ringPreset = p.ringPreset; }
    if (p.favoriteBurst !== undefined) { check(scenePresets.favoriteBurst.includes(p.favoriteBurst)); player.favoriteBurst = p.favoriteBurst; }
    if (p.accentColor !== undefined) { check(typeof p.accentColor === 'string' && hex.test(p.accentColor)); player.accentColor = p.accentColor; }
    result.player = player;
  }
  return result;
}

export function readManifest(data, entry) {
  check(data?.schemaVersion === 1 && data.id === entry.id && data.version === entry.version);
  const colors = {}, materials = {}, assets = {}, components = {};
  for (const section of [data.colors, data.materials, data.assets, data.components]) {
    if (section !== undefined) check(section && typeof section === 'object' && !Array.isArray(section));
  }
  for (const mode of ['light', 'dark', 'amoled']) colors[mode] = palette(data.colors?.[mode], roles);
  for (const name of ['header', 'miniPlayer', 'player', 'selected', 'playButton']) {
    const mat = data.materials?.[name];
    if (!mat) continue;
    check(['linearGradient', 'radialGradient'].includes(mat.type) &&
      Array.isArray(mat.colors) && mat.colors.length >= 2 && mat.colors.length <= 6 &&
      mat.colors.every(c => typeof c === 'string' && hex.test(c)) &&
      Number.isFinite(mat.angle ?? 0));
    materials[name] = mat;
  }
  for (const [name, keys] of Object.entries(componentKeys)) {
    components[name] = palette(data.components?.[name], keys);
  }
  const layout = data.components?.layout;
  components.layout = {};
  if (layout !== undefined) {
    check(layout && typeof layout === 'object' && !Array.isArray(layout));
    for (const [key, choices] of Object.entries(layoutPresets)) {
      if (layout[key] === undefined) continue;
      check(choices.includes(layout[key]));
      components.layout[key] = layout[key];
    }
  }
  const scenes = readScenes(data.components?.scenes);
  if (scenes !== undefined) components.scenes = scenes;
  check(new Set(Object.values(data.assets ?? {})).size < 50);
  for (const key of Object.keys(data.assets ?? {})) {
    if (!slots.includes(key) && !sceneSlot.test(key)) continue;
    const path = data.assets?.[key];
    if (path === undefined) continue;
    check(typeof path === 'string' && imagePath.test(path));
    assets[key] = path;
  }
  const rawRatio = data.components?.player?.coverRatio ?? 1;
  check(Number.isFinite(rawRatio) && rawRatio >= .55 && rawRatio <= 1);
  const ratio = assets.vinylTexture ? rawRatio : 1;
  return {
    colors, materials, components, assets, ratio,
    playerPalette: readPlayerPalette(data.playerPalette),
    hasPalette: data.playerPalette !== undefined,
    glass: data.components?.categorySelector?.style === 'glass',
    doubleRing: data.components?.playButton?.style === 'doubleRing'
  };
}

// 预览仅补充指定版本的颜色、材质、预设与静态图，不接收脚本和自定义布局。
export function readPreview(data, entry, preview) {
  const skin = readManifest(data, entry);
  if (!preview || preview.baseVersion !== entry.version) return { skin };
  check(Number.isSafeInteger(preview.version) && preview.version > entry.version);
  const patch = readManifest(preview, { id: entry.id, version: preview.version });
  // 基础包降级为纯配色时，不凭预览补丁重新启用缺失的材质。
  if (Object.keys(patch.materials).some(key => !skin.materials[key])) return { skin };
  for (const group of ['colors', 'components']) {
    for (const [key, values] of Object.entries(patch[group])) {
      if (group === 'components' && key === 'scenes') {
        skin.components.scenes ??= {};
        for (const [subKey, subVal] of Object.entries(values)) {
          skin.components.scenes[subKey] = { ...skin.components.scenes[subKey], ...subVal };
        }
      } else {
        Object.assign(skin[group][key], values);
      }
    }
  }
  Object.assign(skin.materials, patch.materials);
  Object.assign(skin.assets, patch.assets);
  if (patch.assets.vinylTexture && patch.components?.player?.coverRatio === undefined) {
    const baseRatio = data.components?.player?.coverRatio ?? 1;
    if (Number.isFinite(baseRatio) && baseRatio >= .55 && baseRatio <= 1) skin.ratio = baseRatio;
  }
  // 整体替换策略，避免不同取色模式之间残留参数。
  if (patch.hasPalette) {
    skin.playerPalette = patch.playerPalette;
    skin.hasPalette = true;
  }
  return { skin, previewAssets: patch.assets };
}
