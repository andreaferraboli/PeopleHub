import { RIVE_ENABLED } from '@/animation/config'
import type { preparePlayer } from '@/animation/preparePlayer'

type PlayerAssets = NonNullable<Awaited<ReturnType<typeof preparePlayer>>>
let ready: PlayerAssets | null = null
let loading: Promise<PlayerAssets | null> | undefined

export function cachedPlayer() {
    return ready
}

export function loadPlayer() {
    if (!RIVE_ENABLED) return null
    loading ??= import('@/animation/preparePlayer')
        .then(({ preparePlayer }) => preparePlayer())
        .then(
            (assets) => {
                ready = assets
                return assets
            },
            () => {
                // Keep MotionScene on screen. A later scene can retry after a network failure.
                loading = undefined
                return null
            },
        )
    return loading
}

// CardFan, MotionScene and icons are inline SVG. Keep any standalone illustrations decoded too.
const images = import.meta.glob<string>('../assets/**/*.{webp,png,jpg,jpeg,avif,svg}', {
    eager: true,
    query: '?url',
    import: 'default',
})
// Retain the decoded elements for the lifetime of the page.
export const illustrationsReady = Promise.all(
    Object.values(images).map(async (url) => {
        const image = new Image()
        image.src = url
        try {
            await image.decode()
            return image
        } catch {
            return null
        }
    }),
)

export function preloadGameAssets() {
    document.fonts.forEach((font) => void font.load().catch(() => {}))
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches ? null : loadPlayer()
}
