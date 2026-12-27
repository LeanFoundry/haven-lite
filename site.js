(() => {
'use strict';

// Theme: one button cycles Auto, Light, Dark. Auto follows the device; a choice is kept in localStorage.
const themeButton = document.querySelector('.theme');
const themeName = themeButton.querySelector('.theme-name');
const themes = { auto: 'Auto', light: 'Light', dark: 'Dark' };
const order = Object.keys(themes);
const showTheme = () => { themeName.textContent = themes[document.documentElement.dataset.theme || 'auto']; };
showTheme();
themeButton.addEventListener('click', () => {
  const root = document.documentElement;
  const next = order[(order.indexOf(root.dataset.theme || 'auto') + 1) % order.length];
  if (next === 'auto') delete root.dataset.theme; else root.dataset.theme = next;
  // The browser bar follows the page: a fixed colour for a choice, the device setting for Auto.
  for (const meta of document.querySelectorAll('meta[name=theme-color]')) {
    const dark = next === 'auto' ? meta.media.includes('dark') : next === 'dark';
    meta.content = dark ? '#11151d' : '#edf0f4';
  }
  try {
    if (next === 'auto') localStorage.removeItem('haven-lite-theme'); else localStorage.setItem('haven-lite-theme', next);
  } catch (e) {}
  showTheme();
});

// Contents: open on wide screens, closed on narrow ones.
const toc = document.querySelector('.toc');
if (toc) {
  const narrow = matchMedia('(max-width: 1000px)');
  const fit = () => { toc.open = !narrow.matches; };
  fit();
  narrow.addEventListener('change', fit);
  toc.addEventListener('click', e => { if (narrow.matches && e.target.closest('a')) toc.open = false; });
}
})();
