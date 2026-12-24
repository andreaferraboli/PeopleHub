import { useSyncExternalStore } from 'react'

export const styles = {
    original: 'Originale',
    anime: 'Anime',
    'legno-dipinto': 'Legno dipinto',
    'cinema-3d': 'Cinema 3D',
    'ukiyo-e': 'Ukiyo-e',
    'giardino-zen': 'Giardino zen',
    infrarosso: 'Infrarosso',
} as const

export type Style = keyof typeof styles
const key = 'peoplehub.illustrationStyle'
const changed = 'peoplehub:illustration'
let memory: Style | undefined

export function parseStyle(value?: string | null): Style {
    return value && Object.hasOwn(styles, value) ? (value as Style) : 'original'
}

export function currentStyle(): Style {
    if (typeof window === 'undefined') return 'original'
    try {
        const native = window.PeopleHubGroup?.getIllustrationStyle?.()
        return parseStyle(native ?? memory ?? window.localStorage.getItem(key))
    } catch {
        return memory ?? 'original'
    }
}

export function selectStyle(style: Style) {
    try {
        window.localStorage.setItem(key, style)
        memory = undefined
    } catch {
        memory = style
    }
    window.dispatchEvent(new Event(changed))
}

function subscribe(notify: () => void) {
    window.addEventListener(changed, notify)
    window.addEventListener('storage', notify)
    return () => {
        window.removeEventListener(changed, notify)
        window.removeEventListener('storage', notify)
    }
}

export function useStyle() {
    return useSyncExternalStore(subscribe, currentStyle, () => 'original' as const)
}

// Vite returns URL strings here. Only the displayed images are decoded.
const files = import.meta.glob<string>(
    '../../../core/ui/src/main/assets/illustrations/*/games_gift.webp',
    { eager: true, query: '?url', import: 'default' },
)
const webFiles = import.meta.glob<string>('../illustrations/*/web_*.webp', {
    eager: true, query: '?url', import: 'default',
})

export function illustration(style: Style, id: string): string | undefined {
    if (style === 'original') return undefined
    if (id === 'games_gift') {
        return files[`../../../core/ui/src/main/assets/illustrations/${style}/games_gift.webp`]
    }
    return webFiles[`../illustrations/${style}/${id}.webp`]
}
