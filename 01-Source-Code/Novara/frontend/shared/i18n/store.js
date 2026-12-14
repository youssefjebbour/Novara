import { useSyncExternalStore } from 'react';
import ar from './ar.json';
import zh from './zh.json';
import fr from './fr.json';

export const languages = [
  { code: 'en', name: 'English', locale: 'en-US' },
  { code: 'ar', name: 'العربية', locale: 'ar' },
  { code: 'zh', name: '中文', locale: 'zh-CN' },
  { code: 'fr', name: 'Français', locale: 'fr-FR' },
];
const valid = value => languages.some(language => language.code === value);
const key = 'novara-language';
const listeners = new Set();
function savedLanguage() {
  if (typeof window === 'undefined') return 'en';
  const cookie = document.cookie.split('; ').find(part => part.startsWith(key + '='))?.split('=')[1];
  if (valid(cookie)) return cookie;
  try { const saved = localStorage.getItem(key); if (valid(saved)) return saved; } catch { /* Private browsing may disable storage. */ }
  return 'en';
}
let language = savedLanguage();
function applyDocument() {
  if (typeof document === 'undefined') return;
  document.documentElement.lang = language;
  document.documentElement.dir = language === 'ar' ? 'rtl' : 'ltr';
}
applyDocument();
export function setLanguage(next) {
  if (!valid(next)) return;
  try { localStorage.setItem(key, next); } catch { /* Selection still works for this page. */ }
  document.cookie = `${key}=${next}; Path=/; Max-Age=31536000; SameSite=Lax`;
  if (next === language) return;
  language = next;
  applyDocument();
  listeners.forEach(listener => listener());
}
const subscribe = listener => { listeners.add(listener); return () => listeners.delete(listener); };
export const getLanguage = () => language;
export const useLanguage = () => useSyncExternalStore(subscribe, getLanguage, () => 'en');
if (typeof window !== 'undefined') {
  // Cookies share the preference between the storefront and admin ports.
  window.addEventListener('focus', () => setLanguage(savedLanguage()));
  window.addEventListener('storage', event => { if (event.key === key && valid(event.newValue)) setLanguage(event.newValue); });
}

const dictionaries = { ar, zh, fr };
const normalize = text => text.trim().replace(/\s+/g, ' ').replaceAll('_', ' ').toLowerCase();
const indexes = Object.fromEntries(Object.entries(dictionaries).map(([code, entries]) => [code, new Map(Object.entries(entries).map(([key, value]) => [normalize(key), value]))]));
const escape = text => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const patterns = Object.fromEntries(Object.entries(dictionaries).map(([code, entries]) => [code, Object.entries(entries).filter(([key]) => /\{\d+\}/.test(key)).map(([key, value]) => {
  const slots = [...key.matchAll(/\{(\d+)\}/g)].map(match => match[1]);
  return { regex: new RegExp('^' + key.split(/\{\d+\}/).map(escape).join('(.+?)') + '$', 'i'), slots, value };
})]));

export function translate(text, code = language) {
  if (typeof text !== 'string' || code === 'en' || !text.trim()) return text;
  const trimmed = text.trim().replace(/\s+/g, ' ');
  let result = dictionaries[code]?.[trimmed] ?? indexes[code]?.get(normalize(trimmed));
  if (!result) {
    for (const pattern of patterns[code] || []) {
      const match = pattern.regex.exec(trimmed);
      if (match) {
        result = pattern.value.replace(/\{(\d+)\}/g, (_, slot) => match[pattern.slots.indexOf(slot) + 1] || '');
        break;
      }
    }
  }
  if (!result) return text;
  return (text.match(/^\s*/)?.[0] || '') + result + (text.match(/\s*$/)?.[0] || '');
}
