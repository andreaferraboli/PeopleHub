import { motion, useReducedMotion } from 'motion/react'
import { Check, Sparkle } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from '@/lib/utils'
import type { GameView, Player } from '@/game/view'
import { locale } from '@/lib/locale'
import { RiveScene } from '@/animation/RiveScene'

export function Rise({
    children,
    className,
    delay = 0,
}: {
    children: ReactNode
    className?: string
    delay?: number
}) {
    const reduced = useReducedMotion()
    return (
        <motion.div
            className={className}
            initial={reduced ? false : { y: 16, opacity: 0 }}
            animate={{ y: 0, opacity: 1 }}
            transition={{ duration: 0.55, delay, ease: [0.2, 0.8, 0.2, 1] }}
        >
            {children}
        </motion.div>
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
export function RoundHeader({ view, timer = true }: { view: GameView; timer?: boolean }) {
    const { t, game } = locale(view.lang)
    const { limitMs } = view.round
    const remain = Math.max(0, limitMs - view.elapsed)
    const seconds = Math.ceil(remain / 1000)
    return (
        <header className="flex items-center justify-between gap-4 py-2">
            <div className="grow">
                <div className="flex items-center justify-between gap-2">
                    <h3>{game(view.round.game)}</h3>
                    <span className="whitespace-nowrap text-sm text-muted">
                        {view.index + 1} / {view.cards.length}
                    </span>
                </div>
                <div className="mt-2 flex gap-1">
                    {view.cards.map((c, i) => (
                        <span
                            key={c.id}
                            className={cn(
                                'h-1 grow rounded-full',
                                i <= view.index ? 'bg-gold' : 'bg-track',
                            )}
                        />
                    ))}
                </div>
            </div>
            {timer && (
                <div
                    role="timer"
                    aria-label={seconds + ' ' + t('secondi', 'seconds')}
                    className={cn(
                        'relative grid size-14 shrink-0 place-items-center text-xl font-medium',
                        seconds <= 4 && 'text-gold',
                    )}
                >
                    <RiveScene
                        name="TimerRing"
                        progress={remain / limitMs}
                        urgent={seconds <= 4}
                        className="absolute inset-0"
                    />
                    {seconds}
                </div>
            )}
        </header>
    )
}
export function Bar({ percent, accent = true }: { percent: number; accent?: boolean }) {
    const reduced = useReducedMotion()
    return (
        <div className="h-2 overflow-hidden rounded-full bg-track">
            <motion.div
                className={cn('h-full rounded-full', accent ? 'bg-gold' : 'bg-muted')}
                initial={reduced ? false : { width: 0 }}
                animate={{ width: percent + '%' }}
                transition={{ duration: 0.9, ease: [0.2, 0.8, 0.2, 1] }}
            />
        </div>
    )
}
