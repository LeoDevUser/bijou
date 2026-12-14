/**
 * Vesa Bijoux ships within Canada only. The province code is what gets stored
 * and sent to the backend as the address "state" (see backend Province.java).
 */
export interface ProvinceOption {
  code: string;
  nameEn: string;
  nameFr: string;
  /** HST province: the federal tax line reads HST instead of GST. */
  hst: boolean;
  /** GST or combined HST rate, as a percentage. */
  gstHstRate: number;
}

export const PROVINCES: ProvinceOption[] = [
  { code: 'AB', nameEn: 'Alberta',                   nameFr: 'Alberta',                    hst: false, gstHstRate: 5 },
  { code: 'BC', nameEn: 'British Columbia',          nameFr: 'Colombie-Britannique',       hst: false, gstHstRate: 5 },
  { code: 'MB', nameEn: 'Manitoba',                  nameFr: 'Manitoba',                   hst: false, gstHstRate: 5 },
  { code: 'NB', nameEn: 'New Brunswick',             nameFr: 'Nouveau-Brunswick',          hst: true,  gstHstRate: 15 },
  { code: 'NL', nameEn: 'Newfoundland and Labrador', nameFr: 'Terre-Neuve-et-Labrador',    hst: true,  gstHstRate: 15 },
  { code: 'NS', nameEn: 'Nova Scotia',               nameFr: 'Nouvelle-Écosse',            hst: true,  gstHstRate: 14 },
  { code: 'NT', nameEn: 'Northwest Territories',     nameFr: 'Territoires du Nord-Ouest',  hst: false, gstHstRate: 5 },
  { code: 'NU', nameEn: 'Nunavut',                   nameFr: 'Nunavut',                    hst: false, gstHstRate: 5 },
  { code: 'ON', nameEn: 'Ontario',                   nameFr: 'Ontario',                    hst: true,  gstHstRate: 13 },
  { code: 'PE', nameEn: 'Prince Edward Island',      nameFr: 'Île-du-Prince-Édouard',      hst: true,  gstHstRate: 15 },
  { code: 'QC', nameEn: 'Quebec',                    nameFr: 'Québec',                     hst: false, gstHstRate: 5 },
  { code: 'SK', nameEn: 'Saskatchewan',              nameFr: 'Saskatchewan',               hst: false, gstHstRate: 5 },
  { code: 'YT', nameEn: 'Yukon',                     nameFr: 'Yukon',                      hst: false, gstHstRate: 5 },
];

export const QST_RATE = 9.975;

export function findProvince(code: string | null | undefined): ProvinceOption | undefined {
  return PROVINCES.find(p => p.code === code);
}

export function provinceName(code: string | null | undefined, lang: string): string {
  const p = findProvince(code);
  if (!p) return code ?? '';
  return lang.startsWith('fr') ? p.nameFr : p.nameEn;
}

/** A1A 1A1 — the backend applies the stricter letter rules. */
export const POSTAL_CODE_PATTERN = '[A-Za-z]\\d[A-Za-z] ?\\d[A-Za-z]\\d';
export const POSTAL_CODE_PLACEHOLDER = 'H2X 1Y4';
export const PHONE_PLACEHOLDER = '+1 (514) 555-5555';
