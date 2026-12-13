import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'
import './index.css'

const lang = navigator.language.toLowerCase().startsWith('it') ? 'it' : 'en'
createRoot(document.getElementById('root')!).render(
    <StrictMode>
        <App lang={lang} path={location.pathname} />
    </StrictMode>,
)
