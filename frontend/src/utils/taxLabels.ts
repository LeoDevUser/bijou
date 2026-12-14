import type { TFunction } from 'i18next';
import { findProvince, QST_RATE } from '../data/addressOptions';

/** "GST (5%)" / "HST (13%)" — or "TPS (5 %)" / "TVH (13 %)" in French — for the destination province. */
export function gstHstLabel(t: TFunction, provinceCode: string | null | undefined): string {
  const p = findProvince(provinceCode);
  if (!p) return t('tax.gstHst');
  return t(p.hst ? 'tax.hst' : 'tax.gst', { rate: p.gstHstRate });
}

/** "QST (9.975%)" / "TVQ (9,975 %)". */
export function qstLabel(t: TFunction): string {
  return t('tax.qst', { rate: QST_RATE });
}
