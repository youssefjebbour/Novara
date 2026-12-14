import React from 'react';
import { Languages } from 'lucide-react';
import { languages, setLanguage, useLanguage, translate } from './i18n/store';
import './language.css';

export default function LanguageSwitcher() {
  const language = useLanguage();
  return <div className="language-switcher" translate="no">
    <Languages size={17} aria-hidden="true" />
    <select aria-label={translate('Language', language)} value={language} onChange={event => setLanguage(event.target.value)}>
      {languages.map(item => <option key={item.code} value={item.code} lang={item.code}>{item.name}</option>)}
    </select>
  </div>;
}
