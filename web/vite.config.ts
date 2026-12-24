import { createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { RIVE_ENABLED } from './src/animation/config'

const path = (relative: string) => fileURLToPath(new URL(relative, import.meta.url))

function gameAssets(): Plugin {
    return {
        name: 'peoplehub-assets',
        transformIndexHtml(_, { bundle }) {
            const files = Object.keys(bundle ?? {})
            const hasRive = RIVE_ENABLED && files.some((name) => name.endsWith('.riv'))
            return files
                .filter((name) => name.endsWith('.woff2') || (hasRive && /\.(riv|wasm)$/.test(name)))
                .map((name) => ({
                    tag: 'link',
                    injectTo: 'head' as const,
                    attrs: {
                        rel: 'preload',
                        href: '/' + name,
                        crossorigin: 'anonymous',
                        ...(name.endsWith('.woff2')
                            ? { as: 'font', type: 'font/woff2' }
                            : { as: 'fetch', media: '(prefers-reduced-motion: no-preference)' }),
                    },
                }))
        },
        generateBundle(_, bundle) {
            // Vite emits URL assets before it tree-shakes the disabled player import.
            if (!RIVE_ENABLED) {
                for (const name of Object.keys(bundle)) {
                    if (/\.(riv|wasm)$/.test(name)) delete bundle[name]
                }
            }
            for (const font of ['Geist', 'InstrumentSerif']) {
                const fileName = 'licenses/OFL-' + font + '.txt'
                this.emitFile({
                    type: 'asset',
                    fileName,
                    source: readFileSync(path('../core/ui/src/main/assets/' + fileName)),
                })
            }
        },
    }
}

function serviceWorker(): Plugin {
    return {
        name: 'peoplehub-precache',
        apply: 'build',
        generateBundle: {
            order: 'post',
            handler(_, bundle) {
                const worker = readFileSync(path('./sw.js'), 'utf8')
                const files = Object.keys(bundle).sort()
                const hash = createHash('sha256').update(worker)
                for (const name of files) {
                    const file = bundle[name]
                    hash.update(name).update(file.type === 'chunk' ? file.code : file.source)
                }
                const paths = files.map((name) => '/' + name)
                this.emitFile({
                    type: 'asset',
                    fileName: 'sw.js',
                    source: `const BUILD_ID = '${hash.digest('hex')}'\nconst PRECACHE = ${JSON.stringify(paths)}\n${worker}`,
                })
            },
        },
    }
}

export default defineConfig({
    plugins: [react(), tailwindcss(), gameAssets(), serviceWorker()],
    resolve: { alias: { '@': path('./src') } },
    server: {
        fs: {
            allow: [
                path('.'),
                path('../core/ui/src/main/res/font'),
                path('../core/ui/src/main/assets/illustrations'),
                path('../feature/games/src/main/res/drawable-nodpi/games_gift.webp'),
                path('../feature/games/src/main/assets/games'),
                path('../feature/games/src/main/res/raw/peoplehub_group.riv'),
            ],
        },
    },
})
