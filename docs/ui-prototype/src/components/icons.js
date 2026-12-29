import { registerGlobals } from '../core/registry.js';

function lineIcon(path, size = 20) {
  return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${path}"/></svg>`;
}

const ICONS = {
  warningTriangle: (size = 24) => lineIcon('M10.3 4a2 2 0 0 1 3.4 0l8 14a2 2 0 0 1-1.7 3H4a2 2 0 0 1-1.7-3zM12 9v4m0 4h.01', size),
  settings: `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M10.1 2.5Q10.2 2 10.8 2H13.2Q13.8 2 13.9 2.5L14.4 4.5Q16 5 17.2 6.1L19.2 5.5Q19.8 5.3 20.1 5.8L21.3 7.9Q21.6 8.4 21.2 8.8L19.7 10.3Q20.1 12 19.7 13.7L21.2 15.2Q21.6 15.6 21.3 16.1L20.1 18.2Q19.8 18.7 19.2 18.5L17.2 17.9Q16 19 14.4 19.5L13.9 21.5Q13.8 22 13.2 22H10.8Q10.2 22 10.1 21.5L9.6 19.5Q8 19 6.8 17.9L4.8 18.5Q4.2 18.7 3.9 18.2L2.7 16.1Q2.4 15.6 2.8 15.2L4.3 13.7Q3.9 12 4.3 10.3L2.8 8.8Q2.4 8.4 2.7 7.9L3.9 5.8Q4.2 5.3 4.8 5.5L6.8 6.1Q8 5 9.6 4.5Z"/>
    <circle cx="12" cy="12" r="3.2"/>
  </svg>`,
  feedback: `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M4.5 6.5A2.5 2.5 0 0 1 7 4h10a2.5 2.5 0 0 1 2.5 2.5v7A2.5 2.5 0 0 1 17 16H9.8l-4 3.4a.6.6 0 0 1-1-.46V16A2.5 2.5 0 0 1 4.5 13.5Z"/>
    <path d="M8.5 8.8h7M8.5 12h4.5"/>
  </svg>`,
  check: lineIcon('M5 12l4 4L19 6', 14),
  autoUpdate: lineIcon('M20 9a8.5 8.5 0 1 0 0 6M20 4v5h-5M12 8v4l3 2', 26),
  groups: lineIcon('M4 6h2m4 0h10M4 12h2m4 0h10M4 18h2m4 0h10', 22),
  filterFunnel: (size = 14) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 5h16l-6.2 7.2v5.3l-3.6 1.5v-6.8z"/></svg>`,
  playRounded: (size = 12) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><path d="M8.5 6.8v10.4c0 .95 1.05 1.52 1.84 1l7.9-5.2a1.2 1.2 0 0 0 0-2l-7.9-5.2c-.79-.52-1.84.05-1.84 1z"/></svg>`,
  headphonesRounded: (size = 12) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M4.5 13.5v-1.5a7.5 7.5 0 0 1 15 0v1.5"/><rect x="3.5" y="13.5" width="3.5" height="6" rx="1.75" fill="currentColor" stroke="none"/><rect x="17" y="13.5" width="3.5" height="6" rx="1.75" fill="currentColor" stroke="none"/></svg>`,
  plusRounded: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"><path d="M12 6v12M6 12h12"/></svg>`,
  sourceImport: (size = 22) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 4v10"/><path d="M8 10.5l4 4 4-4"/><path d="M5 16.5v2A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5v-2"/></svg>`,
  arrowRight: `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12h13"/><path d="M13 6l6 6-6 6"/></svg>`,
  backRounded: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 6l-6 6 6 6"/></svg>`,
  closeRounded: lineIcon('M6 6l12 12M18 6 6 18', 20),
  clock: (size = 22) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg>`,
  searchRounded: (size = 18, color = 'currentColor') => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="${color}" stroke-width="2.1" stroke-linecap="round"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>`,
  trashRounded: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4.5 7h15"/><path d="M9.5 4.2h5"/><path d="M6.8 7l.9 11.4a2 2 0 0 0 2 1.8h4.6a2 2 0 0 0 2-1.8L17.2 7"/><path d="M10.2 11.2v4.8M13.8 11.2v4.8"/></svg>`,
  chevronRight: `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--color-on-surface-variant)" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M9.5 6.5l5.5 5.5-5.5 5.5"/></svg>`,
  playCircle: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" aria-hidden="true">
    <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
    <path d="M10 8.7v6.6a.6.6 0 0 0 .9.5l5-3.3a.6.6 0 0 0 0-1l-5-3.3a.6.6 0 0 0-.9.5Z" fill="currentColor" stroke="none"/>
  </svg>`,
  smartSkip: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
    <path d="M8.6 9v6a.55.55 0 0 0 .85.46l4.4-3a.55.55 0 0 0 0-.92l-4.4-3a.55.55 0 0 0-.85.46Z" fill="currentColor" stroke="none"/>
    <path d="M15.6 8.8v6.4"/>
  </svg>`,
  autoSwitchSource: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
    <path d="M8.2 10.2h7.6l-2.6-2.4" stroke-width="1.65"/>
    <path d="M15.8 13.8H8.2l2.6 2.4" stroke-width="1.65"/>
  </svg>`,
  switchSourceAction: `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.15" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 9.2h16l-3.6-3.6M20 14.8H4l3.6 3.6"/></svg>`,
  importLink: (size = 18) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10 13a5 5 0 0 0 7.07 0l2.12-2.12a5 5 0 0 0-7.07-7.07L10.9 5"/><path d="M14 11a5 5 0 0 0-7.07 0L4.8 13.12a5 5 0 0 0 7.07 7.07L13.1 19"/></svg>`,
  desktopWidget: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="3.5" y="3.5" width="17" height="17" rx="2.3" fill="currentColor" fill-opacity="0.14"/>
    <rect x="6" y="8.2" width="6" height="6" rx="0.8" stroke-width="1.7"/>
    <path d="M14.5 9.6h3M14.5 12.8h2.2M6.8 17.2h10.4" stroke-width="1.7"/>
  </svg>`,
  desktopLyric: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="3.5" y="3.5" width="17" height="17" rx="2.8" fill="currentColor" fill-opacity="0.14"/>
    <path d="M7.2 8.8h5.8M7.2 12.6h3.2" stroke-width="1.7"/>
    <circle cx="13.8" cy="15.6" r="2" stroke-width="1.7"/>
    <path d="M15.8 15.6V10.6h1.8" stroke-width="1.7"/>
  </svg>`,
  bluetoothLyric: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
    <path d="M8.8 9.2l6.2 5.6-3.2 2.8V6.4l3.2 2.8-6.2 5.6" stroke-width="1.7"/>
  </svg>`,
  backgroundProtection: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M12 3.2l6.8 2.8v5.5c0 4.6-2.9 7.8-6.8 9.3-3.9-1.5-6.8-4.7-6.8-9.3V6L12 3.2z" fill="currentColor" fill-opacity="0.14"/>
    <path d="M9.1 12.1l2 2.1 4-4.2" stroke-width="1.85"/>
  </svg>`,
  audioEffects: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.14"/>
    <path d="M8 16.5v-3.2M8 9.7V7.5M12 16.5V12.5M12 8.9V7.5M16 16.5v-1.8M16 11.1V7.5" stroke-width="1.85"/>
    <circle cx="8" cy="11.5" r="1.5" fill="currentColor"/>
    <circle cx="12" cy="10.7" r="1.5" fill="currentColor"/>
    <circle cx="16" cy="12.9" r="1.5" fill="currentColor"/>
  </svg>`,
  backupTransfer: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <rect x="3.5" y="4.2" width="17" height="15.6" rx="2" fill="currentColor" fill-opacity="0.14"/>
    <path d="M7.4 11.1l2.7-2.6v7" stroke-width="1.65"/>
    <path d="M13.9 8.5v7l2.7-2.6" stroke-width="1.65"/>
  </svg>`,
  storage: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true">
    <g fill="currentColor" fill-opacity="0.14">
      <rect x="3.5" y="3.6" width="17" height="4" rx="1.4"/>
      <rect x="3.5" y="10" width="17" height="4" rx="1.4"/>
      <rect x="3.5" y="16.4" width="17" height="4" rx="1.4"/>
    </g>
    <path d="M6.8 5.6h.5m-.5 6.4h.5m-.5 6.4h.5"/>
  </svg>`,
  cloudTransfer: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M6.2 19.5a4.5 4.5 0 0 1-.8-8.93 6.5 6.5 0 0 1 12.55-.48A4.71 4.71 0 0 1 18 19.5Z" fill="currentColor" fill-opacity="0.14"/>
    <path d="M7 12.2l3.1-2.1v6.3" stroke-width="1.65"/>
    <path d="M13.9 10.1v6.3l2.7-2.4" stroke-width="1.65"/>
  </svg>`,
  cloud: (symbol, size) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 19a5 5 0 0 1-.5-10A7 7 0 0 1 19 10a4.5 4.5 0 0 1-.5 9Z"/><path d="${symbol}"/></svg>`,
  agreement: `<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M6.5 3.5h7.2L18.5 8v12.5a1.5 1.5 0 0 1-1.5 1.5h-10a1.5 1.5 0 0 1-1.5-1.5v-15a1.5 1.5 0 0 1 1.5-1.5Z" fill="currentColor" fill-opacity="0.14"/>
    <path d="M13.5 3.8V8h4.2"/>
    <path d="M9 12h6M9 15.5h6"/>
  </svg>`,
  visibility: (visible) => `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true"><path d="M2 12s4-6 10-6 10 6 10 6-4 6-10 6-10-6-10-6Z"/><circle cx="12" cy="12" r="2.5"/>${visible ? '<path d="M3 3l18 18"/>' : ''}</svg>`,
  chevronDown: `<svg class="chevron" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M6 9l6 6 6-6"/></svg>`,
  moreVert: `<svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="12" cy="5.5" r="1.7"/><circle cx="12" cy="12" r="1.7"/><circle cx="12" cy="18.5" r="1.7"/></svg>`,
  playNext: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 6h11M4 11h8M4 16h8"/><path d="M16 11.5v7l5-3.5-5-3.5z" fill="currentColor" stroke="none"/></svg>`,
  queueTail: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 6h14M4 11h10M4 16h7"/><path d="M17 13v6M14 16h6"/></svg>`,
  heartAction: (filled) => filled
    ? `<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M19.5 12.572l-7.5 7.428-7.5-7.428A5 5 0 1 1 12 6.006a5 5 0 1 1 7.5 6.572z"/></svg>`
    : `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19.5 12.572l-7.5 7.428-7.5-7.428A5 5 0 1 1 12 6.006a5 5 0 1 1 7.5 6.572z"/></svg>`,
  editRounded: `<svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"/><path d="M16.5 3.5a2.12 2.12 0 1 1 3 3L7 19l-4 1 1-4 12.5-12.5z"/></svg>`,
  artistAction: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0"/></svg>`,
  albumAction: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.6"/></svg>`,
  folder: (size = 20) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 6.5A2 2 0 0 1 5.5 4.5h4.2l2 2.2h6.8a2 2 0 0 1 2 2v8.8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"/></svg>`,
  localMusic: (size = 22) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="6.5" y="2.8" width="11" height="18.4" rx="2.4" fill="currentColor" fill-opacity="0.12"/><path d="M12.5 7.5v6.4a2.1 2.1 0 1 1-1.6-2.04V8.8l3.6-1v2.1"/></svg>`,
  refreshScan: (size = 20) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 11a8 8 0 0 0-14.4-4.8L4 8"/><path d="M4 4v4h4"/><path d="M4 13a8 8 0 0 0 14.4 4.8L20 16"/><path d="M20 20v-4h-4"/></svg>`,
  sliders: (size = 20) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 7h4m4 0h8M4 12h10m4 0h2M4 17h6m4 0h6"/><circle cx="10" cy="7" r="2"/><circle cx="16" cy="12" r="2"/><circle cx="12" cy="17" r="2"/></svg>`,
  fileAudio: (size = 20) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14 3.5H7.5a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2h9a2 2 0 0 0 2-2V8z"/><path d="M14 3.5V8h4.5"/><path d="M12.5 11.2v4.6a1.7 1.7 0 1 1-1.3-1.65V12l2.8-.8"/></svg>`,
  sortLines: (size = 15) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 7h12M4 12h9M4 17h6"/><path d="M18 9v10m0 0-3-3m3 3 3-3"/></svg>`
};

let selectedLogoId = 'vinyl-wave';

function getLogoSvg(id, size) {
  const gid = `xm_${id}_${size}`;
  if (id === 'vinyl-wave') {
    return `
      <svg width="${size}" height="${size}" viewBox="0 0 120 120" fill="none" xmlns="http://www.w3.org/2000/svg">
        <defs>
          <linearGradient id="${gid}_bg" x1="12" y1="8" x2="108" y2="112" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="var(--color-primary)"/>
            <stop offset="100%" stop-color="var(--color-on-primary-container)"/>
          </linearGradient>
          <linearGradient id="${gid}_shine" x1="20" y1="12" x2="90" y2="90" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.28"/>
            <stop offset="100%" stop-color="#FFFFFF" stop-opacity="0"/>
          </linearGradient>
        </defs>
        <rect x="4" y="4" width="112" height="112" rx="30" fill="url(#${gid}_bg)"/>
        <rect x="4" y="4" width="112" height="112" rx="30" fill="url(#${gid}_shine)"/>
        <circle cx="60" cy="60" r="42" stroke="#FFFFFF" stroke-opacity="0.16" stroke-width="2"/>
        <circle cx="60" cy="60" r="32" stroke="#FFFFFF" stroke-opacity="0.12" stroke-width="1.5"/>
        <path d="M38 38L82 82" stroke="#FFFFFF" stroke-width="13" stroke-linecap="round"/>
        <path d="M82 38L38 82" stroke="#FFFFFF" stroke-opacity="0.90" stroke-width="13" stroke-linecap="round"/>
        <circle cx="60" cy="60" r="7" fill="var(--color-primary)"/>
        <circle cx="60" cy="60" r="3.2" fill="#FFFFFF"/>
      </svg>
    `;
  }
  if (id === 'fluid-note') {
    return `
      <svg width="${size}" height="${size}" viewBox="0 0 120 120" fill="none" xmlns="http://www.w3.org/2000/svg">
        <defs>
          <linearGradient id="${gid}_bg" x1="10" y1="10" x2="110" y2="110" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#1E2028"/>
            <stop offset="100%" stop-color="#121316"/>
          </linearGradient>
          <linearGradient id="${gid}_accent" x1="28" y1="28" x2="92" y2="92" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="var(--color-primary)"/>
            <stop offset="100%" stop-color="#FF8FA3"/>
          </linearGradient>
        </defs>
        <rect x="4" y="4" width="112" height="112" rx="30" fill="url(#${gid}_bg)"/>
        <path d="M36 36L84 84" stroke="url(#${gid}_accent)" stroke-width="13" stroke-linecap="round"/>
        <path d="M84 36L45 75" stroke="#FFFFFF" stroke-width="13" stroke-linecap="round"/>
        <circle cx="38" cy="81" r="10.5" fill="#FFFFFF"/>
        <circle cx="84" cy="36" r="5" fill="var(--color-primary)"/>
      </svg>
    `;
  }
  return `
    <svg width="${size}" height="${size}" viewBox="0 0 120 120" fill="none" xmlns="http://www.w3.org/2000/svg">
      <defs>
        <linearGradient id="${gid}_bg" x1="16" y1="10" x2="106" y2="110" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stop-color="var(--color-primary)"/>
          <stop offset="100%" stop-color="#22242B"/>
        </linearGradient>
      </defs>
      <rect x="4" y="4" width="112" height="112" rx="30" fill="url(#${gid}_bg)"/>
      <circle cx="60" cy="60" r="38" fill="#121316" fill-opacity="0.72" stroke="#FFFFFF" stroke-opacity="0.22" stroke-width="2"/>
      <path d="M41 41L79 79M79 41L41 79" stroke="#FFFFFF" stroke-opacity="0.28" stroke-width="10" stroke-linecap="round"/>
      <path d="M51 45.5v29c0 3.2 3.5 5.1 6.2 3.4l23.5-14.5c2.6-1.6 2.6-5.2 0-6.8L57.2 42.1c-2.7-1.7-6.2.2-6.2 3.4z" fill="#FFFFFF"/>
    </svg>
  `;
}

function selectLogo(id) {
  selectedLogoId = id;
  renderLogoShowcase();
}

function renderLogoShowcase() {
  const activeBox = document.getElementById('console-active-logo');
  if (activeBox) activeBox.innerHTML = getLogoSvg(selectedLogoId, 48);

  const box = document.getElementById('console-logo-showcase');
  if (!box) return;
  const options = [
    { id: 'vinyl-wave', name: 'A · 声波黑胶', desc: '黑胶环 + 圆润 X' },
    { id: 'fluid-note', name: 'B · 流体音符', desc: '暗底高对比音符 X' },
    { id: 'prism-play', name: 'C · 棱镜播放', desc: '唱片 + 圆润播放' }
  ];
  box.innerHTML = options.map(opt => `
    <div class="logo-option ${selectedLogoId === opt.id ? 'active' : ''}" onclick="selectLogo('${opt.id}')">
      <div class="logo-mini-row">
        ${getLogoSvg(opt.id, 46)}
        ${getLogoSvg(opt.id, 24)}
      </div>
      <div class="logo-name">${opt.name}</div>
      <div class="logo-desc">${opt.desc}</div>
    </div>
  `).join('');
}

registerGlobals({
  ICONS,
  lineIcon,
  getLogoSvg,
  selectLogo,
  renderLogoShowcase,
});

export {
  ICONS,
  lineIcon,
  getLogoSvg,
  selectLogo,
  renderLogoShowcase,
};
