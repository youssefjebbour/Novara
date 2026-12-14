import { createContext, useContext } from 'react';
import { jsx as render, Fragment } from 'react/jsx-runtime';
import { Route } from 'react-router-dom';
import { translate, useLanguage } from './store';
export { Fragment };
const OriginalText = createContext(false);
const untouched = new Set(['script', 'style', 'code', 'pre', 'textarea', 'title']);

// Localize presentation at React's element boundary, never DOM mutations or API values.
// Existing forms, refs, keys and component state survive a language change.
function LocalizedElement({ __novaraTag: tag, ...source }) {
  const language = useLanguage();
  const inherited = useContext(OriginalText);
  const skip = inherited || source.translate === 'no' || untouched.has(tag);
  let props = source;
  if (!skip) {
    props = { ...source };
    const text = child => typeof child === 'string' ? translate(child, language) : Array.isArray(child) ? child.map(text) : child;
    props.children = text(source.children);
    for (const name of ['aria-label', 'aria-description', 'placeholder', 'title', 'alt', 'label']) {
      if (typeof props[name] === 'string') props[name] = translate(props[name], language);
    }
    // An option without value otherwise submits its translated label to the backend.
    if (tag === 'option' && source.value === undefined && typeof source.children === 'string') props.value = source.children;
  }
  const element = render(tag, props);
  return skip && !inherited ? render(OriginalText.Provider, { value: true, children: element }) : element;
}
export function jsx(type, props, key) {
  // React Router inspects Route/Fragment element types before rendering them.
  if (type === Route || type === Fragment) return render(type, props, key);
  return render(LocalizedElement, { ...props, __novaraTag: type }, key);
}
export const jsxs = jsx;
