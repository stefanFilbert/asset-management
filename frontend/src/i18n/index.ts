import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import en from './en.json'
import id from './id.json'

const CHOSEN_KEY = 'assethub.language' // picked by the user on this device
const DEFAULT_KEY = 'assethub.language.default' // the company default, kept for opening offline

// shortcut: language is kept per device in localStorage; move to the user profile on the server if users switch devices often.
void i18n.use(initReactI18next).init({
  resources: { id: { translation: id }, en: { translation: en } },
  // Bahasa Indonesia unless the device or the general settings say otherwise (NFR-USA-01, FR-SET-03)
  lng: localStorage.getItem(CHOSEN_KEY) ?? localStorage.getItem(DEFAULT_KEY) ?? 'id',
  fallbackLng: 'id',
  interpolation: { escapeValue: false },
})
document.documentElement.lang = i18n.language

i18n.on('languageChanged', (lng) => {
  document.documentElement.lang = lng
})

/** The user's own choice; it wins over the company default on this device. */
export function chooseLanguage(lng: string) {
  localStorage.setItem(CHOSEN_KEY, lng)
  return i18n.changeLanguage(lng)
}

/** The default language from the general settings, used until the user picks one. */
export function applyDefaultLanguage(lng: string) {
  localStorage.setItem(DEFAULT_KEY, lng)
  if (!localStorage.getItem(CHOSEN_KEY) && i18n.language !== lng) void i18n.changeLanguage(lng)
}

export default i18n
