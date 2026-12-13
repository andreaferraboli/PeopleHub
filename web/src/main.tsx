import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'
import { preloadGameAssets } from './lib/preload'
import './index.css'

void preloadGameAssets()

const lang = navigator.language.toLowerCase().startsWith('it') ? 'it' : 'en'
createRoot(document.getElementById('root')!).render(
    <StrictMode>
        <App lang={lang} path={location.pathname} />
    </StrictMode>,
)
