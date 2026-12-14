import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';

import en from './locales/en.json';
import fr from './locales/fr.json';
import es from './locales/es.json';

/**
 * Saved choice first, then the browser: French for French browsers, English otherwise
 * (Spanish stays available from the language menu).
 */
export function initialLanguage(): 'en' | 'fr' | 'es' {
  const saved = localStorage.getItem('language');
  if (saved === 'en' || saved === 'fr' || saved === 'es') return saved;
  return navigator.language?.toLowerCase().startsWith('fr') ? 'fr' : 'en';
}

i18n
  .use(initReactI18next)
  .init({
    resources: {
      en: { translation: en },
      fr: { translation: fr },
      es: { translation: es },
    },
    lng: initialLanguage(),
    fallbackLng: 'en',
    interpolation: {
      escapeValue: false,
    },
  });

export default i18n;
