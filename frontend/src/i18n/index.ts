import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import en from './en.json'
import id from './id.json'

const STORAGE_KEY = 'assethub.lang'

// Bahasa Indonesia is the default (NFR-USA-01).
// shortcut: language is kept per device in localStorage; move to the user profile on the server if users switch devices often.
void i18n.use(initReactI18next).init({
  resources: { id: { translation: id }, en: { translation: en } },
  lng: localStorage.getItem(STORAGE_KEY) ?? 'id',
  fallbackLng: 'id',
  interpolation: { escapeValue: false },
})

i18n.on('languageChanged', (lng) => {
  localStorage.setItem(STORAGE_KEY, lng)
  document.documentElement.lang = lng
})

export default i18n
