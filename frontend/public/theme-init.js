// Apply the saved theme before first paint so dark mode doesn't flash.
// A separate file (not an inline script) so the Content-Security-Policy can forbid inline scripts.
try {
  var t = localStorage.getItem('focusplan.theme')
  if (t === 'light' || t === 'dark') document.documentElement.dataset.theme = t
} catch {
  // Storage blocked: fall back to the system theme.
}
