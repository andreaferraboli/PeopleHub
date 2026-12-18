import { useEffect, useRef, type KeyboardEvent } from 'react'
import { ArrowRight, Check, Hourglass, RotateCcw, Sparkles } from 'lucide-react'
import { Avatar, BotTag } from './Stage'
import { Button } from './ui/button'
import type { Language } from '@/game/decks'
import { findPlayer, voters, type GameView, type ScreenProps } from '@/game/view'
import { hostName, votedSet } from './turn-state'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

/** Who has voted and who is still missing. Only the fact of voting, never the value. */
export function VoteRoster({ view }: { view: GameView }) {
    const { t } = locale(view.lang)
    const ids = voters(view)
    const done = votedSet(view)
    const count = ids.filter((id) => done.has(id)).length
    const guess = view.phase === 'guess'
    if (!ids.length) return null
    return (
        <section aria-label={t('Chi ha votato', 'Who has voted')} className="w-full space-y-3">
            <p role="status" className="text-sm text-muted">
                {count === ids.length
                    ? t('Hanno votato tutti', 'Everyone has voted')
                    : t(
                          `Hanno votato ${count} su ${ids.length}`,
                          `${count} of ${ids.length} have voted`,
                      )}
            </p>
            <ul className="flex flex-wrap justify-center gap-2">
                {ids.map((id) => {
                    const p = findPlayer(view, id)
                    if (!p) return null
                    const ok = done.has(id)
                    return (
                        <li
                            key={id}
                            data-voted={ok}
                            className={cn(
                                'flex min-h-9 items-center gap-2 rounded-full border py-1 pr-3 pl-1 text-sm',
                                ok ? 'border-gold/40 bg-gold/10 text-paper' : 'border-line text-muted',
                            )}
                        >
                            <Avatar p={p} className={cn('size-7 text-base', !ok && 'opacity-50')} />
                            <span>
                                {p.name}
                                <BotTag view={view} id={id} />
                                {id === view.me && (
                                    <span className="text-muted"> ({t('tu', 'you')})</span>
                                )}
                            </span>
                            {ok ? (
                                <>
                                    <Check size={16} className="text-gold" aria-hidden />
                                    <span className="sr-only">
                                        {guess ? t('ha votato', 'voted') : t('ha risposto', 'answered')}
                                    </span>
                                </>
                            ) : (
                                <span className="flex items-center gap-1 text-xs">
                                    <Hourglass size={13} aria-hidden />
                                    {t('in attesa', 'waiting')}
                                </span>
                            )}
                        </li>
                    )
                })}
            </ul>
        </section>
    )
}

/** Accessible confirmation before the host forces Next while someone has not voted yet. */
export function ConfirmNext({
    lang,
    names,
    onCancel,
    onConfirm,
}: {
    lang: Language
    names: string[]
    onCancel: () => void
    onConfirm: () => void
}) {
    const { t } = locale(lang)
    const cancel = useRef<HTMLButtonElement>(null)
    const confirm = useRef<HTMLButtonElement>(null)
    useEffect(() => cancel.current?.focus(), [])
    useEffect(() => {
        const onKey = (e: globalThis.KeyboardEvent) => {
            if (e.key === 'Escape') onCancel()
        }
        window.addEventListener('keydown', onKey)
        return () => window.removeEventListener('keydown', onKey)
    }, [onCancel])
    // Keep Tab inside the two buttons while the sheet is open.
    const trap = (e: KeyboardEvent) => {
        if (e.key !== 'Tab') return
        const target = document.activeElement === cancel.current ? confirm : cancel
        e.preventDefault()
        target.current?.focus()
    }
    const list = names.join(', ')
    return (
        <div
            className="fixed inset-0 z-40 flex items-end justify-center bg-ink/70 p-3 backdrop-blur-sm"
            onClick={onCancel}
        >
            <div
                role="alertdialog"
                aria-modal="true"
                aria-labelledby="confirm-next-title"
                aria-describedby="confirm-next-body"
                onKeyDown={trap}
                onClick={(e) => e.stopPropagation()}
                className="rise w-full max-w-lg space-y-4 rounded-card border border-line bg-surface p-5 pb-[max(20px,env(safe-area-inset-bottom))] shadow-card"
            >
                <h2 id="confirm-next-title" className="text-[1.75rem]">
                    {t('Mancano ancora dei voti', 'Some votes are missing')}
                </h2>
                <p id="confirm-next-body" className="text-muted">
                    {t(
                        `Mancano: ${list}. Vai avanti lo stesso?`,
                        `Still missing: ${list}. Continue anyway?`,
                    )}
                </p>
                <div className="grid grid-cols-2 gap-3">
                    <Button ref={cancel} variant="secondary" onClick={onCancel}>
                        {t('Annulla', 'Cancel')}
                    </Button>
                    <Button ref={confirm} onClick={onConfirm}>
                        {t('Vai avanti', 'Continue')}
                        <ArrowRight />
                    </Button>
                </div>
            </div>
        </div>
    )
}

/** Guests in reveal and leaderboard: only the host moves on. */
export function HostWait({ view }: { view: GameView }) {
    const { t } = locale(view.lang)
    if (view.me === view.host) return null
    const name = hostName(view)
    return (
        <p
            role="status"
            className="glass director flex min-h-14 items-center justify-center gap-2 rounded-full px-5 text-center text-sm text-muted"
        >
            <Hourglass size={16} aria-hidden className="shrink-0 text-gold" />
            {name
                ? t(`Aspetta che ${name} vada avanti`, `Waiting for ${name} to continue`)
                : t('Aspetta che la regia vada avanti', 'Waiting for the host to continue')}
        </p>
    )
}

/** End of game: rematch button for the host, auto-join note for live guests. */
export function Rematch({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    if (view.me === view.host) {
        if (!view.canRematch) return null
        return (
            <Button size="lg" variant="secondary" onClick={() => send({ type: 'rematch' })}>
                <RotateCcw />
                {t('Gioca ancora con questo gruppo', 'Play again with this group')}
            </Button>
        )
    }
    if (!view.live || view.next) return null
    const name = hostName(view)
    return (
        <p className="text-center text-sm text-muted">
            {name
                ? t(
                      `Se ${name} avvia un’altra partita entri in automatico`,
                      `If ${name} starts another game you’ll join automatically`,
                  )
                : t(
                      'Se parte un’altra partita entri in automatico',
                      'If another game starts you’ll join automatically',
                  )}
        </p>
    )
}

/** Guests watching the stories when the rematch is ready: join without interrupting them. */
export function NextBanner({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    if (view.me === view.host || !view.next || !['wrapped', 'awards'].includes(view.phase)) return null
    return (
        <div className="sticky top-[max(8px,env(safe-area-inset-top))] z-30 mb-2">
            <button
                type="button"
                onClick={() => send({ type: 'join' })}
                className="mark flex w-full items-center justify-center gap-2 rounded-full px-5 text-[15px] font-semibold text-ink"
            >
                <Sparkles size={18} aria-hidden />
                {t('Nuova partita pronta · Entra', 'New game ready · Join')}
                <ArrowRight size={18} aria-hidden />
            </button>
        </div>
    )
}
