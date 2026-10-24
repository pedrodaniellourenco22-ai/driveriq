import { describe, expect, it } from 'vitest';
import { adviseOffer, forecast, later, rankZones, type Situation } from '@/domain/advisor/simulate';
import type { AfterDropoff } from '@/domain/advisor/history';

// Fictional history: "Centro" is busy (short waits, good trips), "Periferia" is slow.
function drop(zone: 'centro' | 'periferia', waitMin: number, nextCents: number, nextZone: 'centro' | 'periferia'): AfterDropoff {
  const meta = { centro: ['1000', 'Lisboa'], periferia: ['2700', 'Amadora'] } as const;
  return {
    zone: meta[zone][0],
    zoneLabel: meta[zone][1],
    band: 'tarde',
    day: 'util',
    season: 'escolar',
    waitMin,
    next: { earningsCents: nextCents, durationMin: 20, distanceKm: 8, zone: meta[nextZone][0], zoneLabel: meta[nextZone][1], platform: 'uber' },
  };
}

const history: AfterDropoff[] = [
  ...Array.from({ length: 10 }, (_, i) => drop('centro', 3 + (i % 4), 1000, 'centro')),
  ...Array.from({ length: 10 }, (_, i) => drop('periferia', 30 + (i % 5) * 5, 600, i % 2 ? 'centro' : 'periferia')),
];

const at = (zone: 'centro' | 'periferia'): Situation => ({
  zone: zone === 'centro' ? '1000' : '2700',
  zoneLabel: zone === 'centro' ? 'Lisboa' : 'Amadora',
  band: 'tarde',
  day: 'util',
  season: 'escolar',
});

describe('forecast', () => {
  it('is reproducible with the same seed', () => {
    expect(forecast(history, at('centro'))).toEqual(forecast(history, at('centro')));
  });

  it('expects more over 2 hours from a busy zone than from a slow one', () => {
    const busy = forecast(history, at('centro'));
    const slow = forecast(history, at('periferia'));
    expect(busy.p50).toBeGreaterThan(slow.p50);
    expect(busy.pNextWithin10).toBe(1);
    expect(slow.pNextWithin10).toBe(0);
    expect(busy.p25).toBeLessThanOrEqual(busy.p50);
    expect(busy.p50).toBeLessThanOrEqual(busy.p75);
  });

  it('reports the evidence used and falls back from zone to locality to general', () => {
    expect(forecast(history, at('centro')).evidence).toEqual({ level: 'zona', samples: 10, far: false });
    const unknownZoneSameCity = { ...at('centro'), zone: '1100' };
    expect(forecast(history, unknownZoneSameCity).evidence.level).toBe('localidade');
    const nowhere = { ...at('centro'), zone: '9999', zoneLabel: 'Faro' };
    expect(forecast(history, nowhere).evidence.level).toBe('geral');
  });

  it('says "sem dados" when there is not enough history at all', () => {
    expect(forecast(history.slice(0, 3), at('centro')).evidence.level).toBe('sem-dados');
  });

  it('counts the offered trip as upfront earnings and time', () => {
    const f = forecast(history, at('centro'), { cents: 5000, minutes: 115 }, { horizonMin: 120 });
    // Only 5 minutes left after the trip: at most a short wait and part of one more trip.
    expect(f.p50).toBeGreaterThanOrEqual(5000);
    expect(f.p50).toBeLessThan(5000 + 1000);
  });
});

describe('arrival time, getting stuck and coming back', () => {
  // Cascais (2750): at 10h a new trip comes fast and half go back to Lisbon; at 11h drivers wait 40 min.
  const cascais = (hour: number, waitMin: number, backToLisbon: boolean, weekday = 3): AfterDropoff => ({
    zone: '2750',
    zoneLabel: 'Cascais',
    band: hour < 11 ? 'manha' : 'almoco',
    day: 'util',
    season: 'escolar',
    hour,
    weekday,
    month: 10,
    waitMin,
    next: { earningsCents: 900, durationMin: 25, distanceKm: 15, zone: backToLisbon ? '1600' : '2750', zoneLabel: backToLisbon ? 'Lisboa' : 'Cascais', platform: 'uber' },
  });
  const lisboa = (i: number): AfterDropoff => ({
    zone: '1600',
    zoneLabel: 'Lisboa',
    band: 'manha',
    day: 'util',
    season: 'escolar',
    hour: 10,
    weekday: 3,
    month: 10,
    waitMin: 5 + (i % 3),
    next: { earningsCents: 700, durationMin: 15, distanceKm: 6, zone: '1600', zoneLabel: 'Lisboa', platform: 'bolt' },
  });
  const hist = [
    ...Array.from({ length: 10 }, (_, i) => cascais(10, 4, i % 2 === 0)),
    ...Array.from({ length: 10 }, () => cascais(11, 40, false)),
    ...Array.from({ length: 10 }, (_, i) => lisboa(i)),
  ];
  const now = (zone: string, zoneLabel: string): Situation => ({ zone, zoneLabel, band: 'manha', day: 'util', season: 'escolar', minuteOfDay: 10 * 60, weekday: 3, month: 10 });

  it('judges the destination at the time of arrival', () => {
    const quick = adviseOffer(hist, { earningsCents: 1500, pickupMin: 3, tripMin: 5, destination: now('2750', 'Cascais') }, now('1600', 'Lisboa'));
    const late = adviseOffer(hist, { earningsCents: 1500, pickupMin: 5, tripMin: 55, destination: now('2750', 'Cascais') }, now('1600', 'Lisboa'));
    // Arriving at 10:08 mostly uses 10h data (weight 8) with some 11h (weight 4); arriving at 11:00, the reverse.
    expect(quick.accept.pWaitOver30).toBeLessThan(0.4);
    expect(late.accept.pWaitOver30).toBeGreaterThan(0.6);
    expect(late.stuckRisk).toBe(true);
    expect(late.accept.firstWait50).toBe(40);
    expect(quick.accept.firstWait50).toBe(4);
  });

  it('reports how often the next trip brings the driver back', () => {
    const r = adviseOffer(hist, { earningsCents: 1500, pickupMin: 3, tripMin: 5, destination: now('2750', 'Cascais') }, now('1600', 'Lisboa'));
    expect(r.accept.pReturn).toBeGreaterThan(0.3);
    expect(r.accept.pReturn).toBeLessThan(0.7);
    expect(r.decline.pReturn).toBeNull();
  });

  it('shows mobility at the destination: quick pickups and where the next trips go', () => {
    const r = adviseOffer(hist, { earningsCents: 1500, pickupMin: 3, tripMin: 5, destination: now('2750', 'Cascais') }, now('1600', 'Lisboa'));
    expect(r.accept.pNextWithin20).toBeGreaterThanOrEqual(r.accept.pNextWithin10);
    expect(r.accept.nextTop.map((n) => n.zoneLabel).sort()).toEqual(['Cascais', 'Lisboa']);
    expect(r.accept.nextTop.reduce((s, n) => s + n.share, 0)).toBeCloseTo(1, 5);
  });

  it('compares both choices over the trip plus one hour after arriving', () => {
    const offer = { earningsCents: 1500, pickupMin: 5, tripMin: 55, destination: now('2750', 'Cascais') };
    const oneHour = adviseOffer(hist, offer, now('1600', 'Lisboa'));
    const twoHours = adviseOffer(hist, offer, now('1600', 'Lisboa'), { horizonMin: 120 });
    expect(twoHours.decline.p50).toBeGreaterThan(oneHour.decline.p50);
  });

  it('on a slow day (longer waits) a long, well-paid trip gains on staying put', () => {
    const offer = { earningsCents: 2000, pickupMin: 5, tripMin: 64, destination: now('1600', 'Lisboa') };
    const normal = adviseOffer(hist, offer, now('2750', 'Cascais'));
    const slow = adviseOffer(hist, offer, now('2750', 'Cascais'), { waitFactor: 2 });
    expect(slow.decline.net50).toBeLessThan(normal.decline.net50);
    expect(slow.accept.net50 - slow.decline.net50).toBeGreaterThan(normal.accept.net50 - normal.decline.net50);
    expect(slow.accept.firstWait50).toBe(normal.accept.firstWait50 * 2);
  });

  it('moves the clock on: the same zone is judged by the hour of each step', () => {
    expect(later(now('2750', 'Cascais'), 75)).toMatchObject({ minuteOfDay: 675, band: 'almoco' });
    expect(later(at('centro'), 75)).toEqual(at('centro'));
  });
});

describe('rankZones', () => {
  it('puts the busy zone first and skips zones with too little history', () => {
    const r = rankZones(history, { band: 'tarde', day: 'util', season: 'escolar' }, {}, 5);
    expect(r.map((z) => z.zoneLabel)).toEqual(['Lisboa', 'Amadora']);
    expect(r[0].forecast.evidence.level).toBe('localidade');
    expect(rankZones(history, { band: 'tarde', day: 'util', season: 'escolar' }, {}, 11)).toEqual([]);
    // A full situation (with its own zone) must not override each ranked zone.
    const fromSituation = rankZones(history, at('periferia'), {}, 5);
    expect(fromSituation.map((z) => z.zoneLabel)).toEqual(['Lisboa', 'Amadora']);
    expect(fromSituation[0].forecast.net50).toBeGreaterThan(fromSituation[1].forecast.net50);
  });
});

describe('adviseOffer', () => {
  it('is green for a trip into the busy zone and red for a cheap trip into the slow zone', () => {
    const intoBusy = adviseOffer(history, { earningsCents: 800, pickupMin: 5, tripMin: 15, destination: at('centro') }, at('periferia'));
    expect(intoBusy.light).toBe('verde');
    const intoSlow = adviseOffer(history, { earningsCents: 400, pickupMin: 5, tripMin: 25, destination: at('periferia') }, at('centro'));
    expect(intoSlow.light).toBe('vermelho');
  });

  it('counts kilometres: a long, far trip can stop paying once km have a cost', () => {
    // 15 € for a 60-min, 40-km trip out of the busy zone, ending in the busy zone.
    const offer = { earningsCents: 1500, pickupMin: 5, tripMin: 60, tripKm: 40, pickupKm: 2, destination: at('centro') };
    const free = adviseOffer(history, offer, at('centro'));
    const costly = adviseOffer(history, offer, at('centro'), { costPerKmCents: 25 });
    expect(free.accept.km50).toBeGreaterThan(42);
    expect(free.accept.net50).toBe(free.accept.p50);
    expect(costly.accept.net50).toBeLessThan(costly.accept.p50);
    expect(costly.accept.net50 - costly.decline.net50).toBeLessThan(free.accept.net50 - free.decline.net50);
  });

  it('refuses to advise without data', () => {
    const r = adviseOffer([], { earningsCents: 800, pickupMin: 5, tripMin: 15, destination: at('centro') }, at('centro'));
    expect(r.light).toBe('sem-dados');
  });
});

describe('the empty drive back after a far place', () => {
  const far = (waitMin: number, returnKm?: number): AfterDropoff => ({ ...drop('periferia', waitMin, 2000, 'centro'), zone: '2900', zoneLabel: 'Setúbal', ...(returnKm != null ? { returnKm } : {}) });
  const rows = (returnKm?: number) => [...Array.from({ length: 8 }, () => far(80, returnKm)), ...history];
  const start: Situation = { zone: '2900', zoneLabel: 'Setúbal', band: 'tarde', day: 'util', season: 'escolar' };

  it('adds the km driven back to the run, at the cost per km', () => {
    const opts = { costPerKmCents: 13, horizonMin: 150 };
    const without = forecast(rows(), start, { cents: 0, minutes: 0 }, opts);
    const withBack = forecast(rows(40), start, { cents: 0, minutes: 0 }, opts);
    expect(withBack.km50).toBeCloseTo(without.km50 + 40, 5);
    expect(without.net50 - withBack.net50).toBe(40 * 13);
  });

  it('is only counted when the wait ends inside the horizon', () => {
    // A wait of 80 min against a 60-min horizon: the driver has not come back yet.
    const f = forecast(rows(40), start, { cents: 0, minutes: 0 }, { costPerKmCents: 13, horizonMin: 60 });
    expect(f.km50).toBe(0);
  });
});

describe('far places with little history of their own', () => {
  // Far places have a centre more than 30 km from central Lisbon (lat/lng on their rows).
  const farRow = (label: string, lat: number, lng: number, waitMin: number, cents: number): AfterDropoff => ({
    ...drop('periferia', waitMin, cents, 'centro'), zone: label === 'Setúbal' ? '2900' : '2970', zoneLabel: label, lat, lng,
  });
  const setubal = Array.from({ length: 6 }, (_, i) => farRow('Setúbal', 38.52 + i * 0.001, -8.89, 5, 2500));
  const sesimbra = Array.from({ length: 11 }, (_, i) => farRow('Sesimbra', 38.44 + i * 0.001, -9.1, 90, 900));
  const bigFar = Array.from({ length: 22 }, (_, i) => farRow('Sesimbra', 38.44 + i * 0.001, -9.1, 90, 900));
  const start = (label: string): Situation => ({ zone: '', zoneLabel: label, band: 'tarde', day: 'util', season: 'escolar' });

  it('borrows the drop-offs of all far places when its own are fewer than 20, and says so', () => {
    const f = forecast([...history, ...setubal, ...sesimbra], start('Setúbal'));
    expect(f.evidence).toEqual({ level: 'longe', samples: 17, far: true });
  });

  it('counts its own drop-offs three times more than the others', () => {
    // Setúbal: 6 rows, waits of 5 min; Sesimbra: 11 rows, waits of 90 min. Unweighted 35% would be quick; weighted 3x: 18/29 = 62%.
    const f = forecast([...history, ...setubal, ...sesimbra], start('Setúbal'), { cents: 0, minutes: 0 }, { runs: 4000 });
    expect(f.pNextWithin10).toBeGreaterThan(0.55);
    expect(f.pNextWithin10).toBeLessThan(0.7);
  });

  it('keeps its own level when it has 20 drop-offs or more', () => {
    const f = forecast([...history, ...bigFar, ...setubal], start('Sesimbra'));
    expect(f.evidence).toMatchObject({ level: 'localidade', samples: 22, far: true });
  });

  it('leaves places near Lisbon exactly as they were', () => {
    expect(forecast([...history, ...setubal, ...sesimbra], at('centro')).evidence).toEqual({ level: 'zona', samples: 10, far: false });
  });

  it('warns about little history and never gives green on it', () => {
    const rich = [...history, ...setubal, ...sesimbra.slice(0, 5)]; // 11 far rows: under 15
    const offer = { earningsCents: 6000, pickupMin: 3, tripMin: 40, destination: start('Setúbal'), pickupKm: 1, tripKm: 50 };
    const a = adviseOffer(rich, offer, at('centro'), { costPerKmCents: 13 });
    expect(a.fewData).toBe(true);
    expect(a.light).not.toBe('verde');
    const b = adviseOffer(history, { ...offer, destination: at('centro') }, at('periferia'), { costPerKmCents: 13 });
    expect(b.fewData).toBe(false);
  });

  it('with 15 to 19 of its own a far destination can be green, but only with a bigger advantage', () => {
    const thin = [...history, ...setubal, ...sesimbra]; // 17 far rows
    const base = { pickupMin: 3, tripMin: 40, destination: start('Setúbal'), pickupKm: 1, tripKm: 50 };
    const rich = adviseOffer(thin, { ...base, earningsCents: 9000 }, at('centro'), { costPerKmCents: 13 });
    expect(rich.fewData).toBe(false);
    expect(rich.thinData).toBe(true);
    expect(rich.light).toBe('verde'); // far above the margin
    // a gain over the usual margin but under twice of it is amber on thin history
    const mid = adviseOffer(thin, { ...base, earningsCents: 4500 }, at('centro'), { costPerKmCents: 13 });
    const gain = mid.accept.net50 - mid.decline.net50;
    const margin = Math.max(150, mid.decline.net50 * 0.1);
    if (gain >= margin && gain < Math.max(500, margin * 2)) expect(mid.light).toBe('amarelo');
    // 25 drop-offs of its own: not thin
    expect(adviseOffer([...history, ...bigFar, ...setubal], { ...base, destination: start('Sesimbra'), earningsCents: 4500 }, at('centro'), { costPerKmCents: 13 }).thinData).toBe(false);
  });
});

describe('destinations with no history at all', () => {
  const faro: Situation = { zone: '8000', zoneLabel: 'Faro', band: 'tarde', day: 'util', season: 'escolar' };
  const porto: Situation = { zone: '4000', zoneLabel: 'Porto', band: 'tarde', day: 'util', season: 'escolar' };

  it('counts a far trip to an unknown place as there and back, over the same window for both choices', () => {
    const offer = { earningsCents: 2900, pickupMin: 4, tripMin: 61, pickupKm: 2.3, tripKm: 74.6, destination: faro };
    const a = adviseOffer(history, offer, at('centro'), { costPerKmCents: 13 });
    expect(a.roundTrip).toBe(true);
    expect(a.noZone).toBe(false);
    // 2.3 + 74.6 km there and 74.6 km back at 13 c/km cost ~19.7 €, out of 29 €, and the hours are lost: it cannot be green.
    expect(a.light).not.toBe('verde');
    expect(a.accept.km50).toBeGreaterThan(150);
  });

  it('counts the toll of the way back: the one the offer shows, or an estimate by the km when it shows none', () => {
    const base = { earningsCents: 2900, pickupMin: 4, tripMin: 61, pickupKm: 2.3, tripKm: 74.6, destination: faro };
    const estimated = adviseOffer(history, base, at('centro'), { costPerKmCents: 13 });
    expect(estimated.tollEstimated).toBe(true);
    expect(estimated.returnTollCents).toBe(Math.round(74.6 * 0.8 * 9)); // ≈ 5,37 €
    const shown = adviseOffer(history, { ...base, returnTollCents: 220 }, at('centro'), { costPerKmCents: 13 });
    expect(shown.tollEstimated).toBe(false);
    expect(shown.returnTollCents).toBe(220);
    // A bigger toll on the way back leaves less: the accepted side is exactly the difference lower.
    expect(estimated.accept.net50).toBeLessThan(shown.accept.net50);
    expect(shown.accept.net50 - estimated.accept.net50).toBe(estimated.returnTollCents - 220);
  });

  it('counts no toll when it is not a round trip', () => {
    const a = adviseOffer(history, { earningsCents: 900, pickupMin: 4, tripMin: 18, pickupKm: 1.2, tripKm: 9, destination: at('periferia') }, at('centro'), { costPerKmCents: 10 });
    expect(a.returnTollCents).toBe(0);
    expect(a.tollEstimated).toBe(false);
  });

  it('keeps the old estimate for a short trip to an unseen place near the driver', () => {
    const offer = { earningsCents: 900, pickupMin: 4, tripMin: 20, pickupKm: 1, tripKm: 9, destination: faro };
    const a = adviseOffer(history, offer, at('centro'), { costPerKmCents: 13 });
    expect(a.roundTrip).toBe(false);
    expect(a.noZone).toBe(false);
  });

  it('gives no advice when neither the destination nor where the driver is has any history', () => {
    const offer = { earningsCents: 236, pickupMin: 2, tripMin: 4, pickupKm: 0.9, tripKm: 1.8, destination: faro };
    const a = adviseOffer(history, offer, porto, { costPerKmCents: 13 });
    expect(a.noZone).toBe(true);
    expect(a.light).toBe('sem-dados');
  });

  it('leaves destinations that have history exactly as they were', () => {
    const offer = { earningsCents: 900, pickupMin: 4, tripMin: 18, pickupKm: 1.2, tripKm: 9, destination: at('periferia') };
    const a = adviseOffer(history, offer, at('centro'), { costPerKmCents: 10 });
    expect(a.roundTrip).toBe(false);
    expect(a.noZone).toBe(false);
  });
});

describe('green at a destination with no return', () => {
  // Periferia: waits of 30–50 min, so the driver is often left waiting there (stuckRisk).
  const offer = (cents: number) => ({ earningsCents: cents, pickupMin: 4, tripMin: 18, pickupKm: 1, tripKm: 9, destination: at('periferia') });
  const advice = (cents: number) => adviseOffer(history, offer(cents), at('centro'), { costPerKmCents: 10 });

  it('needs an advantage of 6 € or more to be green, between 1,50 € and 6 € it is amber', () => {
    let amber: ReturnType<typeof advice> | null = null;
    let green: ReturnType<typeof advice> | null = null;
    for (let cents = 300; cents <= 6000; cents += 25) {
      const a = advice(cents);
      const gain = a.accept.net50 - a.decline.net50;
      if (a.stuckRisk && gain >= 150 && gain < 600 && !amber) amber = a;
      if (a.stuckRisk && gain >= 600 && !green) green = a;
    }
    expect(amber).not.toBeNull();
    expect(amber!.light).toBe('amarelo'); // would have been green with the usual 1,50 € margin
    expect(green).not.toBeNull();
    expect(green!.light).toBe('verde');
  });

  it('keeps the usual margin where the driver is not left waiting', () => {
    const a = adviseOffer(history, { earningsCents: 1500, pickupMin: 4, tripMin: 18, pickupKm: 1, tripKm: 9, destination: at('centro') }, at('periferia'), { costPerKmCents: 10 });
    expect(a.stuckRisk).toBe(false);
    expect(a.light).toBe('verde');
  });
});

describe('destinations written without postal code', () => {
  it('do not use the pseudo-zone "nome:…" (which only says there was no code): the whole locality is used', () => {
    const noCode = (waitMin: number): AfterDropoff => ({ ...drop('centro', waitMin, 1000, 'centro'), zone: 'nome:Lisboa' });
    const rows = [...history, ...Array.from({ length: 6 }, () => noCode(60))];
    const f = forecast(rows, { zone: 'nome:Lisboa', zoneLabel: 'Lisboa', band: 'tarde', day: 'util', season: 'escolar' });
    expect(f.evidence.level).toBe('localidade');
    expect(f.evidence.samples).toBe(16); // the 10 real Lisbon rows and the 6 without code
    // a real postal area still works as before
    expect(forecast(rows, at('centro')).evidence).toEqual({ level: 'zona', samples: 10, far: false });
  });
});

describe('a street that is in several parishes', () => {
  // Eight drop-offs in each of three parishes of Lisbon, with very different waits.
  const inParish = (parish: string, waitMin: number): AfterDropoff => ({ ...drop('centro', waitMin, 1000, 'centro'), freguesia: parish });
  const rows = [
    ...history,
    ...Array.from({ length: 8 }, () => inParish('Benfica', 5)),
    ...Array.from({ length: 8 }, () => inParish('Venteira', 45)),
    ...Array.from({ length: 8 }, () => inParish('Alvalade', 90)),
  ];
  const where = (extra: Partial<Situation>): Situation => ({ ...at('centro'), ...extra });

  it('pools the past drop-offs of all of its parishes, and says so', () => {
    expect(forecast(rows, where({ freguesias: ['Benfica', 'Venteira'] })).evidence).toEqual({ level: 'freguesias', samples: 16, far: false });
  });

  it('follows the parishes it may be in: slow parishes make the wait longer', () => {
    const quick = forecast(rows, where({ freguesias: ['Benfica', 'Venteira'] }));
    const slow = forecast(rows, where({ freguesias: ['Venteira', 'Alvalade'] }));
    expect(slow.firstWait50).toBeGreaterThan(quick.firstWait50);
  });

  it('uses the one parish when it is known, whatever the set says', () => {
    expect(forecast(rows, where({ freguesia: 'Benfica', freguesias: ['Benfica', 'Venteira'] })).evidence).toEqual({ level: 'freguesia', samples: 8, far: false });
  });

  it('falls back to the zone when the parishes have too few drop-offs, or when the set is a single parish', () => {
    expect(forecast(rows, where({ freguesias: ['Mina de Água', 'Odivelas'] })).evidence.level).toBe('zona');
    expect(forecast(rows, where({ freguesias: ['Benfica'] })).evidence.level).toBe('zona');
  });
});

describe('waits already spent', () => {
  it('after a wait of 20 minutes only longer waits are possible, so the first wait is what is left of one of them', () => {
    // 10 quick waits (3-6 min) and 10 slow ones (30-50 min) at the same place
    const waited = forecast(history, at('periferia'), { cents: 0, minutes: 0 }, { waitedMin: 20 });
    // the remaining wait is the slow wait minus the 20 spent: 10 to 30 min
    expect(waited.firstWait50).toBeGreaterThanOrEqual(10);
    expect(waited.firstWait50).toBeLessThanOrEqual(30);
    expect(waited.pNextWithin10).toBeLessThan(0.3); // only the slow waits that were exactly 30 min (10 left) are within 10 minutes
  });

  it('is the same as not having waited when too few waits are longer than the one spent', () => {
    expect(forecast(history, at('centro'), { cents: 0, minutes: 0 }, { waitedMin: 30 })).toEqual(forecast(history, at('centro')));
  });

  it('only changes staying put, not taking the offer', () => {
    const offer = { earningsCents: 900, pickupMin: 4, tripMin: 18, destination: at('centro') };
    const a = adviseOffer(history, offer, at('periferia'), {});
    const b = adviseOffer(history, offer, at('periferia'), { waitedMin: 20 });
    expect(b.accept).toEqual(a.accept);
    expect(b.decline.firstWait50).not.toBe(a.decline.firstWait50);
  });
});

describe('the street radius widens in quiet areas', () => {
  // Drop-offs 1.5 km from the point (too far for 1 km), all in one parish
  const near = (i: number): AfterDropoff => ({ ...drop('centro', 5, 1000, 'centro'), lat: 38.7 + 0.0135, lng: -9.15 + (i % 3) * 0.0005, freguesia: 'Estrela' });
  const rows = [...history, ...Array.from({ length: 10 }, (_, i) => near(i))];
  const here: Situation = { ...at('centro'), lat: 38.7, lng: -9.15, freguesia: 'Outra' };

  it('finds them at 2 km when 1 km has too few', () => {
    expect(forecast(rows, here).evidence).toMatchObject({ level: 'rua', samples: 10 });
  });

  it('keeps the exact radius when asked (a place judged within its own radius)', () => {
    expect(forecast(rows, here, { cents: 0, minutes: 0 }, { widenRadius: false }).evidence.level).not.toBe('rua');
  });
});
