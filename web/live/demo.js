/*
 * Demo of the live page ("#demo"): a made-up trip across Berlin in fast motion, with fake
 * answers in the form of the BVG API, so the design can be looked at without any request to a
 * timetable API. Only loaded by app.js for a "#demo" fragment.
 *
 * Options in the fragment: #demo&speed=12&at=8&name=Ana&stale=1
 *   speed  how many seconds of the trip pass per real second (default 12)
 *   at     minute of the trip to start at (default 10, in the U8; -5 before, 70 arrived, 200 expired)
 *   name   the first name in the headline ("" for none)
 *   stale  the API stops answering one minute (real time) into the demo, to see the stale state
 *   arrive the trip arrives a few seconds into the demo, to see the check and the confetti
 *          (#demo&arrive=1; sets at and speed unless they are given)
 */
'use strict';
(function () {
  // Stops with [name, id, lat, lon, minute of arrival in the plan]. The coordinates lie on the
  // ways below; the minutes are made up.
  const U8 = [
    ['U Alexanderplatz', '900100005', 52.52095, 13.41257, 6],
    ['U Jannowitzbrücke', '900100004', 52.51559, 13.41814, 8],
    ['U Heinrich-Heine-Str.', '900100008', 52.51011, 13.41573, 9],
    ['U Moritzplatz', '900013101', 52.50367, 13.41064, 11],
    ['U Kottbusser Tor', '900013102', 52.49887, 13.41794, 13],
    ['U Schönleinstr.', '900016201', 52.49345, 13.42174, 15],
    ['U Hermannplatz', '900078101', 52.48647, 13.42430, 17],
  ];
  const U7 = [
    ['U Hermannplatz', '900078101', 52.48636, 13.42416, 21],
    ['U Rathaus Neukölln', '900078102', 52.48175, 13.43393, 23],
    ['U Karl-Marx-Str.', '900078103', 52.47651, 13.43916, 24],
    ['S+U Neukölln', '900078201', 52.46862, 13.44177, 26],
    ['U Grenzallee', '900079221', 52.46286, 13.44468, 27],
    ['U Blaschkoallee', '900080402', 52.45208, 13.44914, 29],
    ['U Parchimer Allee', '900080401', 52.44478, 13.44953, 30],
    ['U Britz-Süd', '900080406', 52.43778, 13.44807, 32],
    ['U Johannisthaler Chaussee', '900082202', 52.42931, 13.45332, 33],
    ['U Lipschitzallee', '900082201', 52.42461, 13.46267, 35],
    ['U Wutzkyallee', '900083101', 52.42328, 13.47466, 36],
    ['U Zwickauer Damm', '900083102', 52.42326, 13.48373, 38],
    ['U Rudow', '900083201', 52.41633, 13.49516, 40],
  ];
  // The X7 from the bus stop at U Rudow via Lieselotte-Berger-Str. to the airport.
  const X7 = [
    ['U Rudow', '900083201', 52.41578, 13.49604, 44],
    ['Lieselotte-Berger-Str.', '900083351', 52.40470, 13.51025, 48],
    ['Flughafen BER', '900260005', 52.36429, 13.51001, 58],
  ];
  // The real ways of the rides, [lat, lon], from the Transitous trip shapes (GTFS of VBB, fetched
  // 2026-11-20; the bus shape simplified to a few metres); the trip answer fills in points every
  // few dozen metres, so the line on the map is as dense as a real polyline.
  const WAYS = {
    'demo-u8': [
      [52.52095, 13.41257], [52.52095, 13.41263], [52.52002, 13.41380], [52.51969, 13.41430],
      [52.51936, 13.41475], [52.51894, 13.41512], [52.51862, 13.41532], [52.51794, 13.41562],
      [52.51759, 13.41590], [52.51730, 13.41632], [52.51681, 13.41747], [52.51658, 13.41785],
      [52.51630, 13.41808], [52.51607, 13.41812], [52.51559, 13.41814], [52.51501, 13.41807],
      [52.51304, 13.41743], [52.51108, 13.41649], [52.51012, 13.41573], [52.50367, 13.41064],
      [52.51011, 13.41573], [52.50364, 13.41062], [52.50256, 13.40978], [52.50230, 13.40969],
      [52.50206, 13.40969], [52.50185, 13.40975], [52.50160, 13.40997], [52.50132, 13.41047],
      [52.49947, 13.41696], [52.49925, 13.41739], [52.49891, 13.41789], [52.49887, 13.41794],
      [52.49845, 13.41845], [52.49713, 13.41920], [52.49676, 13.41949], [52.49627, 13.42017],
      [52.49601, 13.42042], [52.49571, 13.42056], [52.49532, 13.42068], [52.49497, 13.42078],
      [52.49349, 13.42172], [52.49345, 13.42174], [52.48822, 13.42499], [52.48776, 13.42501],
      [52.48648, 13.42433], [52.48647, 13.42430],
    ],
    'demo-u7': [
      [52.48636, 13.42416], [52.48632, 13.42414], [52.48256, 13.43265], [52.48214, 13.43338],
      [52.48175, 13.43393], [52.48169, 13.43402], [52.47981, 13.43678], [52.47935, 13.43727],
      [52.47743, 13.43866], [52.47652, 13.43916], [52.47651, 13.43916], [52.47494, 13.43989],
      [52.47297, 13.44099], [52.47258, 13.44112], [52.46867, 13.44176], [52.46862, 13.44177],
      [52.46598, 13.44222], [52.46557, 13.44234], [52.46524, 13.44260], [52.46402, 13.44379],
      [52.46359, 13.44415], [52.46286, 13.44468], [52.46278, 13.44474], [52.45804, 13.44826],
      [52.45754, 13.44851], [52.45695, 13.44856], [52.45654, 13.44850], [52.45617, 13.44837],
      [52.45568, 13.44824], [52.45518, 13.44823], [52.45336, 13.44868], [52.45216, 13.44911],
      [52.45208, 13.44914], [52.45083, 13.44955], [52.44972, 13.44985], [52.44864, 13.44999],
      [52.44795, 13.45001], [52.44724, 13.44998], [52.44658, 13.44992], [52.44584, 13.44982],
      [52.44533, 13.44972], [52.44478, 13.44953], [52.44474, 13.44952], [52.44432, 13.44932],
      [52.44394, 13.44908], [52.44362, 13.44880], [52.44255, 13.44778], [52.44232, 13.44756],
      [52.44191, 13.44731], [52.44142, 13.44712], [52.44090, 13.44705], [52.44029, 13.44711],
      [52.43782, 13.44805], [52.43778, 13.44807], [52.43387, 13.44959], [52.43290, 13.45005],
      [52.43201, 13.45063], [52.43100, 13.45149], [52.43004, 13.45249], [52.42931, 13.45332],
      [52.42917, 13.45348], [52.42878, 13.45392], [52.42825, 13.45472], [52.42732, 13.45621],
      [52.42659, 13.45759], [52.42592, 13.45905], [52.42538, 13.46042], [52.42474, 13.46230],
      [52.42461, 13.46267], [52.42450, 13.46298], [52.42426, 13.46385], [52.42408, 13.46485],
      [52.42328, 13.47208], [52.42326, 13.47283], [52.42328, 13.47466], [52.42328, 13.47473],
      [52.42352, 13.48150], [52.42350, 13.48231], [52.42341, 13.48311], [52.42327, 13.48371],
      [52.42326, 13.48373], [52.41637, 13.49509], [52.41633, 13.49516],
    ],
    'demo-x7': [
      [52.41578, 13.49604], [52.41582, 13.49598], [52.41439, 13.49973], [52.41370, 13.50102],
      [52.41316, 13.50177], [52.40952, 13.50560], [52.40470, 13.51025], [52.40469, 13.51026],
      [52.39865, 13.51645], [52.39761, 13.51739], [52.39727, 13.51754], [52.39688, 13.51789],
      [52.39683, 13.51804], [52.39695, 13.51847], [52.39686, 13.51870], [52.39560, 13.51977],
      [52.39452, 13.52101], [52.39414, 13.52164], [52.39025, 13.52582], [52.38860, 13.52787],
      [52.38650, 13.53097], [52.38363, 13.53586], [52.38241, 13.53778], [52.38061, 13.54012],
      [52.37972, 13.54120], [52.37835, 13.54265], [52.37508, 13.54520], [52.37455, 13.54538],
      [52.37385, 13.54538], [52.37311, 13.54495], [52.37248, 13.54404], [52.37211, 13.54322],
      [52.37182, 13.54231], [52.37126, 13.54026], [52.36608, 13.51848], [52.36602, 13.51764],
      [52.36606, 13.51732], [52.36627, 13.51672], [52.36665, 13.51639], [52.36776, 13.51572],
      [52.36795, 13.51542], [52.36802, 13.51507], [52.36793, 13.51394], [52.36675, 13.50888],
      [52.36651, 13.50870], [52.36635, 13.50875], [52.36545, 13.50937], [52.36429, 13.51001],
    ],
  };

  /** [way] with a point at least every [step] metres, the corners kept. */
  function dense(way, step) {
    const out = [way[0]];
    for (let i = 1; i < way.length; i++) {
      const a = way[i - 1];
      const b = way[i];
      const dy = (b[0] - a[0]) * 111320;
      const dx = (b[1] - a[1]) * 111320 * Math.cos((a[0] * Math.PI) / 180);
      const parts = Math.max(1, Math.ceil(Math.hypot(dx, dy) / step));
      for (let k = 1; k <= parts; k++) {
        out.push([a[0] + ((b[0] - a[0]) * k) / parts, a[1] + ((b[1] - a[1]) * k) / parts]);
      }
    }
    return out;
  }
  const RIDES = {
    'demo-u8': { stops: U8, line: 'U8', product: 'subway', direction: 'S+U Wittenau → Hermannstr.', delay: () => 2 },
    'demo-u7': { stops: U7, line: 'U7', product: 'subway', direction: 'U Rudow', delay: () => 1 },
    'demo-x7': { stops: X7, line: 'X7', product: 'bus', direction: 'Flughafen BER', delay: (m) => (m < 30 ? 3 : 5) },
  };

  function create(helpers) {
    const opts = new URLSearchParams(String(helpers.hash || '').replace(/^#demo&?/, ''));
    const arrive = opts.get('arrive') === '1';
    const speed = Math.max(1, Math.min(600, Number(opts.get('speed')) || (arrive ? 30 : 12)));
    const at = opts.has('at') ? Number(opts.get('at')) || 0 : arrive ? 61 : 10;
    const name = opts.has('name') ? opts.get('name') : 'Ana';
    const stale = opts.get('stale') === '1';
    const realStart = Date.now();
    // The trip starts [at] minutes before the demo, on a whole minute.
    const t0 = Math.round(realStart / 60000) * 60000 - at * 60000;
    const now = () => t0 + at * 60000 + (Date.now() - realStart) * speed;
    const minute = (m) => t0 + m * 60000;
    const sec = (m) => Math.round(minute(m) / 1000);

    const place = (s, timeKey, delayKey, delay) => {
      const p = { name: s[0], id: s[1], lat: s[2], lon: s[3] };
      // Departures 30 s after the arrival, as in the fake answers below.
      p[timeKey] = sec(s[4]) + (timeKey === 'dep' ? 30 : 0);
      if (delay) p[delayKey] = delay;
      return p;
    };
    const ride = (trip, r) => ({
      p: 'bvg', trip, line: r.line, dir: r.direction.replace(/^.*→ /, ''),
      from: place(r.stops[0], 'dep', 'dd', r.delay(0)),
      to: place(r.stops[r.stops.length - 1], 'arr', 'ad', r.delay(0)),
    });
    const walk = (from, to, m0, m1) => ({
      walk: true,
      from: { name: from[0], lat: from[1], lon: from[2], dep: sec(m0) },
      to: { name: to[0], id: to[3], lat: to[1], lon: to[2], arr: sec(m1) },
    });
    const payload = {
      n: name || undefined,
      t: sec(-3),
      dest: { name: 'Flughafen BER', lat: 52.36429, lon: 13.51001 },
      legs: [
        walk(['Karl-Liebknecht-Str. 13', 52.5235, 13.4086], ['U Alexanderplatz', 52.52095, 13.41257, '900100005'], 0, 5),
        ride('demo-u8', RIDES['demo-u8']),
        walk(['U Hermannplatz', 52.48647, 13.42430], ['U Hermannplatz (U7)', 52.48636, 13.42416, '900078101'], 17, 19),
        ride('demo-u7', RIDES['demo-u7']),
        walk(['U Rudow', 52.41633, 13.49516], ['U Rudow (Bus)', 52.41578, 13.49604, '900083201'], 40, 42),
        ride('demo-x7', RIDES['demo-x7']),
      ],
    };

    /** An answer like v6.bvg.transport.rest/trips/:id?polyline=true&stopovers=true. */
    function trip(id) {
      const r = RIDES[id];
      const tripMinute = (now() - t0) / 60000;
      const delay = r.delay(tripMinute) * 60000;
      const iso = (t) => new Date(t).toISOString();
      const stopovers = r.stops.map((s, i) => {
        const planned = minute(s[4]);
        const last = i === r.stops.length - 1;
        return {
          stop: { type: 'stop', id: s[1], name: s[0], location: { type: 'location', latitude: s[2], longitude: s[3] } },
          plannedArrival: i === 0 ? null : iso(planned),
          arrival: i === 0 ? null : iso(planned + delay),
          plannedDeparture: last ? null : iso(planned + 30000),
          departure: last ? null : iso(planned + 30000 + delay),
        };
      });
      // The way as BVG sends it: a point feature for every point of the line, the stops among them.
      const features = dense(WAYS[id], 40).map((p) => ({
        type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: [p[1], p[0]] },
      }));
      return {
        trip: {
          id, direction: r.direction.replace(/^.*→ /, ''), cancelled: false,
          line: { type: 'line', name: r.line, product: r.product },
          stopovers,
          polyline: { type: 'FeatureCollection', features },
        },
      };
    }

    function fakeFetch(url) {
      const m = /\/trips\/(demo-[a-z0-9]+)/.exec(url);
      return new Promise((resolve, reject) => {
        setTimeout(() => {
          if (stale && Date.now() - realStart > 60000) {
            reject(new Error('offline (demo)'));
            return;
          }
          if (!m || !RIDES[m[1]]) {
            resolve({ ok: false, status: 404, json: () => Promise.resolve({}) });
            return;
          }
          const body = trip(m[1]);
          resolve({ ok: true, status: 200, json: () => Promise.resolve(body) });
        }, 250);
      });
    }

    return {
      hash: '#v=1&d=' + helpers.toBase64Url(JSON.stringify(payload)),
      now,
      fetch: fakeFetch,
    };
  }

  window.NextStopDemo = { create };
})();
