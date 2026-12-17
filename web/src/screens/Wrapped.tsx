import { ArrowLeft, ArrowRight, ChevronLeft, ChevronRight, Home, X } from 'lucide-react'
import { RiveScene } from '@/animation/RiveScene'
import { Bar, Rise } from '@/components/Stage'
import { NextBanner, Rematch } from '@/components/Turn'
import { Button } from '@/components/ui/button'
import { wrapped } from '@/game/rules'
import { player, standings, storyCount, type GameView, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

const awards = [
    'knowsYouBest',
    'youKnowBest',
    'soulmate',
    'contrarian',
    'predictable',
    'mysterious',
    'fastest',
    'champion',
] as const
function recap(v: GameView) {
    const { t, points } = locale(v.lang)
    const sorted = standings(v)
    const stats =
        v.recap ??
        wrapped(
            v.players.map((p) => p.id),
            v.history,
            v.me,
        )
    const titles = [
        t('Chi ti conosce meglio', 'Who knows you best'),
        t('Chi conosci meglio', 'Who you know best'),
        t('Anima gemella', 'Soulmate'),
        t('Bastian contrario', 'Against the grain'),
        t('Più prevedibile', 'Most predictable'),
        t('Più misterioso', 'Most mysterious'),
        t('Più veloce', 'Quickest mind'),
        t('Primo posto', 'Champion'),
    ]
    const badges = awards.map((key, kind) => {
        const award =
            key === 'champion'
                ? { id: sorted[0].id, value: v.scores[sorted[0].id]?.points ?? 0 }
                : stats[key]
        const value = award?.value ?? 0
        const correct = t('Scelte indovinate', 'Correct guesses')
        const rate = t('Previsioni esatte del gruppo', 'Group hit rate')
        const description = [
            correct,
            correct,
            t('Risposte uguali alle tue', 'Same answers as you'),
            t('Scelte in minoranza', 'Minority picks'),
            rate,
            rate,
            t('Tempo medio per indovinare', 'Average time per correct guess'),
            t('Punteggio finale', 'Final score'),
        ][kind]
        const liveDescription = [
            t('Ha indovinato più scelte tue', 'Guessed more of your picks than anyone'),
            t('La persona che leggi meglio', 'The person you read best'),
            t('Più risposte uguali alle tue', 'Most answers in common with you'),
            t('Più scelte fuori dal coro', 'Most against-the-grain picks'),
            t('Il libro aperto del gruppo', 'The group’s open book'),
            t('Il più difficile da decifrare', 'Hardest to read'),
            t('Il dito più rapido al reveal', 'Quickest on the draw'),
            t('Punteggio finale', 'Final score'),
        ][kind]
        const hideMetric = Boolean(v.live && kind !== 7)
        const display = hideMetric
            ? null
            : kind === 7
              ? points(value)
              : kind === 6
                ? (value / 1000).toLocaleString(v.lang, { maximumFractionDigits: 2 }) + ' s'
                : kind === 4 || kind === 5
                  ? value + '%'
                  : String(value)
        return {
            kind,
            title: titles[kind],
            description: hideMetric ? liveDescription : description,
            display,
            name: award ? player(v, award.id).name : null,
        }
    })
    return { badges, categories: stats.categories, place: sorted.findIndex((p) => p.id === v.me) + 1 }
}

function Categories({ view }: { view: GameView }) {
    const { t, category } = locale(view.lang)
    const { categories } = recap(view)
    return (
        <div className="w-full space-y-4 text-left">
            <h2>
                {t('Intesa per ', 'In sync by ')}
                <em>{t('categoria', 'category')}</em>
            </h2>
            <p className="text-sm text-muted">
                {t(
                    'Percentuale di previsioni esatte del gruppo',
                    'Percentage of correct guesses by the group',
                )}
            </p>
            {categories.length === 0 && <p>{t('Nessuna previsione ancora.', 'No guesses yet.')}</p>}
            {categories.map((c) => (
                <div key={c.category} className="space-y-2">
                    <div className="flex justify-between gap-3">
                        <span>{category(c.category)}</span>
                        <span className="font-medium">{c.percent}%</span>
                    </div>
                    <Bar percent={c.percent} />
                </div>
            ))}
        </div>
    )
}

export function Wrapped({ view, send }: ScreenProps) {
    const { t, points } = locale(view.lang)
    const { badges, place } = recap(view)
    const index = view.story
    const last = index === storyCount - 1
    const award = badges[index - 1]
    const next = last ? t('Premi di gruppo', 'Group awards') : t('Avanti', 'Next')
    return (
        <div className="relative flex grow flex-col">
            <div className="relative z-10">
                <NextBanner view={view} send={send} />
            </div>
            <div className="flex gap-1 py-3" aria-hidden>
                {Array.from({ length: storyCount }, (_, i) => (
                    <div
                        key={i}
                        className={cn(
                            'h-1 grow rounded-full',
                            i < index ? 'bg-paper' : i === index ? 'bg-gold' : 'bg-track',
                        )}
                    />
                ))}
            </div>
            <div className="caps mt-2 flex justify-between text-muted">
                <span>
                    {index > 3 ? t('Il gruppo', 'The group') : t('Il tuo Wrapped', 'Your Wrapped')}
                </span>
                <span>
                    {index + 1} / {storyCount}
                </span>
            </div>
            <div className="center-stage">
                {!last && (
                    <RiveScene
                        name="Badge"
                        kind={index === 0 ? 7 : award.kind}
                        className={index === 0 ? 'size-36' : 'size-[clamp(116px,25dvh,212px)]'}
                    />
                )}
                <Rise key={index} className="flex w-full flex-col items-center gap-5">
                    {index === 0 ? (
                        <>
                            <h1>
                                {player(view, view.me).name}
                                <br />
                                <em>{t('il tuo Wrapped', 'your Wrapped')}</em>
                            </h1>
                            <p className="text-[clamp(3rem,15vw,5.75rem)] leading-none font-medium tracking-tight">
                                {points(view.scores[view.me]?.points ?? 0)}
                            </p>
                            <p className="caps text-muted">
                                {t('Posizione', 'Rank')} {place} / {view.players.length}
                            </p>
                        </>
                    ) : last ? (
                        <Categories view={view} />
                    ) : (
                        <>
                            <h2>{award.title}</h2>
                            <h1 className="text-[clamp(3.5rem,18vw,5.75rem)]">
                                <em>{award.name ?? '—'}</em>
                            </h1>
                            {award.name ? (
                                <div className="space-y-2">
                                    {award.display && (
                                        <p className="text-4xl font-medium">{award.display}</p>
                                    )}
                                    <p className="text-muted">{award.description}</p>
                                </div>
                            ) : (
                                <p className="text-muted">
                                    {t(
                                        'Nessuna corrispondenza in questa partita.',
                                        'No match this game.',
                                    )}
                                </p>
                            )}
                        </>
                    )}
                </Rise>
            </div>
            <div className="absolute inset-0 flex">
                <button
                    className="w-1/3 disabled:cursor-default"
                    aria-label={t('Indietro', 'Back')}
                    disabled={!index}
                    onClick={() => send({ type: 'back' })}
                />
                <button className="grow" aria-label={next} onClick={() => send({ type: 'next' })} />
            </div>
            {view.me === view.host && view.canRematch && (
                <div className="relative z-10 pt-2">
                    <Rematch view={view} send={send} />
                </div>
            )}
            <div
                aria-hidden
                className="pointer-events-none relative flex items-center justify-between py-3 text-muted"
            >
                <ChevronLeft className={!index ? 'opacity-20' : ''} />
                <span className="flex items-center gap-2 text-gold">
                    {next}
                    {last ? <ArrowRight /> : <ChevronRight />}
                </span>
            </div>
        </div>
    )
}

export function Awards({ view, send }: ScreenProps) {
    const { badges } = recap(view)
    const { t } = locale(view.lang)
    return (
        <div className="space-y-6 py-3">
            <NextBanner view={view} send={send} />
            <div className="flex items-center gap-4">
                <Button
                    variant="secondary"
                    size="icon"
                    aria-label={t('Indietro', 'Back')}
                    onClick={() => send({ type: 'back' })}
                >
                    <ArrowLeft />
                </Button>
                <h1 className="text-4xl">
                    {t('Premi di ', 'Group ')}
                    <em>{t('gruppo', 'awards')}</em>
                </h1>
            </div>
            <div className="glass divide-y divide-line rounded-card px-4">
                {[badges[7], ...badges.slice(3, 7)].map((badge, i) => (
                    <Rise key={badge.kind} className="flex items-center gap-3 py-3" delay={i * 0.06}>
                        <RiveScene name="Badge" kind={badge.kind} className="size-14 shrink-0" />
                        <div className="grow">
                            <p className="text-sm text-muted">{badge.title}</p>
                            <h3>{badge.name ?? '—'}</h3>
                        </div>
                        {badge.name && badge.display && (
                            <span className="text-gold">{badge.display}</span>
                        )}
                    </Rise>
                ))}
            </div>
            <Categories view={view} />
            <div className="space-y-3">
                <Rematch view={view} send={send} />
                <Button size="lg" onClick={() => send({ type: view.canClose ? 'close' : 'home' })}>
                    {view.canClose ? <X /> : <Home />}
                    {view.canClose ? t('Chiudi', 'Close') : t('Torna alla home', 'Back home')}
                </Button>
            </div>
        </div>
    )
}
