import { useState, useEffect } from 'react'
import { motion, useReducedMotion } from 'motion/react'
import { ArrowDown, ArrowRight, ArrowUp, Check, Minus, Star, X } from 'lucide-react'
import { Avatar, Bar, BotTag, Rise, RoundHeader } from '@/components/Stage'
import { BonusCard } from '@/components/BonusCard'
import { bonusDeck } from '@/game/bonus'
import { HostWait, Rematch } from '@/components/Turn'
import { Button } from '@/components/ui/button'
import { RiveScene } from '@/animation/RiveScene'
import { findPlayer, standings, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

type Verdict = 'match' | 'close' | 'miss' | 'none'

const verdictStyle: Record<Verdict, { tone: string; row: string }> = {
    match: { tone: 'text-good', row: 'border-good/35 bg-good/8' },
    close: { tone: 'text-near', row: 'border-near/35 bg-near/8' },
    miss: { tone: 'text-bad', row: 'border-bad/30 bg-bad/6' },
    none: { tone: 'text-muted', row: 'border-line' },
}

function VerdictMark({ verdict, label }: { verdict: Verdict; label: string }) {
    const icon =
        verdict === 'match' ? (
            <Check size={16} aria-hidden />
        ) : verdict === 'close' ? (
            <span aria-hidden className="text-base leading-none">
                ≈
            </span>
        ) : verdict === 'miss' ? (
            <X size={16} aria-hidden />
        ) : (
            <Minus size={16} aria-hidden />
        )
    return (
        <span
            className={cn(
                'flex items-center gap-1 text-sm font-semibold whitespace-nowrap',
                verdictStyle[verdict].tone,
            )}
        >
            {icon}
            {label}
        </span>
    )
}

export function Reveal({ view }: ScreenProps) {
    const { t, points, choice } = locale(view.lang)
    const reduced = useReducedMotion()
    const { round, me, scores } = view
    const card = view.cards[view.index]
    const actual = round.answers[round.star]?.answer
    const star = actual ? findPlayer(view, round.star) : undefined
    const truth = choice(card, actual)
    const roster = view.players.filter((p) => view.joined.includes(p.id))
    const guessers = roster.filter((p) => p.id !== star?.id)
    const { outcome, delta, streak } = scores[me] ?? { outcome: null, delta: 0, streak: 0 }
    const correct = outcome === 'match' || (!!star && star.id === me && delta > 0)
    const labels: Record<Verdict, string> = {
        match: t('Giusto', 'Right'),
        close: t('Quasi', 'Close'),
        miss: t('Sbagliato', 'Wrong'),
        none: t('Non ha votato', 'No vote'),
    }
    const verdictOf = (id: string): Verdict => {
        if (!round.guesses[id]) return 'none'
        const o = scores[id]?.outcome
        return o === 'match' || o === 'close' ? o : 'miss'
    }
    const mine = star && star.id !== me && view.joined.includes(me) ? verdictOf(me) : undefined
    const headline =
        mine === 'match'
            ? t('Hai indovinato!', 'You got it!')
            : mine === 'close'
              ? t('Quasi!', 'So close!')
              : mine === 'miss'
                ? t('Non stavolta', 'Not this time')
                : mine === 'none'
                  ? t('Nessuna previsione inviata', 'No guess submitted')
                  : undefined

    // Everyone's answer about themselves, grouped by pick, most chosen first.
    const answered = roster.filter((p) => round.answers[p.id]?.answer)
    const order = card.options.map((o) => o.code)
    const groups = [...new Set(answered.map((p) => round.answers[p.id]!.answer))]
        .map((code) => ({
            code,
            names: answered.filter((p) => round.answers[p.id]!.answer === code).map((p) => p.name),
        }))
        .sort((a, b) => b.names.length - a.names.length || order.indexOf(a.code) - order.indexOf(b.code))

    return (
        <>
            <RoundHeader view={view} />
            <div className="my-auto space-y-5 py-5">
                {star ? (
                    <section
                        aria-labelledby="reveal-truth"
                        className="glass relative rounded-hero border-gold/35 px-5 pt-5 pb-6 text-center"
                    >
                        <RiveScene
                            name="RevealBurst"
                            correct={correct}
                            className="pointer-events-none absolute -top-5 right-0 size-24"
                        />
                        <div className="flex items-center justify-center gap-3">
                            <Avatar p={star} highlight className="size-11 text-2xl" />
                            <p className="caps text-left text-muted">
                                {t('La risposta di', 'The answer from')}
                                <span className="block text-base tracking-normal normal-case text-paper">
                                    {star.name}
                                    {star.id === me && ` (${t('tu', 'you')})`}
                                </span>
                            </p>
                        </div>
                        <Rise delay={0.2} className="mt-4 flex flex-col items-center gap-2">
                            <p className="text-sm text-muted">
                                {card.game === 'questo_quello'
                                    ? card.options.map((o) => o.label).join(t(' o ', ' or ')) + '?'
                                    : card.prompt}
                            </p>
                            {truth.emoji && (
                                <span aria-hidden className="text-6xl leading-none drop-shadow-xl">
                                    {truth.emoji}
                                </span>
                            )}
                            <h1
                                id="reveal-truth"
                                className="text-[clamp(2.1rem,10vw,3.25rem)] text-gold italic"
                            >
                                {truth.text}
                            </h1>
                        </Rise>
                        {(headline || streak > 1) && (
                            <Rise
                                delay={0.5}
                                className="mt-4 flex flex-wrap items-center justify-center gap-3"
                            >
                                {headline && <h3 className="text-2xl">{headline}</h3>}
                                {mine && mine !== 'none' && (
                                    <motion.span
                                        initial={reduced ? false : { y: 30, opacity: 0, scale: 0.7 }}
                                        animate={{ y: 0, opacity: 1, scale: 1 }}
                                        transition={{ type: 'spring', delay: 0.6, damping: 13 }}
                                        className="rounded-full bg-gold/15 px-3 py-1 font-semibold text-gold"
                                    >
                                        +{points(delta)}
                                    </motion.span>
                                )}
                                {streak > 1 && outcome === 'match' && (
                                    <span className="flex items-center gap-1 font-semibold text-gold">
                                        <RiveScene name="Streak" count={streak} className="size-8" />
                                        {streak} {t('di fila', 'in a row')}
                                    </span>
                                )}
                            </Rise>
                        )}
                    </section>
                ) : (
                    <section className="glass flex flex-col items-center gap-3 rounded-hero px-5 py-7 text-center">
                        <p className="caps text-muted">{t('Round chiuso', 'Round closed')}</p>
                        <h1 className="text-[clamp(2.1rem,10vw,3.25rem)] text-gold italic">
                            {answered.length
                                ? t('Round saltato', 'Round skipped')
                                : t('Nessuna risposta', 'No answers')}
                        </h1>
                        <p className="text-muted">
                            {t(
                                'Nessun protagonista in questo round: nessun punto assegnato.',
                                'No protagonist this round: no points awarded.',
                            )}
                        </p>
                    </section>
                )}

                {star && (
                    <Rise delay={0.55}>
                        <BonusCard
                            lang={view.lang}
                            cards={bonusDeck(
                                view.lang,
                                card.game,
                                view.index,
                                guessers.map((p) => verdictOf(p.id)),
                            )}
                        />
                    </Rise>
                )}

                {star && (
                    <Rise delay={0.7}>
                        <section aria-labelledby="reveal-guesses" className="space-y-2">
                            <h2 id="reveal-guesses" className="caps font-sans text-muted">
                                {t('Chi ha indovinato', 'Who got it')}
                            </h2>
                            <ul className="space-y-2">
                                <li className="flex items-center gap-3 rounded-inner border border-gold/30 bg-gold/8 px-3 py-2.5">
                                    <Avatar p={star} highlight className="size-9 text-lg" />
                                    <div className="min-w-0 grow">
                                        <p className="font-semibold">
                                            {star.name}
                                            {star.id === me && (
                                                <span className="font-normal text-muted">
                                                    {' '}
                                                    ({t('tu', 'you')})
                                                </span>
                                            )}
                                        </p>
                                        <p className="text-sm text-muted">
                                            {t('Protagonista', 'In the spotlight')}
                                        </p>
                                    </div>
                                    <span className="flex items-center gap-1 font-semibold whitespace-nowrap text-gold">
                                        <Star size={15} aria-hidden />+
                                        {points(scores[star.id]?.delta ?? 0)}
                                    </span>
                                </li>
                                {guessers.map((p) => {
                                    const verdict = verdictOf(p.id)
                                    const pick = choice(card, round.guesses[p.id]?.answer)
                                    return (
                                        <li
                                            key={p.id}
                                            data-verdict={verdict}
                                            className={cn(
                                                'flex items-center gap-3 rounded-inner border px-3 py-2.5',
                                                verdictStyle[verdict].row,
                                                p.id === me && 'ring-1 ring-paper/25',
                                            )}
                                        >
                                            <Avatar p={p} className="size-9 text-lg" />
                                            <div className="min-w-0 grow">
                                                <p className="font-semibold">
                                                    {p.name}
                                                    <BotTag view={view} id={p.id} />
                                                    {p.id === me && (
                                                        <span className="font-normal text-muted">
                                                            {' '}
                                                            ({t('tu', 'you')})
                                                        </span>
                                                    )}
                                                </p>
                                                <p className="text-sm text-muted">
                                                    {verdict === 'none' ? (
                                                        t('Nessun voto', 'Didn’t vote')
                                                    ) : (
                                                        <>
                                                            {t('Ha votato ', 'Voted ')}
                                                            <span className="text-paper">
                                                                {pick.emoji && (
                                                                    <span aria-hidden>
                                                                        {pick.emoji}{' '}
                                                                    </span>
                                                                )}
                                                                {pick.text}
                                                            </span>
                                                        </>
                                                    )}
                                                </p>
                                            </div>
                                            <div className="flex shrink-0 flex-col items-end gap-0.5">
                                                <VerdictMark verdict={verdict} label={labels[verdict]} />
                                                <span
                                                    className={cn(
                                                        'text-sm font-medium',
                                                        (scores[p.id]?.delta ?? 0) > 0
                                                            ? 'text-paper'
                                                            : 'text-muted',
                                                    )}
                                                >
                                                    +{points(scores[p.id]?.delta ?? 0)}
                                                </span>
                                            </div>
                                        </li>
                                    )
                                })}
                            </ul>
                        </section>
                    </Rise>
                )}

                <Rise delay={0.9}>
                    <section aria-labelledby="reveal-group" className="glass space-y-4 rounded-card p-5">
                        <div>
                            <h2 id="reveal-group" className="caps font-sans text-muted">
                                {t('Le risposte di tutti', 'Everyone’s answers')}
                            </h2>
                            <p className="text-sm text-muted">
                                {t(
                                    'Cosa ha scelto ognuno per sé',
                                    'What each person picked for themselves',
                                )}
                            </p>
                        </div>
                        {groups.length === 0 ? (
                            <p className="text-sm text-muted">
                                {t(
                                    'Nessuno ha inviato una risposta in questo round.',
                                    'No one submitted an answer this round.',
                                )}
                            </p>
                        ) : (
                            groups.map(({ code, names }) => {
                                const percent = Math.round((names.length * 100) / answered.length)
                                const pick = choice(card, code)
                                const hit = code === actual
                                return (
                                    <div key={code} className="space-y-2">
                                        <div className="flex items-start justify-between gap-3">
                                            <p className={cn('font-medium', hit && 'text-gold')}>
                                                {pick.emoji && <span aria-hidden>{pick.emoji} </span>}
                                                {pick.text}
                                                {hit && star && (
                                                    <span className="ml-2 inline-flex items-center gap-1 text-xs font-semibold">
                                                        <Star size={12} aria-hidden />
                                                        {star.name}
                                                    </span>
                                                )}
                                            </p>
                                            <span className="shrink-0 text-sm text-muted">
                                                {percent}%
                                            </span>
                                        </div>
                                        <Bar percent={percent} accent={hit} />
                                        <p className="text-sm text-muted">{names.join(', ')}</p>
                                    </div>
                                )
                            })
                        )}
                    </section>
                </Rise>
            </div>
            <HostWait view={view} />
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
            <RoundHeader view={view} />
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
                                    <BotTag view={view} id={p.id} />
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
            <HostWait view={view} />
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
            <div className="space-y-3">
                <Button size="lg" disabled={!first} onClick={() => send({ type: 'next' })}>
                    {t('Il tuo Wrapped', 'Your Wrapped')}
                    <ArrowRight />
                </Button>
                <Rematch view={view} send={send} />
            </div>
        </>
    )
}
