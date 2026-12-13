import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

const path = (relative: string) => fileURLToPath(new URL(relative, import.meta.url))
const riv = 'peoplehub_group.riv'
const source = path('../feature/games/src/main/res/raw/' + riv)
const hasRive = existsSync(source)

function gameAssets(): Plugin {
    return {
        name: 'peoplehub-assets',
        configureServer(server) {
            if (hasRive)
                server.middlewares.use('/' + riv, (_, res) => {
                    res.setHeader('Content-Type', 'application/octet-stream')
                    res.end(readFileSync(source))
                })
        },
        generateBundle() {
            if (hasRive) this.emitFile({ type: 'asset', fileName: riv, source: readFileSync(source) })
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
    define: { __GROUP_RIVE__: JSON.stringify(hasRive ? '/' + riv : null) },
    server: {
        fs: {
            allow: [
                path('.'),
                path('../core/ui/src/main/res/font'),
                path('../feature/games/src/main/assets/games'),
            ],
        },
    },
})
