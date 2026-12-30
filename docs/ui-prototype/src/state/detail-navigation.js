import { state } from './store.js';
import { navigate } from './detail-history.js';

function scroller(type) {
  return document.querySelector('#overlay-' + type + '-detail .detail-scroll');
}

function snapshot() {
  const type = state.selectedArtistDetail ? 'artist' : 'album';
  const data = state.selectedArtistDetail || state.selectedAlbumDetail;
  if (!data) return null;
  return {
    type, data, scroll: scroller(type)?.scrollTop || 0,
    tab: state.artistDetailTab,
    expanded: state[type + 'BioExpanded'],
    search: state[type + 'DetailSearchOpen'],
    query: state[type + 'DetailSearchQuery']
  };
}

function display(page) {
  state.selectedArtistDetail = page?.type === 'artist' ? page.data : null;
  state.selectedAlbumDetail = page?.type === 'album' ? page.data : null;
  if (page) {
    state.artistDetailTab = page.tab ?? 'songs';
    state[page.type + 'BioExpanded'] = page.expanded ?? false;
    state[page.type + 'DetailSearchOpen'] = page.search ?? false;
    state[page.type + 'DetailSearchQuery'] = page.query ?? '';
  }
  syncChromeVisibility();
  renderArtistDetail();
  renderAlbumDetail();
  const list = page && scroller(page.type);
  if (list) list.scrollTop = page.scroll || 0;
}

export function visitDetail(type, data) {
  let current = snapshot();
  if (state.isFullPlayerOpen && !state.playerOrigin) {
    state.playerOrigin = { current, history: state.detailBackStack };
    state.detailBackStack = [];
    current = null;
  }
  const page = navigate(state.detailBackStack, current, { type, data });
  if (page !== current) display(page);
}

export function backDetail() {
  if (state.selectedArtistDetail && state.artistDetailSearchOpen) return setArtistSearchOpen(false);
  if (state.selectedAlbumDetail && state.albumDetailSearchOpen) return setAlbumSearchOpen(false);
  let page = state.detailBackStack.pop();
  if (!page && state.playerOrigin) {
    page = state.playerOrigin.current;
    state.detailBackStack = state.playerOrigin.history;
    state.playerOrigin = null;
  }
  display(page);
}
