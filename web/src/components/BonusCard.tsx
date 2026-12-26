import { useEffect, useRef, useState } from 'react'
import { ChevronDown, RefreshCw } from 'lucide-react'
import { Button } from './ui/button'
import type { Language } from '@/game/decks'
import { locale } from '@/lib/locale'
import './bonus-card.css'

function BonusFan() {
    return (
        <svg aria-hidden className="bonus-fan h-14 w-16 shrink-0" viewBox="0 0 64 56" fill="none">
            <g stroke="currentColor">
                <rect
                    x="14"
                    y="12"
                    width="30"
                    height="39"
                    rx="5"
                    transform="rotate(-24 29 44)"
                    fill="var(--color-row)"
                />
                <rect
                    x="20"
                    y="9"
                    width="30"
                    height="41"
                    rx="5"
                    transform="rotate(-7 35 44)"
                    fill="var(--color-hi)"
                />
                <g transform="rotate(13 40 27)">
                    <rect x="25" y="6" width="31" height="43" rx="5" fill="currentColor" />
                    <rect
                        x="28"
                        y="9"
                        width="25"
                        height="37"
                        rx="3"
                        stroke="var(--color-ink)"
                        strokeOpacity=".6"
                    />
                    <path
                        d="M40.5 14 Q41.5 26 51 27.5 Q41.5 29 40.5 41 Q39.5 29 30 27.5 Q39.5 26 40.5 14Z"
                        fill="var(--color-ink)"
                        stroke="none"
                    />
                </g>
            </g>
            <path d="M12 0 Q13 7 19 8 Q13 9 12 16 Q11 9 5 8 Q11 7 12 0Z" fill="var(--color-paper)" />
        </svg>
    )
}

export function BonusCard({
    lang,
    cards,
    duo = false,
}: {
    lang: Language
    cards: string[]
    duo?: boolean
}) {
    const { t } = locale(lang)
    const [open, setOpen] = useState(false)
    const [index, setIndex] = useState(0)
    const fan = useRef<HTMLDivElement>(null)
    useEffect(() => {
        // Keep the new prompt above the sticky host controls, even on a short screen.
        if (open) fan.current?.scrollIntoView({ block: 'nearest' })
    }, [open, index])
    return (
        <div ref={fan} className="bonus-card glass rounded-card border-gold/30">
            <button
                type="button"
                className="flex w-full items-center gap-3 rounded-card px-3 py-2 text-left sm:px-5"
                aria-expanded={open}
                aria-controls="bonus-challenge"
                onClick={() => setOpen(!open)}
            >
                <BonusFan />
                <span className="grow">
                    <span className="block font-serif text-[1.65rem] leading-tight">
                        {t('Carta bonus', 'Bonus card')}
                    </span>
                    <span className="text-sm text-muted">
                        {duo
                            ? t('Sfida a due', 'Duo challenge')
                            : t('Sfida di gruppo', 'Group challenge')}
                    </span>
                </span>
                <span className="flex items-center gap-1 text-sm font-medium text-gold">
                    {open ? t('Chiudi', 'Close') : t('Scopri', 'Reveal')}
                    <ChevronDown aria-hidden className="size-4 shrink-0" />
                </span>
            </button>
            <div id="bonus-challenge" hidden={!open} className="mx-4 border-t border-gold/20 pb-3">
                <div aria-live="polite" aria-atomic="true">
                    {open && (
                        <p
                            key={index}
                            className="bonus-draw py-4 text-center font-serif text-2xl leading-tight"
                        >
                            {cards[index]}
                        </p>
                    )}
                </div>
                <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="pl-2 text-sm text-muted">
                        {index + 1} / {cards.length}
                    </span>
                    <Button
                        type="button"
                        variant="soft"
                        onClick={() => setIndex((i) => (i + 1) % cards.length)}
                    >
                        <RefreshCw aria-hidden />
                        {t('Pesca ancora', 'Draw again')}
                    </Button>
                </div>
            </div>
        </div>
    )
}
