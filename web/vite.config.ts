import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

const path = (relative: string) => fileURLToPath(new URL(relative, import.meta.url))

function gameAssets(): Plugin {
    return {
        name: 'peoplehub-assets',
        transformIndexHtml(_, { bundle }) {
            const files = Object.keys(bundle ?? {})
            const hasRive = files.some((name) => name.endsWith('.riv'))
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
        generateBundle() {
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

export default defineConfig({
    plugins: [react(), tailwindcss(), gameAssets()],
    resolve: { alias: { '@': path('./src') } },
    server: {
        fs: {
            allow: [
                path('.'),
                path('../core/ui/src/main/res/font'),
                path('../feature/games/src/main/assets/games'),
                path('../feature/games/src/main/res/raw/peoplehub_group.riv'),
            ],
        },
    },
})
