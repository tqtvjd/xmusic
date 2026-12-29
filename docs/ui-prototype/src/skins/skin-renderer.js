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
  if (!skin?.images.tonearm) arm.removeAttribute('href');
  delete phone.dataset.materials;
  delete phone.dataset.featureLayout;
  delete phone.dataset.chartArt;
  delete phone.dataset.ornamentMotion;
  delete phone.dataset.homeScene;
  delete phone.dataset.playerScene;
  document.documentElement.dataset.skin = id;
  if (!skin) return;
  const set = (name, value) => {
    const property = '--' + kebab(name);
    phone.style.setProperty(property, value);
    owned.add(property);
  };
  const { colors, materials, components:{ layout, ...components }, images } = skin;
  // H5 本地模板白名单，不向皮肤包开放样式或脚本注入。
  if (id === 'spring-2027' && materials.header && images.headerHome &&
      images.headerChart && images.headerLibrary) phone.dataset.homeScene = 'spring';
  if (id === 'spring-2027' && materials.player) phone.dataset.playerScene = 'spring';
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
