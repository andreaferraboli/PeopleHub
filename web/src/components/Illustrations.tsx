import { useRef, useState, type ReactNode } from 'react'
import { Palette } from 'lucide-react'
import { illustration, selectStyle, styles, useStyle, type Style } from '@/lib/illustrations'
import originalGift from '../../../feature/games/src/main/res/drawable-nodpi/games_gift.webp'

export function StylePicker({ title, original }: { title: string; original: string }) {
    const dialog = useRef<HTMLDialogElement>(null)
    const selected = useStyle()
    if (typeof window !== 'undefined' && window.PeopleHubGroup?.getIllustrationStyle) return null
    return (
        <>
            <button type="button" className="grid size-11 shrink-0 place-items-center rounded-full text-gold"
                aria-label={title} aria-haspopup="dialog" onClick={() => dialog.current?.showModal()}>
                <Palette aria-hidden="true" size={21} />
            </button>
            <dialog ref={dialog} aria-label={title} className="m-auto max-h-[85dvh] w-80 max-w-[94vw] overflow-auto rounded-3xl bg-surface p-4 text-paper backdrop:bg-black/60"
                onClick={event => { if (event.target === dialog.current) dialog.current.close() }}>
                <fieldset>
                    <legend className="mb-3 text-lg font-semibold">{title}</legend>
                    {(Object.keys(styles) as Style[]).map(style => (
                        <label key={style} className="flex min-h-15 cursor-pointer items-center gap-3">
                            <img alt="" width={76} height={43} loading="lazy" className="rounded-lg"
                                src={illustration(style, 'games_gift') ?? originalGift}
                                onError={e => { if (e.currentTarget.getAttribute('src') !== originalGift) e.currentTarget.src = originalGift }} />
                            <span className="grow">{style === 'original' ? original : styles[style]}</span>
                            <input type="radio" name="illustration-style" className="size-5 accent-gold"
                                checked={style === selected} onChange={() => selectStyle(style)} />
                        </label>
                    ))}
                </fieldset>
                <form method="dialog"><button className="mt-3 min-h-11 w-full rounded-xl bg-gold text-ink">OK</button></form>
            </dialog>
        </>
    )
}

/** Replaces the decorative layer only, preserving its parent's animation and live overlays. */
export function ArtLayer({ id, children, x = 0, y = 0, width = 120, height = 120 }: {
    id: string; children: ReactNode; x?: number; y?: number; width?: number; height?: number
}) {
    const src = illustration(useStyle(), id)
    const [failed, setFailed] = useState<string>()
    if (!src || src === failed) return <>{children}</>
    return <image x={x} y={y} width={width} height={height} href={src} onError={() => setFailed(src)} />
}
