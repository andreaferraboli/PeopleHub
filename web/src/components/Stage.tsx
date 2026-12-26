import { Check, Sparkle } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from '@/lib/utils'
import { isBot, type GameView, type Player } from '@/game/view'
import { locale } from '@/lib/locale'

export function Rise({
    children,
    className,
    delay = 0,
}: {
    children: ReactNode
    className?: string
    delay?: number
}) {
    return (
        <div className={cn('rise', className)} style={{ animationDelay: delay + 's' }}>
            {children}
        </div>
    )
}
export function Brand() {
    return (
        <span className="flex items-center gap-2.5 font-serif text-[25px] italic">
            <span className="mark grid size-8 place-items-center rounded-[11px] text-ink">
                <Sparkle size={18} />
            </span>
            PeopleHub
        </span>
    )
}
export function Avatar({
    p,
    checked,
    highlight,
    className,
}: {
    p: Player
    checked?: boolean
    highlight?: boolean
    className?: string
}) {
    const seed = Array.from(p.id).reduce((n, c) => n * 31 + c.charCodeAt(0), 0)
    const turn = (seed * 83) % 360
    const tint = highlight
        ? 'var(--color-gold)'
        : `color-mix(in srgb, var(--color-gold) ${(seed * 29) % 79}%, var(--color-paper))`
    return (
        <span
            aria-hidden
            className={cn(
                'relative grid size-12 shrink-0 place-items-center rounded-full border border-track font-serif text-2xl',
                highlight && 'border-gold/60 text-gold ring-3 ring-gold/10',
                className,
            )}
            style={{
                background: `linear-gradient(${turn}deg, var(--color-surface), color-mix(in srgb,${tint} ${highlight ? 28 : 30 + ((seed * 7) % 16)}%,var(--color-hi)))`,
            }}
        >
            {Array.from(p.name)[0]?.toUpperCase()}
            {checked && (
                <span className="absolute -right-1 -bottom-1 grid size-5 place-items-center rounded-full bg-gold text-ink ring-2 ring-surface">
                    <Check size={14} />
                </span>
            )}
        </span>
    )
}
// Inspired by Avatar Circles (21st.dev / dillionverma), with local monograms.
export function AvatarStack({ players }: { players: Player[] }) {
    const visible = players.slice(0, 3)
    const extra = players.length - visible.length
    return (
        <div aria-hidden className="flex shrink-0 -space-x-3">
            {visible.map((p) => (
                <Avatar key={p.id} p={p} className="size-9 text-xl ring-2 ring-ink" />
            ))}
            {extra > 0 && (
                <span className="relative grid size-9 place-items-center rounded-full bg-hi text-xs font-medium text-gold ring-2 ring-ink">
                    +{extra}
                </span>
            )}
        </div>
    )
}
export function RoundHeader({ view }: { view: GameView }) {
    const { game, t } = locale(view.lang)
    const round = view.index + 1
    const total = view.cards.length
    return (
        <header className="py-2">
            <div className="flex items-center justify-between gap-2">
                <h3>{game(view.round.game)}</h3>
                <span className="whitespace-nowrap text-sm text-muted">
                    <span className="sr-only">{t('Turno', 'Round')} </span>
                    <strong className="font-semibold text-gold">{round}</strong> / {total}
                </span>
            </div>
            <div aria-hidden className="mt-1 flex h-4 items-center gap-0.5">
                {view.cards.map((c, i) => (
                    <span
                        key={c.game + ':' + c.id}
                        className={cn(
                            'relative h-1 flex-1 rounded-full bg-track',
                            i < view.index && 'bg-gold',
                            i === view.index && 'bg-linear-to-r from-gold from-50% to-track to-50%',
                        )}
                    >
                        {i === view.index && (
                            <span className="round-spark absolute top-1/2 left-1/2 -translate-1/2">
                                <Sparkle className="size-4 fill-gold text-gold" />
                            </span>
                        )}
                    </span>
                ))}
            </div>
        </header>
    )
}
export function Bar({ percent, accent = true }: { percent: number; accent?: boolean }) {
    return (
        <div className="h-2 overflow-hidden rounded-full bg-track">
            <div
                className={cn('bar-fill h-full rounded-full', accent ? 'bg-gold' : 'bg-muted')}
                style={{ width: percent + '%' }}
            />
        </div>
    )
}
/**
 * Test sessions only: nothing played here is saved. It sits in the page flow above the screen, below
 * the stage's safe-area padding, so it never covers the round header or the regia controls.
 */
export function TestPill({ view }: { view: GameView }) {
    const { t } = locale(view.lang)
    if (!view.test) return null
    return (
        <div className="pointer-events-none -mt-1 mb-1 flex shrink-0 justify-center">
            <span
                role="status"
                title={t('Partita di prova, non viene salvata', 'Test game, nothing is saved')}
                className="caps rounded-full border border-gold/40 bg-ink/80 px-2.5 py-0.5 text-[10px] leading-4 text-gold"
            >
                Test
                <span className="sr-only">
                    {' '}
                    · {t('partita di prova, non viene salvata', 'test game, nothing is saved')}
                </span>
            </span>
        </div>
    )
}
/** Small tag after the name of a bot seat in a test session. */
export function BotTag({ view, id }: { view: GameView; id: string }) {
    if (!isBot(view, id)) return null
    return (
        <span className="ml-1.5 inline-block rounded-full border border-line px-1.5 align-middle text-[10px] font-medium tracking-wide text-muted uppercase">
            bot
        </span>
    )
}
