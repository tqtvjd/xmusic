// 仅覆盖手机容器的变量，退出时移除本次挂载的所有属性。
const owned = new Set();
const roleMap = { background:'bg', selectedContainer:'primary-container', onSelected:'on-primary-container',
  container:'surface-container', high:'surface-container-high' };
const kebab = name => name.replace(/[A-Z]/g, c => '-' + c.toLowerCase());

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
  const playerPreset = scenes?.player?.preset;
  if (playerPreset && playerPreset !== 'none' && materials.player) phone.dataset.playerScene = playerPreset;
  if (layout.feature) phone.dataset.featureLayout = layout.feature;
  if (layout.chartArt) phone.dataset.chartArt = layout.chartArt;
  if (layout.ornamentMotion) phone.dataset.ornamentMotion = layout.ornamentMotion;
  const palette = mode === 'amoled' ? { ...colors.dark, ...colors.amoled } : colors[mode];
  for (const [name, color] of Object.entries(palette)) set('color-' + (roleMap[name] || name), color);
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
