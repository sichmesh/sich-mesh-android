// SICH map inside the app: MapLibre GL JS over the phone's own tiles (sich://osm, sich://dem served by the app),
// the TAC style of sich-map in two looks, and the device's marks (me, nodes, points, SOS) as markers.
// The app drives it through window.SICH; it answers through window.Android (a JavascriptInterface).
import * as ML from './maplibre-gl.mjs';

const A = window.Android || { ready() {}, mark() {}, noGL() {}, log() {} };
const ORIGIN = 'https://sich.app';

// the device palette (phosphor) and the original TAC amber of sich-map
const LOOKS = {
  phos: { bg: '#050a05', earth: '#081008', forest: '#0c1a0c', water: '#020502', line: '#8fe388', hot: '#d2ffb0',
          highway: '#d2ffb0', major: '#8fe388', minor: '#4f7f4a', halo: '#050a05', hsHi: '#2c5a28', hsAcc: '#0f2a0e',
          road: '#8fe388', place: '#d2ffb0', sub: '#a9d9a2', water2: '#a9d9a2',
          bld: ['#1d3a1b', '#4f9a49', '#b8f0a8'], sky: '#050a05', horizon: '#14301a' },
  amber: { bg: '#060302', earth: '#0a0502', forest: '#140902', water: '#020101', line: '#ff8a1f', hot: '#ffc27a',
          highway: '#ffb347', major: '#e08a2c', minor: '#9a5a1c', halo: '#050201', hsHi: '#ff9a3a', hsAcc: '#3a1804',
          road: '#d08a40', place: '#ffc27a', sub: '#e59a4a', water2: '#e0a060',
          bld: ['#4d3615', '#a8742a', '#e8b25a'], sky: '#050201', horizon: '#3a1a06' },
};

const S = { map: null, look: 'phos', view: '2d', lang: 'uk', marks: new Map(), me: null, sel: null };

function nameExpr() { return ['coalesce', ['get', 'name:' + S.lang], ['get', 'name']]; }

function buildStyle() {
  const c = LOOKS[S.look], NAME = nameExpr();
  const R = ['Noto Sans Regular'], M = ['Noto Sans Medium'], I = ['Noto Sans Italic'];
  const IS_BUILDING = ['in', ['get', 'kind'], ['literal', ['building', 'building_part']]];
  const IS_ROAD = ['in', ['get', 'kind'], ['literal', ['highway', 'major_road', 'medium_road', 'minor_road']]];
  const FOREST = ['in', ['get', 'kind'], ['literal', ['wood', 'forest', 'nature_reserve']]];
  const H = ['coalesce', ['get', 'height'], 8];
  const isPeak = ['in', ['get', 'kind'], ['literal', ['peak', 'hill', 'volcano']]];
  const three = S.view !== '2d', bld = S.view === 'bld';
  const dem = { type: 'raster-dem', tiles: ['sich://dem/{z}/{x}/{y}'], tileSize: 512, maxzoom: 12, encoding: 'terrarium' };
  return {
    version: 8,
    glyphs: ORIGIN + '/fonts/{fontstack}/{range}.pbf',
    sources: {
      osm: { type: 'vector', tiles: ['sich://osm/{z}/{x}/{y}'], maxzoom: 15, attribution: '© OpenStreetMap · Protomaps' },
      dem: Object.assign({ attribution: '© Mapterhorn · Copernicus DEM' }, dem),
      hs: Object.assign({}, dem),
    },
    ...(three ? { terrain: { source: 'dem', exaggeration: 1.5 } } : {}),
    sky: { 'sky-color': c.sky, 'horizon-color': c.horizon, 'fog-color': c.bg, 'sky-horizon-blend': 0.7, 'horizon-fog-blend': 0.55, 'fog-ground-blend': 0.7, 'atmosphere-blend': 0 },
    layers: [
      { id: 'background', type: 'background', paint: { 'background-color': c.bg } },
      { id: 'earth', type: 'fill', source: 'osm', 'source-layer': 'earth', paint: { 'fill-color': c.earth } },
      { id: 'landuse-forest', type: 'fill', source: 'osm', 'source-layer': 'landuse', filter: FOREST, paint: { 'fill-color': c.forest, 'fill-opacity': 0.6 } },
      { id: 'landuse-outline', type: 'line', source: 'osm', 'source-layer': 'landuse', minzoom: 12,
        paint: { 'line-color': c.line, 'line-opacity': ['case', FOREST, 0.22, 0.1], 'line-width': 0.5 } },
      { id: 'hillshade', type: 'hillshade', source: 'hs', paint: { 'hillshade-exaggeration': 0.6, 'hillshade-shadow-color': '#000000',
        'hillshade-highlight-color': c.hsHi, 'hillshade-accent-color': c.hsAcc } },
      { id: 'water', type: 'fill', source: 'osm', 'source-layer': 'water', filter: ['==', ['geometry-type'], 'Polygon'], paint: { 'fill-color': c.water, 'fill-opacity': 0.92 } },
      { id: 'water-outline', type: 'line', source: 'osm', 'source-layer': 'water', filter: ['==', ['geometry-type'], 'Polygon'], paint: { 'line-color': c.line, 'line-opacity': 0.5, 'line-width': 0.8 } },
      { id: 'waterway', type: 'line', source: 'osm', 'source-layer': 'water', filter: ['all', ['==', ['geometry-type'], 'LineString'], ['!', ['has', 'tunnel']]],
        paint: { 'line-color': c.line, 'line-opacity': 0.5, 'line-width': ['interpolate', ['linear'], ['zoom'], 10, 0.5, 16, ['match', ['get', 'kind'], ['river', 'canal'], 2.5, 1]] } },
      { id: 'boundaries', type: 'line', source: 'osm', 'source-layer': 'boundaries', paint: { 'line-color': c.line, 'line-opacity': 0.5, 'line-width': 1, 'line-dasharray': [3, 2] } },
      { id: 'roads-path', type: 'line', source: 'osm', 'source-layer': 'roads', minzoom: 14, filter: ['==', ['get', 'kind'], 'path'],
        paint: { 'line-color': c.minor, 'line-opacity': 0.5, 'line-width': 0.6, 'line-dasharray': [2, 2] } },
      { id: 'roads-rail', type: 'line', source: 'osm', 'source-layer': 'roads', filter: ['==', ['get', 'kind'], 'rail'],
        paint: { 'line-color': c.minor, 'line-opacity': 0.6, 'line-width': 0.8, 'line-dasharray': [4, 2] } },
      { id: 'roads', type: 'line', source: 'osm', 'source-layer': 'roads', filter: IS_ROAD, layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: { 'line-color': ['match', ['get', 'kind'], 'highway', c.highway, ['major_road', 'medium_road'], c.major, c.minor],
          'line-opacity': ['match', ['get', 'kind'], 'minor_road', 0.7, 1],
          'line-width': ['interpolate', ['exponential', 1.5], ['zoom'], 9, ['match', ['get', 'kind'], 'highway', 1.2, ['major_road', 'medium_road'], 0.8, 0.3],
            18, ['match', ['get', 'kind'], 'highway', 7, ['major_road', 'medium_road'], 5, 2.5]] } },
      { id: 'buildings-outline', type: 'line', source: 'osm', 'source-layer': 'buildings', minzoom: 13, filter: IS_BUILDING,
        layout: { visibility: bld ? 'none' : 'visible' },
        paint: { 'line-color': c.line, 'line-opacity': 0.6, 'line-width': ['interpolate', ['linear'], ['zoom'], 13, 0.3, 17, 1] } },
      { id: 'buildings-3d', type: 'fill-extrusion', source: 'osm', 'source-layer': 'buildings', minzoom: 13, filter: IS_BUILDING,
        layout: { visibility: bld ? 'visible' : 'none' },
        paint: { 'fill-extrusion-color': ['interpolate', ['linear'], H, 0, c.bld[0], 40, c.bld[1], 120, c.bld[2]],
          'fill-extrusion-height': H, 'fill-extrusion-base': ['coalesce', ['get', 'min_height'], 0], 'fill-extrusion-opacity': 0.88, 'fill-extrusion-vertical-gradient': true } },
      { id: 'peaks-ring', type: 'circle', source: 'osm', 'source-layer': 'pois', minzoom: 11, filter: isPeak,
        paint: { 'circle-radius': ['interpolate', ['linear'], ['zoom'], 11, 4, 16, 9], 'circle-color': c.line, 'circle-opacity': 0.12, 'circle-blur': 0.4,
          'circle-stroke-color': c.line, 'circle-stroke-width': 1.5, 'circle-stroke-opacity': 0.95, 'circle-pitch-alignment': 'map' } },
      { id: 'peaks-label', type: 'symbol', source: 'osm', 'source-layer': 'pois', minzoom: 11, filter: isPeak,
        layout: { 'text-field': ['case', ['has', 'elevation'], ['concat', ['to-string', ['round', ['get', 'elevation']]], ' m', ['case', ['has', 'name'], ['concat', '\n', NAME], '']], NAME],
          'text-font': M, 'text-size': 11, 'text-offset': [0, 1.3], 'text-anchor': 'top' },
        paint: { 'text-color': c.hot, 'text-halo-color': c.halo, 'text-halo-width': 1.6 } },
      { id: 'label-waterway', type: 'symbol', source: 'osm', 'source-layer': 'water', filter: ['all', ['has', 'name'], ['==', ['geometry-type'], 'LineString']],
        layout: { 'text-field': NAME, 'text-font': I, 'text-size': ['interpolate', ['linear'], ['zoom'], 10, 11, 16, 14], 'symbol-placement': 'line', 'text-letter-spacing': 0.1 },
        paint: { 'text-color': c.water2, 'text-halo-color': c.halo, 'text-halo-width': 1.4 } },
      { id: 'label-water', type: 'symbol', source: 'osm', 'source-layer': 'water', filter: ['all', ['has', 'name'], ['!=', ['geometry-type'], 'LineString']],
        layout: { 'text-field': NAME, 'text-font': I, 'text-size': ['interpolate', ['linear'], ['zoom'], 10, 11, 16, 14], 'text-letter-spacing': 0.1 },
        paint: { 'text-color': c.water2, 'text-halo-color': c.halo, 'text-halo-width': 1.4 } },
      { id: 'label-roads', type: 'symbol', source: 'osm', 'source-layer': 'roads', minzoom: 14, filter: ['all', ['has', 'name'], ['!=', ['get', 'kind'], 'rail']],
        layout: { 'text-field': NAME, 'text-font': R, 'text-size': ['interpolate', ['linear'], ['zoom'], 14, 10, 18, 13], 'symbol-placement': 'line' },
        paint: { 'text-color': c.road, 'text-halo-color': c.halo, 'text-halo-width': 1.5 } },
      { id: 'label-places', type: 'symbol', source: 'osm', 'source-layer': 'places',
        filter: ['all', ['in', ['get', 'kind'], ['literal', ['locality', 'macrohood', 'neighbourhood', 'region', 'country']]],
          ['>=', ['zoom'], ['+', ['coalesce', ['get', 'min_zoom'], 0], ['match', ['get', 'kind'], 'neighbourhood', 1, 0]]]],
        layout: { 'text-field': NAME, 'text-font': M,
          'text-size': ['interpolate', ['linear'], ['zoom'], 8, ['match', ['get', 'kind'], ['country', 'region'], 16, 'locality', 13, 'macrohood', 12, 11],
            14, ['match', ['get', 'kind'], ['country', 'region'], 16, 'locality', 18, 'macrohood', 14, 12]],
          'text-transform': ['match', ['get', 'kind'], ['neighbourhood', 'macrohood'], 'uppercase', 'none'],
          'text-letter-spacing': ['match', ['get', 'kind'], ['neighbourhood', 'macrohood'], 0.12, 0.02], 'symbol-sort-key': ['get', 'sort_key'] },
        paint: { 'text-color': ['match', ['get', 'kind'], ['neighbourhood', 'macrohood'], c.sub, c.place], 'text-halo-color': c.halo, 'text-halo-width': 1.8 } },
    ],
  };
}

// the app serves the tiles: 200 = the tile, 204 = none here (not saved and no internet)
ML.addProtocol('sich', (p, ac) => {
  const q = /^sich:\/\/(osm|dem)\/(\d+)\/(\d+)\/(\d+)/.exec(p.url);
  if (!q) return Promise.reject(new Error('bad tile url'));
  return fetch(ORIGIN + '/t/' + q[1] + '/' + q[2] + '/' + q[3] + '/' + q[4], { signal: ac.signal }).then((r) => {
    if (q[1] === 'osm') return r.status === 200 ? r.arrayBuffer().then((b) => ({ data: b })) : { data: new ArrayBuffer(0) };
    if (r.status !== 200) throw new Error('no relief here');
    return r.blob().then((b) => createImageBitmap(b)).then((bm) => ({ data: bm }));
  });
});

function hasWebGL2() {
  try { const g = document.createElement('canvas').getContext('webgl2'); return !!g; } catch (e) { return false; }
}

const KIND_COLOR = { node: '#8fe388', old: '#3f6e3b', point: '#9fd8ff', sos: '#ff6b5e' };

function markerEl(m) {
  const el = document.createElement('div');
  el.className = 'mk ' + m.kind + (m.old ? ' old' : '');
  el.style.setProperty('--c', m.old ? KIND_COLOR.old : KIND_COLOR[m.kind]);
  el.style.setProperty('--t', m.kind === 'sos' ? '#ffb3aa' : m.old ? '#4f7f4a' : '#c4f0b0');
  el.innerHTML = '<i></i><b></b>';
  el.querySelector('b').textContent = m.name;
  el.addEventListener('click', (e) => { e.stopPropagation(); A.mark(m.key); });
  return el;
}

const SICH = window.SICH = {
  /** First view: o = { look, view, lang, center: [lon, lat], zoom, bounds: [w, s, e, n] | null } */
  start(o) {
    if (!hasWebGL2()) { A.noGL(); return; }
    S.look = o.look || 'phos'; S.view = o.view || '2d'; S.lang = o.lang || 'uk';
    ML.setWorkerUrl(ORIGIN + '/map/maplibre-gl-worker.mjs');
    const opts = { container: 'map', style: buildStyle(), attributionControl: { compact: true }, maxZoom: 18, minZoom: 1,
      maxPitch: 75, fadeDuration: 0, center: o.center || [30.52, 50.45], zoom: o.zoom || 5, pitch: S.view === '2d' ? 0 : 58 };
    if (o.bounds) { opts.bounds = [[o.bounds[0], o.bounds[1]], [o.bounds[2], o.bounds[3]]]; delete opts.center; delete opts.zoom; }
    const map = S.map = new ML.Map(opts);
    map.addControl(new ML.ScaleControl({ unit: 'metric' }), 'bottom-left');
    map.on('error', (e) => { if (!(e && (e.tile || e.sourceId))) A.log(String(e && e.error ? e.error.message : e)); });
    map.on('click', () => { if (S.sel) A.mark(''); });
    map.on('load', () => A.log('map loaded'));
    SICH.gestures();
  },
  gestures() {
    const m = S.map, three = S.view !== '2d';
    if (three) { m.dragRotate.enable(); m.touchZoomRotate.enableRotation(); m.touchPitch.enable(); }
    else { m.dragRotate.disable(); m.touchZoomRotate.disableRotation(); m.touchPitch.disable(); }
  },
  setView(v) {
    if (!S.map || v === S.view) return;
    S.view = v; S.map.setStyle(buildStyle(), { diff: true });
    S.map.setTerrain(v === '2d' ? null : { source: 'dem', exaggeration: 1.5 });
    S.map.easeTo({ pitch: v === '2d' ? 0 : 58, bearing: v === '2d' ? 0 : S.map.getBearing(), duration: 700 });
    SICH.gestures();
  },
  setLook(l) {
    if (!S.map || l === S.look) return;
    S.look = l; S.map.setStyle(buildStyle(), { diff: true });
  },
  flyTo(lon, lat, zoom) { if (S.map) S.map.flyTo({ center: [lon, lat], zoom: Math.max(S.map.getZoom(), zoom || 14), duration: 900 }); },
  fit(w, s, e, n) { if (S.map) S.map.fitBounds([[w, s], [e, n]], { padding: 30, duration: 700 }); },
  /** The marks: o = { me: { lat, lon } | null, marks: [{ key, kind: node|point|sos, name, lat, lon, old }] } */
  setMarks(o) {
    if (!S.map) return;
    const seen = new Set();
    for (const m of o.marks || []) {
      seen.add(m.key);
      let rec = S.marks.get(m.key);
      if (rec && (rec.kind !== m.kind || rec.old !== m.old || rec.name !== m.name)) { rec.mk.remove(); rec = null; }
      if (!rec) {
        rec = { mk: new ML.Marker({ element: markerEl(m), anchor: 'center' }).setLngLat([m.lon, m.lat]).addTo(S.map), kind: m.kind, old: m.old, name: m.name };
        S.marks.set(m.key, rec);
      } else rec.mk.setLngLat([m.lon, m.lat]);
      rec.mk.getElement().classList.toggle('sel', S.sel === m.key);
    }
    for (const [k, rec] of S.marks) if (!seen.has(k)) { rec.mk.remove(); S.marks.delete(k); }
    if (o.me) {
      if (!S.me) {
        const el = document.createElement('div'); el.className = 'me';
        el.innerHTML = '<svg viewBox="0 0 24 24"><path d="M12 2.5l7 18-7-4.5-7 4.5z" fill="#d2ffb0" stroke="#050a05" stroke-width="1.2" stroke-linejoin="round"/></svg>';
        S.me = new ML.Marker({ element: el, anchor: 'center' }).setLngLat([o.me.lon, o.me.lat]).addTo(S.map);
      } else S.me.setLngLat([o.me.lon, o.me.lat]);
    } else if (S.me) { S.me.remove(); S.me = null; }
  },
  select(key) {
    S.sel = key || null;
    for (const [k, rec] of S.marks) rec.mk.getElement().classList.toggle('sel', k === S.sel);
  },
  /** The area inside a frame (CSS px from the edges of the view) as [w, s, e, n]. */
  frame(l, t, r, b) {
    const m = S.map; if (!m) return null;
    const c = m.getContainer(), W = c.clientWidth, Hh = c.clientHeight;
    const a = m.unproject([l, t]), z = m.unproject([W - r, Hh - b]);
    return JSON.stringify([Math.min(a.lng, z.lng), Math.min(a.lat, z.lat), Math.max(a.lng, z.lng), Math.max(a.lat, z.lat)]);
  },
  zoom() { return S.map ? S.map.getZoom() : 0; },
};

A.ready();
