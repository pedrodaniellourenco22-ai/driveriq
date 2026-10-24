// Approximate municipality (concelho) for Greater Lisbon from a postal-code
// prefix (CP4) or a locality name. Used only to pool waiting-time samples into
// areas big enough to be useful; it is an approximation, not an address lookup.
// Unknown codes/names fall back to the locality as written.

/** Inclusive CP4 ranges → concelho. More specific ranges first. */
export const CP4_RANGES: [number, number, string][] = [
  [1495, 1499, 'Oeiras'], // Algés, Cruz Quebrada
  [1675, 1689, 'Odivelas'], // Pontinha, Serra da Luz, Famões, Caneças
  [1885, 1886, 'Loures'], // Moscavide
  [1000, 1999, 'Lisboa'],
  [2605, 2605, 'Sintra'], // Casal de Cambra, Belas
  [2600, 2609, 'Vila Franca de Xira'],
  [2610, 2614, 'Amadora'],
  [2615, 2619, 'Vila Franca de Xira'], // Alverca
  [2620, 2624, 'Odivelas'], // Olival Basto, Ramada, Póvoa de Santo Adrião
  [2625, 2629, 'Vila Franca de Xira'], // Póvoa de Santa Iria, Forte da Casa
  [2635, 2635, 'Sintra'], // Rio de Mouro
  [2630, 2639, 'Arruda dos Vinhos'],
  [2645, 2649, 'Cascais'], // Alcabideche
  [2650, 2654, 'Amadora'],
  [2660, 2664, 'Loures'], // Santo Antão do Tojal, São Julião do Tojal
  [2640, 2669, 'Mafra'], // Mafra, Ericeira (2655), Malveira (2665)
  [2670, 2674, 'Loures'],
  [2675, 2679, 'Odivelas'],
  [2680, 2699, 'Loures'], // Camarate, Apelação, Sacavém, Santa Iria, Bobadela
  [2700, 2709, 'Amadora'],
  [2710, 2719, 'Sintra'], // Sintra (vila), São Pedro de Penaferrim
  [2720, 2724, 'Amadora'],
  [2725, 2729, 'Sintra'], // Mem Martins
  [2730, 2749, 'Sintra'], // Cacém, Queluz, Massamá
  [2750, 2759, 'Cascais'],
  [2760, 2769, 'Oeiras'], // Caxias, Laveiras
  [2770, 2779, 'Oeiras'], // Paço de Arcos (2770); Carcavelos is 2775 → Cascais below
  [2780, 2784, 'Oeiras'],
  [2785, 2789, 'Cascais'], // São Domingos de Rana
  [2790, 2799, 'Oeiras'], // Carnaxide, Linda-a-Velha
  [2800, 2829, 'Almada'],
  [2830, 2839, 'Barreiro'],
  [2840, 2869, 'Seixal'],
  [2870, 2879, 'Montijo'],
  [2890, 2899, 'Alcochete'],
  [2900, 2929, 'Setúbal'],
];

// Carcavelos, Parede (2775); and the areas where the ranges above are wrong, checked against the CTT list of postal codes:
// Estoril, Cascais (2765) are Cascais, Barcarena, Porto Salvo (2730, 2740) are Oeiras, Moita (2860), Terrugem, Colares (2705) are Sintra.
export const OVERRIDES: Record<string, string> = {
  '2775': 'Cascais', '2765': 'Cascais', '2769': 'Cascais', '2779': 'Cascais',
  '2730': 'Oeiras', '2734': 'Oeiras', '2740': 'Oeiras', '2744': 'Oeiras',
  '2860': 'Moita', '2864': 'Moita',
  '2705': 'Sintra', '2706': 'Sintra', '2709': 'Sintra', '2609': 'Sintra', '2639': 'Sintra',
};

export function concelhoFromCp4(cp4: string): string | null {
  if (OVERRIDES[cp4]) return OVERRIDES[cp4];
  const n = Number(cp4);
  for (const [lo, hi, name] of CP4_RANGES) if (n >= lo && n <= hi) return name;
  return null;
}

export const NAME_ALIASES: Record<string, string> = {
  lisboa: 'Lisboa', lisbon: 'Lisboa', lisbonne: 'Lisboa', lissabon: 'Lisboa',
  amadora: 'Amadora', odivelas: 'Odivelas', loures: 'Loures', sacavém: 'Loures', moscavide: 'Loures',
  sintra: 'Sintra', queluz: 'Sintra', cacém: 'Sintra', massamá: 'Sintra', 'agualva-cacém': 'Sintra',
  oeiras: 'Oeiras', algés: 'Oeiras', carnaxide: 'Oeiras', 'paço de arcos': 'Oeiras',
  cascais: 'Cascais', carcavelos: 'Cascais', 'são domingos de rana': 'Cascais', estoril: 'Cascais', parede: 'Cascais',
  almada: 'Almada', 'charneca de caparica': 'Almada', 'costa da caparica': 'Almada',
  seixal: 'Seixal', barreiro: 'Barreiro', mafra: 'Mafra', malveira: 'Mafra', ericeira: 'Mafra',
  // The airport is in Lisbon: Bolt writes "Aeroporto de Lisboa (LIS)" with no municipality.
  'aeroporto de lisboa (lis)': 'Lisboa', 'aeroporto de lisboa': 'Lisboa', 'aeroporto humberto delgado': 'Lisboa',
  'vila franca de xira': 'Vila Franca de Xira', 'póvoa de santa iria': 'Vila Franca de Xira', alverca: 'Vila Franca de Xira',
};

export function concelhoFromName(name: string): string | null {
  return NAME_ALIASES[name.trim().toLowerCase()] ?? null;
}
