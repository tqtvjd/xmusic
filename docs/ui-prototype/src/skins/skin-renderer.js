// 仅覆盖手机容器的变量，退出时移除本次挂载的所有属性。
const owned = new Set();
const roleMap = { background:'bg', selectedContainer:'primary-container', onSelected:'on-primary-container',
  container:'surface-container', high:'surface-container-high' };
const kebab = name => name.replace(/[A-Z]/g, c => '-' + c.toLowerCase());

// 仅当皮肤的实色背景与卡片过近时压暗背景，保留原有色相和纯黑底。
function pageBackground({ background, surface }, mode) {
  if (mode === 'amoled' || background?.length !== 7 || surface?.length !== 7) return background;
  const tone = hex => [0.2126, 0.7152, 0.0722].reduce((sum, weight, i) =>
    sum + weight * parseInt(hex.slice(1 + i * 2, 3 + i * 2), 16), 0);
  const gap = tone(surface) - tone(background);
  const missing = (mode === 'light' ? 20 : 17) - gap;
  if (gap < 0 || missing <= 0) return background;
  const shade = Math.min(1, missing / Math.max(1, tone(background)));
  return `color-mix(in srgb, ${background}, black ${shade * 100}%)`;
}

export function paintSkin(id, skin, mode) {
  const phone = document.getElementById('phone');
  const arm = document.getElementById('skin-tonearm');
  for (const key of owned) phone.style.removeProperty(key);
  owned.clear();
  if (!skin?.images?.tonearm) arm.removeAttribute('href');
  delete phone.dataset.materials;
  delete phone.dataset.featureLayout;
  delete phone.dataset.chartArt;
  delete phone.dataset.ornamentMotion;
  delete phone.sceneImages;
  delete phone.sceneLayers;
  delete phone.dataset.homeScene;
  delete phone.dataset.snowTargets;
  delete phone.dataset.secondaryHeader;
  delete phone.dataset.playerScene;
  document.documentElement.dataset.skin = id;
  if (!skin) return;
  const set = (name, value) => {
    const property = '--' + kebab(name);
    phone.style.setProperty(property, value);
    owned.add(property);
  };
  const { colors, materials, components:{ layout, scenes, ...components }, images = {} } = skin;
  // 按清单声明的场景预设数据驱动启用模板，不再硬编码皮肤 ID。
  const home = scenes?.home;
  phone.sceneLayers = scenes?.layers;
  phone.sceneImages = skin.sceneImages;
  if (home?.controlSurface) set('scene-control',home.controlSurface);
  if (home?.titleShadow) set('scene-title-shadow',home.titleShadow);
  for (const [tab,dp] of Object.entries(home?.bottomPaddingDp ?? {})) set('scene-padding-' + tab,dp + 'px');
  const homePreset = home?.preset && home.preset !== 'none' ? home.preset :
    (Object.keys(scenes?.layers ?? {}).some(k => k !== 'playerBackdrop') ? 'layers' : undefined);
  const legacy = images.headerHome && images.headerChart && images.headerLibrary;
  const hasStack = Object.entries(scenes?.layers ?? {}).some(([key,layers]) =>
    key !== 'playerBackdrop' && layers.every(l => !l.asset || images[l.asset]));
  if (homePreset && materials.header && (legacy || hasStack)) phone.dataset.homeScene = homePreset;
  const ambient = scenes?.ambientOverlay;
  if (ambient?.preset === 'snowfall') {
    phone.dataset.snowTargets = (ambient.targets ?? []).join(' ');
    if (ambient.color) set('snow-color', ambient.color);
  } else if (!ambient && phone.dataset.homeScene === 'spring') {
    // 旧版皮肤没有粒子声明，保留原有雪幕贴图。
    phone.dataset.snowTargets = 'minePinned playlistDetail legacy';
  }
  const secondary = scenes?.secondaryHeader?.preset;
  if (secondary === 'none' || (secondary === 'spring' && materials.header)) {
    phone.dataset.secondaryHeader = secondary;
  }
  const playerPreset = scenes?.player?.preset;
  if (playerPreset && playerPreset !== 'none' && materials.player) phone.dataset.playerScene = playerPreset;
  if (layout.feature) phone.dataset.featureLayout = layout.feature;
  if (layout.chartArt) phone.dataset.chartArt = layout.chartArt;
  if (layout.ornamentMotion) phone.dataset.ornamentMotion = layout.ornamentMotion;
  const palette = mode === 'amoled' ? { ...colors.dark, ...colors.amoled } : colors[mode];
  for (const [name, color] of Object.entries(palette)) set('color-' + (roleMap[name] || name), color);
  if (palette.background) set('color-bg', pageBackground(palette, mode));
  for (const [key, value] of Object.entries(materials)) {
    const fn = value.type === 'linearGradient' ? 'linear-gradient(' + (value.angle ?? 0) + 'deg,' : 'radial-gradient(circle,';
    set('skin-' + key, fn + value.colors.join(',') + ')');
  }
  for (const [section, group] of Object.entries(components)) {
    for (const [key, color] of Object.entries(group)) set('skin-' + section + '-' + key, color);
  }
  for (const [key, url] of Object.entries(images)) set('skin-' + key, 'url("' + url + '")');
  if (images.tonearm) arm.setAttribute('href', images.tonearm);
  phone.dataset.materials = [...Object.keys(images), ...Object.keys(materials),
    skin.legacyMini && images.vinylTexture && images.tonearm && 'splitMini',
    skin.glass && 'glass', skin.doubleRing && 'doubleRing'].filter(Boolean).join(' ');
}
