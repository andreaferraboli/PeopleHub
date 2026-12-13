import { useState, useEffect } from 'react'
import { motion, useReducedMotion } from 'motion/react'
import { ArrowDown, ArrowRight, ArrowUp, Check, Minus } from 'lucide-react'
import { Avatar, AvatarStack, Bar, Rise, RoundHeader } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import { RiveScene } from '@/animation/RiveScene'
import { answerText } from '@/game/decks'
import { findPlayer, standings, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

export function Reveal({ view }: ScreenProps) {
    const { t, points } = locale(view.lang)
    const reduced = useReducedMotion()
    const { round, me, scores } = view
    const card = view.cards[view.index]
    const star = findPlayer(view, round.star)
    const actual = star ? round.answers[star.id]?.answer : undefined
    const winners = view.players.filter((p) => scores[p.id]?.outcome === 'match')
    const { outcome, delta, streak } = scores[me] ?? { outcome: null, delta: 0, streak: 0 }
    const correct = outcome === 'match' || (!!star && star.id === me && delta > 0)
    const votes = Object.values(round.answers).flatMap((v) => (v ? [v.answer] : []))
    const options = card.game === 'priorita' ? [...new Set(votes)] : card.options.map((o) => o.code)
    const verdict = !star
        ? t('Nessun protagonista in questo round', 'No protagonist this round')
        : star.id === me
          ? t('La tua scelta', 'Your choice')
          : outcome === 'match'
            ? t('Hai indovinato!', 'You got it!')
            : outcome === 'close'
              ? t('Quasi!', 'So close!')
              : t('Non stavolta', 'Not this time')
    return (
        <>
            <RoundHeader view={view} timer={false} />
            <div className="my-auto space-y-6 py-6">
                {star ? (
                    <div className="flex flex-col items-center gap-3 text-center">
                        <div className="relative">
                            <Avatar p={star} highlight className="size-16 text-3xl" />
                            <RiveScene
                                name="RevealBurst"
                                correct={correct}
                                className="absolute -top-6 -right-14 size-24"
                            />
                        </div>
                        <p className="caps text-muted">
                            {star.name} · {t('La risposta', 'The answer')}
                        </p>
                        <Rise delay={0.25}>
                            <h1
                                className={cn(
                                    'text-gold italic',
                                    card.game === 'priorita' && 'text-4xl',
                                )}
                            >
                                {answerText(card, actual)}
                            </h1>
                        </Rise>
                        <Rise delay={0.6} className="flex flex-wrap items-center justify-center gap-3">
                            <h3>{verdict}</h3>
                            <motion.span
                                initial={reduced ? false : { y: 50, opacity: 0, scale: 0.7 }}
                                animate={{ y: 0, opacity: 1, scale: 1 }}
                                transition={{ type: 'spring', delay: 0.7, damping: 13 }}
                                className="rounded-full bg-gold/15 px-3 py-1 text-lg font-semibold text-gold"
                            >
                                +{points(delta)}
                            </motion.span>
                            {streak > 1 && (
                                <span className="flex items-center gap-1 font-semibold text-gold">
                                    <RiveScene name="Streak" count={streak} className="size-8" />
                                    {streak} {t('di fila', 'in a row')}
                                </span>
                            )}
                        </Rise>
                        {star.id !== me && !correct && (
                            <p className="text-sm text-muted">
                                {round.guesses[me]
                                    ? `${t('Avevi scelto', 'Your guess')} · ${answerText(card, round.guesses[me]?.answer)}`
                                    : t('Nessuna previsione inviata', 'No guess submitted')}
                            </p>
                        )}
                    </div>
                ) : (
                    <div className="flex flex-col items-center gap-3 text-center">
                        <p className="caps text-muted">{t('Round chiuso', 'Round closed')}</p>
                        <h1 className="text-gold italic">
                            {votes.length
                                ? t('Round saltato', 'Round skipped')
                                : t('Nessuna risposta', 'No answers')}
                        </h1>
                        <p className="text-muted">{verdict}</p>
                    </div>
                )}
                <Rise delay={0.8} className="glass space-y-4 rounded-card p-5">
                    <p className="caps text-muted">{t('Le scelte del gruppo', 'Group picks')}</p>
                    {votes.length === 0 ? (
                        <p className="text-sm text-muted">
                            {t(
                                'Nessuno ha inviato una risposta in questo round.',
                                'No one submitted an answer this round.',
                            )}
                        </p>
                    ) : (
                        options.map((code) => {
                            const percent = Math.round(
                                (votes.filter((v) => v === code).length * 100) / votes.length,
                            )
                            return (
                                <div key={code} className="space-y-2">
                                    <div
                                        className={cn(
                                            'flex items-center justify-between gap-3 font-medium',
                                            actual === code && 'text-gold',
                                        )}
                                    >
                                        <span>
                                            {answerText(card, code)}{' '}
                                            {actual === code && <Check size={16} className="inline" />}
                                        </span>
                                        <span>{percent}%</span>
                                    </div>
                                    <Bar percent={percent} accent={actual === code} />
                                </div>
                            )
                        })
                    )}
                </Rise>
                {star && (
                    <Rise delay={1} className="flex items-center gap-4">
                        <AvatarStack players={winners} />
                        <div>
                            <p className="caps mb-1 text-muted">
                                {t('Risposte esatte', 'Correct guesses')}
                            </p>
                            {winners.map((p) => p.name).join(', ') ||
                                t('Nessuno ha indovinato', 'No one guessed it')}
                        </div>
                    </Rise>
                )}
            </div>
        </>
    )
}

function useStageDelay(ms: number) {
    const reduced = useReducedMotion()
    const [done, setDone] = useState(false)
    useEffect(() => {
        const timer = setTimeout(() => setDone(true), ms)
        return () => clearTimeout(timer)
    }, [ms])
    return reduced || done
}

export function Ranking({ view }: ScreenProps) {
    const { t, points } = locale(view.lang)
    const reordered = useStageDelay(650)
    const before = standings(view, true)
    const after = standings(view)
    return (
        <>
            <RoundHeader view={view} timer={false} />
            <div className="my-auto space-y-6 py-6">
                <h1>
                    {t('La ', 'Live ')}
                    <em>{t('classifica', 'ranking')}</em>
                </h1>
                <ol className="space-y-3">
                    {(reordered ? after : before).map((p, i) => {
                        const delta = before.indexOf(p) - i
                        const Icon = delta > 0 ? ArrowUp : delta < 0 ? ArrowDown : Minus
                        return (
                            <motion.li
                                layout="position"
                                transition={{ type: 'spring', stiffness: 150, damping: 19 }}
                                key={p.id}
                                className={cn(
                                    'glass flex items-center gap-3 rounded-inner px-3 py-3',
                                    p.id === view.me && 'border-gold/45 bg-gold/10',
                                )}
                            >
                                <span className="w-5 text-center text-lg text-muted">{i + 1}</span>
                                <Avatar p={p} className="size-10" />
                                <span className="grow font-semibold">
                                    {p.name}
                                    {p.id === view.me && (
                                        <span className="block text-xs text-gold">{t('Tu', 'You')}</span>
                                    )}
                                </span>
                                <span
                                    className={cn(
                                        'flex items-center text-xs text-muted',
                                        delta > 0 && 'text-gold',
                                    )}
                                >
                                    <Icon size={16} />
                                    {Math.abs(delta) || ''}
                                </span>
                                <span className="text-right font-medium">
                                    {points(
                                        (reordered ? view.scores : view.previous)[p.id]?.points ?? 0,
                                    )}
                                    {reordered && (
                                        <span className="block text-xs text-gold">
                                            +{view.scores[p.id]?.delta ?? 0}
                                        </span>
                                    )}
                                </span>
                            </motion.li>
                        )
                    })}
                </ol>
            </div>
        </>
    )
}

export function Podium({ view, send }: ScreenProps) {
    const { t, points } = locale(view.lang)
    const second = useStageDelay(view.players.length > 2 ? 800 : 0)
    const first = useStageDelay(view.players.length > 2 ? 1600 : 800)
    const sorted = standings(view)
    return (
        <>
            {first && <RiveScene name="Confetti" className="overlay z-10" />}
            <div className="center-stage">
                <p className="caps text-muted">{t('Fine partita', 'Game over')}</p>
                <h1>
                    {t('Il ', 'The ')}
                    <em>{t('podio', 'podium')}</em>
                </h1>
                <div
                    className="mt-4 flex min-h-80 w-full items-end justify-center gap-1"
                    aria-live="polite"
                >
                    {[2, 1, 3].map((place) => {
                        const p = sorted[place - 1]
                        if (!p) return null
                        const shown = place === 1 ? first : place === 2 ? second : true
                        return (
                            <div key={place} className="min-w-0 flex-1">
                                {shown && (
                                    <Rise className="podium-entry flex flex-col items-center">
                                        {place === 1 && (
                                            <RiveScene name="Crown" className="-mb-1 size-16" />
                                        )}
                                        <Avatar
                                            p={p}
                                            className={cn('size-14', place === 1 && 'size-18 text-4xl')}
                                            highlight={place === 1}
                                        />
                                        <span className="sr-only">#{place}</span>
                                        <h3 className="mt-2 text-[clamp(1.25rem,6vw,1.8rem)]">
                                            {p.name}
                                        </h3>
                                        <span className="mt-1 text-sm text-muted">
                                            {points(view.scores[p.id]?.points ?? 0)}
                                        </span>
                                        <RiveScene
                                            name="Podium"
                                            place={place}
                                            className="aspect-square w-full"
                                        />
                                        <div
                                            className={cn(
                                                'w-[93%] bg-linear-to-b from-track to-transparent',
                                                place === 1
                                                    ? 'h-20 from-gold/20'
                                                    : place === 2
                                                      ? 'h-10'
                                                      : 'h-2',
                                            )}
                                        />
                                    </Rise>
                                )}
                            </div>
                        )
                    })}
                </div>
            </div>
            <Button size="lg" disabled={!first} onClick={() => send({ type: 'next' })}>
                {t('Il tuo Wrapped', 'Your Wrapped')}
                <ArrowRight />
            </Button>
        </>
    )
}
