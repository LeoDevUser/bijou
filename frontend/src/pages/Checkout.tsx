import { useState, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { api } from '../api/client';
import { usePublicSettings } from '../hooks/usePublicSettings';
import { useCart } from '../context/CartContext';
import { useAuth } from '../context/AuthContext';
import { useCurrency } from '../context/CurrencyContext';
import type { TaxPreview } from '../types';
import {
  PROVINCES, findProvince, provinceName,
  POSTAL_CODE_PATTERN, POSTAL_CODE_PLACEHOLDER, PHONE_PLACEHOLDER,
} from '../data/addressOptions';
import { gstHstLabel, qstLabel } from '../utils/taxLabels';

type AddrForm = {
  addressLine1: string; addressLine2: string;
  city: string; state: string; postalCode: string;
};
const emptyAddr: AddrForm = { addressLine1: '', addressLine2: '', city: '', state: '', postalCode: '' };

export default function Checkout() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const { items, total } = useCart();
  const { isAuthenticated, isLoading } = useAuth();
  const { currency, format } = useCurrency();
  const settings = usePublicSettings();

  const [form, setForm] = useState<AddrForm>(emptyAddr);
  const [savedForm, setSavedForm] = useState<AddrForm | null>(null);
  const [useSaved, setUseSaved] = useState(false);
  // Phone is optional at sign-up, so collect it here when the profile has none.
  const [phone, setPhone] = useState('');
  const [phoneRequired, setPhoneRequired] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [taxPreview, setTaxPreview] = useState<TaxPreview | null>(null);
  const previewAbortRef = useRef<AbortController | null>(null);

  const chargesTax = !!settings && (settings.gstHstRegistered || settings.qstRegistered);
  const locked = useSaved && !!savedForm;

  useEffect(() => {
    if (isLoading) return;
    if (!isAuthenticated) navigate('/login');
    else if (items.length === 0) navigate('/cart');
  }, [isLoading, isAuthenticated, items.length, navigate]);

  useEffect(() => {
    if (!isAuthenticated) return;
    api.account.getProfile()
      .then(profile => {
        // Phone is optional at sign-up; require it here if the profile still lacks one
        setPhoneRequired(!profile.phoneNumber?.trim());
        // Only offer the saved address when the profile holds every field an order
        // requires. Address/phone are optional at sign-up, so most first-time buyers
        // have blanks here — "Use Saved Address" would prefill an unusable address.
        const hasCompleteAddress = !!findProvince(profile.state)
          && [profile.addressLine1, profile.city, profile.postalCode].every(v => v?.trim());
        if (hasCompleteAddress) {
          const saved: AddrForm = {
            addressLine1: profile.addressLine1,
            addressLine2: profile.addressLine2 ?? '',
            city: profile.city,
            state: profile.state,
            postalCode: profile.postalCode,
          };
          setSavedForm(saved);
          setForm(saved);
          setUseSaved(true);
        }
      })
      .catch(() => {});
  }, [isAuthenticated]);

  // The province drives both the shipping zone and the sales tax, so re-quote
  // whenever it or the cart changes.
  useEffect(() => {
    if (!isAuthenticated || items.length === 0) return;
    if (previewAbortRef.current) previewAbortRef.current.abort();
    const ctrl = new AbortController();
    previewAbortRef.current = ctrl;
    api.orders.taxPreview({
      items: items.map(i => ({ itemId: i.id, sizeId: i.sizeId ?? null, quantity: i.quantity })),
      state: form.state || null,
    }).then(p => {
      if (!ctrl.signal.aborted) setTaxPreview(p);
    }).catch(() => {});
    return () => ctrl.abort();
  }, [isAuthenticated, items, form.state]);

  function handleUseSavedToggle(use: boolean) {
    setUseSaved(use);
    setForm(use && savedForm ? savedForm : emptyAddr);
  }

  if (!isAuthenticated || items.length === 0) return null;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    setError(null);
    try {
      // Save the phone number to the profile if it was missing at sign-up
      if (phoneRequired) {
        await api.account.changePhone(phone.trim());
      }
      const { order, clientSecret } = await api.orders.create({
        items: items.map(i => ({ itemId: i.id, sizeId: i.sizeId ?? null, quantity: i.quantity })),
        addressLine1: form.addressLine1,
        addressLine2: form.addressLine2 || null,
        city: form.city,
        state: form.state,
        postalCode: form.postalCode,
      });
      navigate('/payment', { state: { clientSecret, total: order.total } });
    } catch (err) {
      const e = err as { code?: string };
      setError(e.code ? t(`errors.${e.code}`, { defaultValue: t('checkout.error') }) : t('checkout.error'));
    } finally {
      setLoading(false);
    }
  }

  const inputClass = 'w-full border border-border bg-cream px-4 py-3 text-sm outline-none focus:border-dark transition-colors';
  const lockedClass = locked ? 'opacity-60 cursor-default' : '';
  const labelClass = 'block text-xs uppercase tracking-widest mb-2';
  const orderTotal = taxPreview ? taxPreview.total : total;

  return (
    <div className="max-w-4xl mx-auto px-6 py-12">
      <h1 className="font-serif text-4xl font-light mb-10">{t('checkout.title')}</h1>

      <div className="grid md:grid-cols-[1fr_300px] gap-12">
        <form onSubmit={handleSubmit} className="space-y-6">
          <div>
            <label className={labelClass}>{t('checkout.address')}</label>
            {savedForm && (
              <div className="flex gap-4 mb-3">
                <button type="button" onClick={() => handleUseSavedToggle(true)}
                  className={`text-xs uppercase tracking-widest px-4 py-2 border transition-colors cursor-pointer ${useSaved ? 'bg-dark text-white border-dark' : 'border-border hover:border-dark'}`}>
                  {t('checkout.useSavedAddress')}
                </button>
                <button type="button" onClick={() => handleUseSavedToggle(false)}
                  className={`text-xs uppercase tracking-widest px-4 py-2 border transition-colors cursor-pointer ${!useSaved ? 'bg-dark text-white border-dark' : 'border-border hover:border-dark'}`}>
                  {t('checkout.enterNewAddress')}
                </button>
              </div>
            )}
            <p className="text-xs text-muted">{t('checkout.canadaOnly')}</p>
          </div>

          {/* Phone — only when the profile has none (optional at sign-up) */}
          {phoneRequired && (
            <div>
              <label className={labelClass}>{t('auth.phoneNumber')}</label>
              <input
                type="tel"
                value={phone}
                onChange={e => setPhone(e.target.value)}
                required
                placeholder={PHONE_PLACEHOLDER}
                className={inputClass}
              />
            </div>
          )}

          <div>
            <label className={labelClass}>{t('auth.addressLine1')}</label>
            <input
              type="text"
              value={form.addressLine1}
              onChange={e => setForm(f => ({ ...f, addressLine1: e.target.value }))}
              required
              readOnly={locked}
              className={`${inputClass} ${lockedClass}`}
            />
          </div>

          <div>
            <label className={labelClass}>{t('auth.addressLine2')}<span className="text-muted normal-case tracking-normal ml-1.5 text-[10px]">({t('auth.optional')})</span></label>
            <input
              type="text"
              value={form.addressLine2}
              onChange={e => setForm(f => ({ ...f, addressLine2: e.target.value }))}
              readOnly={locked}
              className={`${inputClass} ${lockedClass}`}
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className={labelClass}>{t('auth.city')}</label>
              <input
                type="text"
                value={form.city}
                onChange={e => setForm(f => ({ ...f, city: e.target.value }))}
                required
                readOnly={locked}
                className={`${inputClass} ${lockedClass}`}
              />
            </div>
            <div>
              <label className={labelClass}>{t('auth.province')}</label>
              <select
                value={form.state}
                onChange={e => setForm(f => ({ ...f, state: e.target.value }))}
                required
                disabled={locked}
                className={`${inputClass} appearance-none cursor-pointer ${lockedClass}`}
              >
                <option value="" disabled>— {t('auth.province')} —</option>
                {PROVINCES.map(p => (
                  <option key={p.code} value={p.code}>{provinceName(p.code, i18n.language)}</option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <label className={labelClass}>{t('auth.postalCode')}</label>
            <input
              type="text"
              value={form.postalCode}
              onChange={e => setForm(f => ({ ...f, postalCode: e.target.value.toUpperCase() }))}
              required
              pattern={POSTAL_CODE_PATTERN}
              placeholder={POSTAL_CODE_PLACEHOLDER}
              readOnly={locked}
              className={`${inputClass} uppercase ${lockedClass}`}
            />
          </div>

          {currency !== 'CAD' && (
            <p className="text-xs text-muted border border-border px-4 py-3 leading-relaxed">
              {t('checkout.currencyNotice')}
            </p>
          )}

          {error && <p className="text-red-500 text-sm">{error}</p>}

          <button
            type="submit"
            disabled={loading}
            className="w-full bg-dark text-white text-xs uppercase tracking-widest py-4 hover:bg-gold transition-colors disabled:opacity-50 cursor-pointer"
          >
            {loading ? t('checkout.processing') : t('checkout.placeOrder')}
          </button>
        </form>

        {/* Order summary */}
        <div>
          <div className="border border-border p-6">
            <h2 className="text-xs uppercase tracking-widest mb-6">{t('checkout.orderSummary')}</h2>
            <div className="space-y-3 mb-4">
              {items.map(item => (
                <div key={`${item.id}-${item.sizeId ?? ''}`} className="flex justify-between text-sm">
                  <span className="text-muted">{item.name} × {item.quantity}</span>
                  <span>{format(item.price * item.quantity)}</span>
                </div>
              ))}
            </div>
            {taxPreview && (
              <div className="space-y-1 border-t border-border pt-3 mb-3">
                <div className="flex justify-between text-sm text-muted">
                  <span>{t('cart.subtotal')}</span>
                  <span>{format(taxPreview.subtotal)}</span>
                </div>
                <div className="flex justify-between text-sm text-muted">
                  <span>{t('checkout.shippingFee')}</span>
                  <span>{taxPreview.shippingFee > 0 ? `+${format(taxPreview.shippingFee)}` : t('checkout.freeShipping')}</span>
                </div>
                {taxPreview.gstHstAmount > 0 && (
                  <div className="flex justify-between text-sm text-muted">
                    <span>{gstHstLabel(t, form.state)}</span>
                    <span>+{format(taxPreview.gstHstAmount)}</span>
                  </div>
                )}
                {taxPreview.qstAmount > 0 && (
                  <div className="flex justify-between text-sm text-muted">
                    <span>{qstLabel(t)}</span>
                    <span>+{format(taxPreview.qstAmount)}</span>
                  </div>
                )}
              </div>
            )}
            <div className="border-t border-border pt-4 flex justify-between text-sm font-medium">
              <span>{t('cart.total')}</span>
              <span>{format(orderTotal)}</span>
            </div>
            {chargesTax && !form.state && (
              <p className="text-xs text-muted mt-2 leading-relaxed">{t('checkout.taxesOnceProvince')}</p>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
