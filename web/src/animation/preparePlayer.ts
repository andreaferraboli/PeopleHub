import wasm from '@rive-app/canvas-lite/rive.wasm?url'

// The Android export is optional. Vite gives it the same hashed /assets/ URL as the fonts.
const [groupRive] = Object.values(
    import.meta.glob<string>('../../../feature/games/src/main/res/raw/peoplehub_group.riv', {
        eager: true,
        query: '?url',
        import: 'default',
    }),
)

// RiveFile.init fetches the .riv and initializes the local WASM in parallel.
export async function preparePlayer() {
    if (!groupRive) return null
    const [{ default: Player }, { RuntimeLoader, RiveFile }] = await Promise.all([
        import('@/animation/RivePlayer'),
        import('@rive-app/canvas-lite'),
    ])
    RuntimeLoader.setWasmUrl(wasm)
    RuntimeLoader.setWasmFallbackUrl(null)
    const file = new RiveFile({ src: groupRive, enableRiveAssetCDN: false })
    await file.init()
    // Hold one reference for the page. Unmounting the last canvas releases its own reference.
    file.getInstance()
    return { Player, file }
}
