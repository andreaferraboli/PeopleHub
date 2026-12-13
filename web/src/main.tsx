import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'
import { illustrationsReady, preloadGameAssets } from './lib/preload'
import './index.css'

void preloadGameAssets()

const lang = navigator.language.toLowerCase().startsWith('it') ? 'it' : 'en'
// Give illustrations a short head start, never block the first render on them.
const decodeBudget = new Promise((resolve) => setTimeout(resolve, 1500))
void Promise.race([illustrationsReady, decodeBudget]).then(() => {
    createRoot(document.getElementById('root')!).render(
        <StrictMode>
            <App lang={lang} path={location.pathname} />
        </StrictMode>,
    )
})

// The Android regia WebView has its own HTTP cache, and service worker requests
// would bypass the host allowlist of its WebViewClient.
if (import.meta.env.PROD && 'serviceWorker' in navigator && !window.PeopleHubGroup) {
    window.addEventListener('load', () => {
        void navigator.serviceWorker.register('/sw.js', { updateViaCache: 'none' }).catch(() => {
            // HTTP caching still works in private browsers and older WebViews.
        })
    })
}
