const fs = require('fs');

const W = 1000;
const H = 820;
const OX = 500;
const OY = 430;
const C = Math.sqrt(3) / 2;
const S = 0.5;

const pt = (x, y, z = 0) => [OX + (x - y) * C, OY + (x + y) * S - z];
const poly = (points, fill, stroke = '#cbd3dc', width = 1, opacity = 1, extra = '') =>
  `<polygon points="${points
    .map(([x, y, z]) => pt(x, y, z).map((n) => n.toFixed(1)).join(','))
    .join(' ')}" fill="${fill}" stroke="${stroke}" stroke-width="${width}" opacity="${opacity}" ${extra}/>`;

const line = (a, b, stroke = '#cbd3dc', width = 1, opacity = 1, dash = '') => {
  const p1 = pt(...a);
  const p2 = pt(...b);
  return `<line x1="${p1[0].toFixed(1)}" y1="${p1[1].toFixed(1)}" x2="${p2[0].toFixed(1)}" y2="${p2[1].toFixed(1)}" stroke="${stroke}" stroke-width="${width}" opacity="${opacity}" ${dash ? `stroke-dasharray="${dash}"` : ''}/>`;
};

const circle = (x, y, z, r, fill, opacity = 1, extra = '') => {
  const p = pt(x, y, z);
  return `<circle cx="${p[0].toFixed(1)}" cy="${p[1].toFixed(1)}" r="${r}" fill="${fill}" opacity="${opacity}" ${extra}/>`;
};

function box({ x, y, z = 0, w, d, h, top = 'url(#topFace)', left = '#e7ebf0', right = '#d7dde5', stroke = '#c8d1dc', sw = 1, opacity = 1 }) {
  return `<g opacity="${opacity}">
    ${poly([[x, y + d, z + h], [x + w, y + d, z + h], [x + w, y + d, z], [x, y + d, z]], left, stroke, sw)}
    ${poly([[x + w, y, z + h], [x + w, y + d, z + h], [x + w, y + d, z], [x + w, y, z]], right, stroke, sw)}
    ${poly([[x, y, z + h], [x + w, y, z + h], [x + w, y + d, z + h], [x, y + d, z + h]], top, stroke, sw)}
  </g>`;
}

function slats(x, y, z, w, d, h, count, plane = 'y') {
  let out = '';
  for (let i = 1; i < count; i += 1) {
    const zz = z + (h * i) / count;
    if (plane === 'y') out += line([x + 5, y + d, zz], [x + w - 5, y + d, zz], '#d9e0e7', 1, 0.9);
    else out += line([x + w, y + 5, zz], [x + w, y + d - 5, zz], '#d9e0e7', 1, 0.9);
  }
  return out;
}

function rack(x, y, w, d, h, leds = 3) {
  let out = box({ x, y, z: 14, w, d, h, top: '#ffffff' });
  out += slats(x, y, 14, w, d, h, Math.max(5, Math.round(h / 18)), 'y');
  out += line([x + 8, y + d - 5, 14 + h], [x + w - 8, y + d - 5, 14 + h], '#0b7cf5', 2, 0.55);
  for (let i = 0; i < leds; i += 1) {
    out += circle(x + w * (0.62 + i * 0.1), y + d, 14 + h - 14 - i * 8, 2.1, '#0b7cf5', 1, 'filter="url(#glow)"');
  }
  return out;
}

const platform = box({
  x: -300,
  y: -190,
  z: 0,
  w: 600,
  d: 380,
  h: 14,
  top: '#fcfdff',
  left: '#e5e9ee',
  right: '#d3dae2',
  stroke: '#c6cfda',
  sw: 1.2,
});

const grid = (() => {
  let out = '';
  for (let i = -260; i <= 260; i += 52) {
    out += line([i, -170, 14.2], [i, 170, 14.2], '#dfe5eb', 1, 0.5);
  }
  for (let j = -160; j <= 160; j += 52) {
    out += line([-280, j, 14.2], [280, j, 14.2], '#dfe5eb', 1, 0.5);
  }
  return out;
})();

const cables = (() => {
  const path = (points, opacity = 0.45, dash = '5 7') => {
    const d = points
      .map(([x, y, z], i) => `${i === 0 ? 'M' : 'L'} ${pt(x, y, z).map((n) => n.toFixed(1)).join(' ')}`)
      .join(' ');
    return `<path d="${d}" fill="none" stroke="#0b7cf5" stroke-width="2" opacity="${opacity}" stroke-dasharray="${dash}" stroke-linecap="round"/>`;
  };
  return [
    path([[-180, -40, 15], [-160, 0, 15], [-110, 30, 15], [-40, 55, 15]]),
    path([[-100, -40, 15], [-80, 0, 15], [-40, 25, 15]]),
    path([[-20, -40, 15], [-10, -5, 15], [-5, 35, 15]]),
    path([[80, -10, 15], [50, 25, 15], [10, 50, 15]]),
    path([[-160, -120, 15], [-120, -80, 15], [-80, -30, 15]], 0.3),
  ].join('');
})();

const core = (() => {
  let out = box({ x: -70, y: 26, z: 14, w: 140, d: 108, h: 46, top: '#ffffff' });
  out += poly(
    [[-55, 40, 61], [55, 40, 61], [55, 115, 61], [-55, 115, 61]],
    '#eaf4ff',
    '#0b7cf5',
    1.2,
    0.95,
  );
  out += line([-44, 54, 61.2], [42, 54, 61.2], '#0b7cf5', 3, 0.8);
  out += line([-44, 66, 61.2], [18, 66, 61.2], '#0b7cf5', 2, 0.45);
  out += line([-44, 78, 61.2], [32, 78, 61.2], '#0b7cf5', 2, 0.3);
  out += circle(38, 92, 61.4, 4, '#0b7cf5', 1, 'filter="url(#glow)"');
  const halo = pt(0, 80, 84);
  out += `<ellipse cx="${halo[0].toFixed(1)}" cy="${halo[1].toFixed(1)}" rx="118" ry="42" fill="none" stroke="#0b7cf5" stroke-width="1.5" opacity="0.35" stroke-dasharray="3 7"/>`;
  out += `<ellipse cx="${halo[0].toFixed(1)}" cy="${halo[1].toFixed(1)}" rx="84" ry="30" fill="none" stroke="#7dbdff" stroke-width="1" opacity="0.35"/>`;
  return out;
})();

const clouds = (() => {
  const cloud = (x, y, z, w, d, h) => {
    let out = box({
      x,
      y,
      z,
      w,
      d,
      h,
      top: 'rgba(255,255,255,0.92)',
      left: 'rgba(235,241,248,0.9)',
      right: 'rgba(219,229,240,0.9)',
      stroke: '#8dc4ff',
      sw: 1.2,
    });
    out += line([x + 8, y + d - 6, z + h], [x + w - 8, y + d - 6, z + h], '#0b7cf5', 2, 0.6);
    for (let i = 0; i < 3; i += 1) out += circle(x + 18 + i * 14, y + d, z + 18, 2, '#0b7cf5', 0.85);
    return out;
  };
  return [
    cloud(-55, 48, 218, 92, 76, 62),
    cloud(70, -10, 264, 64, 54, 44),
    cloud(-165, 10, 252, 52, 44, 36),
  ].join('');
})();

const connectors = (() => {
  const a = pt(0, 80, 108);
  const b = pt(-8, 84, 218);
  const c = pt(100, 16, 264);
  const d = pt(-140, 28, 252);
  return `
    <path d="M ${a[0].toFixed(1)} ${a[1].toFixed(1)} L ${b[0].toFixed(1)} ${b[1].toFixed(1)}" stroke="#0b7cf5" stroke-width="1.4" opacity="0.35" stroke-dasharray="4 8"/>
    <path d="M ${a[0].toFixed(1)} ${a[1].toFixed(1)} C 560 250, 590 270, ${c[0].toFixed(1)} ${c[1].toFixed(1)}" stroke="#0b7cf5" stroke-width="1.2" opacity="0.3" stroke-dasharray="4 8" fill="none"/>
    <path d="M ${a[0].toFixed(1)} ${a[1].toFixed(1)} C 400 250, 330 270, ${d[0].toFixed(1)} ${d[1].toFixed(1)}" stroke="#0b7cf5" stroke-width="1.2" opacity="0.3" stroke-dasharray="4 8" fill="none"/>
  `;
})();

const backgroundGrid = (() => {
  let out = '';
  for (let i = -800; i <= 800; i += 80) {
    out += line([i, -500, 0], [i, 500, 0], '#dfe4ea', 1, 0.28);
    out += line([-500, i, 0], [500, i, 0], '#dfe4ea', 1, 0.28);
  }
  return out;
})();

const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${H}" role="img" aria-label="资源管理与服务调度平台等距场景">
  <defs>
    <linearGradient id="topFace" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="#ffffff"/>
      <stop offset="1" stop-color="#f7f9fc"/>
    </linearGradient>
    <radialGradient id="ambient" cx="50%" cy="55%" r="55%">
      <stop offset="0" stop-color="#ffffff" stop-opacity="0.95"/>
      <stop offset="0.7" stop-color="#eef2f6" stop-opacity="0.45"/>
      <stop offset="1" stop-color="#eef2f6" stop-opacity="0"/>
    </radialGradient>
    <filter id="shadow" x="-40%" y="-40%" width="180%" height="180%">
      <feGaussianBlur stdDeviation="18"/>
    </filter>
    <filter id="glow" x="-200%" y="-200%" width="400%" height="400%">
      <feGaussianBlur stdDeviation="3.5" result="blur"/>
      <feMerge>
        <feMergeNode in="blur"/>
        <feMergeNode in="SourceGraphic"/>
      </feMerge>
    </filter>
  </defs>
  <rect width="${W}" height="${H}" fill="#f2f4f7"/>
  <circle cx="500" cy="430" r="400" fill="url(#ambient)"/>
  <g opacity="0.55">${backgroundGrid}</g>
  <ellipse cx="500" cy="610" rx="330" ry="92" fill="#b9c2cd" opacity="0.34" filter="url(#shadow)"/>
  ${platform}
  ${grid}
  ${cables}
  ${rack(-200, -118, 66, 66, 132)}
  ${rack(-120, -118, 66, 66, 102, 2)}
  ${rack(-40, -118, 66, 66, 158, 3)}
  ${rack(56, -76, 78, 62, 96, 2)}
  ${core}
  ${clouds}
  ${connectors}
  ${circle(-200 + 50, -118 + 66, 35, 2.2, '#0b7cf5', 0.9, 'filter="url(#glow)"')}
</svg>`;

fs.writeFileSync('public/login-hero.svg', svg);
console.log('written', svg.length, 'bytes');