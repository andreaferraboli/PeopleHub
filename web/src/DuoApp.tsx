import { useEffect, useRef, useState } from 'react'
import { MotionConfig } from 'motion/react'
import { ArrowLeft, ArrowRight, Eye, RotateCcw, Sparkle, Star } from 'lucide-react'
import { RiveScene } from './animation/RiveScene'
import { BonusCard } from './components/BonusCard'
import { CardFan } from './components/CardFan'
import { Brand, Rise } from './components/Stage'
import { Button } from './components/ui/button'
import { bonusDeck } from './game/bonus'
import type { Language } from './game/decks'
import { duoChoice, duoHand, duoTurn, startDuo, type Duo } from './game/duo'
import { locale } from './lib/locale'
import { Choice } from './screens/Play'

function Finale({ state }: { state: Duo }) {
    const { t, game } = locale(state.lang)
    const hits = state.results.filter((r) => r === 'match').length
    return (
        <Rise className="w-full space-y-4">
            {hits > 0 && <RiveScene name="Confetti" className="overlay" />}
            <RiveScene
                name="Badge"
                kind={hits === state.cards.length ? 7 : 0}
                className="mx-auto size-28"
            />
            <h1>
                {t('Intesa', 'In sync')}{' '}
                <em>
                    {hits}/{state.cards.length}
                </em>
            </h1>
            <p className="text-muted">{t('Previsioni esatte insieme', 'Correct guesses together')}</p>
            <ol className="glass divide-y divide-line rounded-card px-5">
                {state.results.map((result, i) => (
                    <li
                        key={state.cards[i].game}
                        className="flex items-center justify-between gap-3 py-3 text-left"
                    >
                        <span>{game(state.cards[i].game)}</span>
                        <span className="flex items-center gap-2 text-gold">
                            {result === 'match' ? (
                                <>
                                    <Star aria-hidden size={16} fill="currentColor" />
                                    {t('Centro', 'Match')}
                                </>
                            ) : result === 'close' ? (
                                t('Quasi', 'Close')
                            ) : (
                                <span className="text-muted">{t('Sorpresa', 'Surprise')}</span>
                            )}
                        </span>
                    </li>
                ))}
            </ol>
        </Rise>
    )
}

function Turn({
    state: s,
    update,
}: {
    state: Duo
    update: React.Dispatch<React.SetStateAction<Duo | null>>
}) {
    const { step, names, index, lang, cards, results } = s
    const { t, choice, game } = locale(lang)
    const card = cards[index]
    const first = names[index % 2]
    const second = names[1 - (index % 2)]
    const outcome = results[index]
    const next = () => update((current) => (current === s ? duoTurn(s, { type: 'next' }) : current))
    if (step === 'answer' || step === 'guess')
        return (
            <>
                <p className="caps mt-4 text-gold">
                    {step === 'answer' ? t('Sceglie', 'Choosing') : t('Indovina', 'Guessing')} ·{' '}
                    {step === 'answer' ? first : second}
                </p>
                <Choice
                    view={duoChoice(s)}
                    send={(action) =>
                        update((current) => (current === s ? duoTurn(s, action) : current))
                    }
                />
            </>
        )
    if (step === 'pass')
        return (
            <div className="center-stage">
                <CardFan />
                <Rise className="space-y-4">
                    <h1>
                        {t('Passa a ', 'Pass to ')}
                        <em>{second}</em>
                    </h1>
                    <p className="text-base text-muted">
                        {t(
                            'Scelta nascosta. Ora tocca a te indovinare.',
                            'Pick hidden. Now it’s your turn to guess.',
                        )}
                    </p>
                </Rise>
                <Button size="lg" onClick={next}>
                    <Eye aria-hidden />
                    {t('Sono ', 'I’m ')}
                    {second}
                </Button>
            </div>
        )
    return (
        <div className="my-auto space-y-5 py-5">
            <Rise className="space-y-3 text-center">
                <p className="caps text-muted">
                    {game(card.game)} · {index + 1} / {cards.length}
                </p>
                <RiveScene
                    name="Badge"
                    kind={outcome === 'match' ? 2 : outcome === 'close' ? 3 : 4}
                    className="mx-auto size-24"
                />
                <h1>
                    <em>
                        {outcome === 'match'
                            ? t('Che intesa!', 'In sync!')
                            : outcome === 'close'
                              ? t('Quasi!', 'So close!')
                              : t('Che sorpresa!', 'A surprise!')}
                    </em>
                </h1>
                <p className="text-base">
                    {card.game === 'questo_quello'
                        ? card.options.map((o) => o.label).join(' / ')
                        : card.prompt}
                </p>
            </Rise>
            <div className="glass divide-y divide-line rounded-card px-5">
                {[s.answer, s.guess].map((code, i) => {
                    const pick = choice(card, code)
                    return (
                        <div key={i} className="space-y-1 py-4">
                            <p className="text-sm text-muted">
                                {i
                                    ? t('Previsione di ', 'Guess by ') + second
                                    : t('Scelta di ', 'Pick by ') + first}
                            </p>
                            <h3>
                                {pick.emoji} {pick.text}
                            </h3>
                        </div>
                    )
                })}
            </div>
            <BonusCard duo lang={lang} cards={bonusDeck(lang, card.game, index, [outcome])} />
            <Button size="lg" onClick={next}>
                {index + 1 === cards.length
                    ? t('La nostra intesa', 'See our score')
                    : t('Ora sceglie ', 'Next up, ') + second}
                <ArrowRight aria-hidden />
            </Button>
        </div>
    )
}

export default function DuoApp({ lang }: { lang: Language }) {
    const { t } = locale(lang)
    const [state, setState] = useState<Duo | null>(null)
    const [busy, setBusy] = useState(false)
    const [error, setError] = useState(false)
    const title = t('Sfida lampo', 'Quick match')
    const stage = useRef<HTMLDivElement>(null)
    const page = state && state.step + state.index
    useEffect(() => {
        document.documentElement.lang = lang
        document.title = 'PeopleHub · ' + title
        window.scrollTo(0, 0)
        if (page) stage.current?.focus({ preventScroll: true })
    }, [lang, title, page])

    async function play(names: Duo['names']) {
        if (busy) return
        setBusy(true)
        setError(false)
        try {
            setState(startDuo(lang, names, await duoHand(lang, state?.cards)))
        } catch {
            setError(true)
        } finally {
            setBusy(false)
        }
    }

    return (
        <MotionConfig reducedMotion="user">
            <main className="stage">
                <header className="flex items-center justify-between">
                    <Button asChild variant="ghost" size="icon">
                        <a href="/" aria-label={t('Torna alla home', 'Back home')}>
                            <ArrowLeft />
                        </a>
                    </Button>
                    <Brand />
                </header>
                <div key={page} className="flex flex-1 flex-col outline-none" ref={stage} tabIndex={-1}>
                    {!state ? (
                        <div className="center-stage">
                            <CardFan />
                            <Rise className="space-y-3">
                                <h1>
                                    {t('Sfida ', 'Quick ')}
                                    <em>{t('lampo', 'match')}</em>
                                </h1>
                                <p className="mx-auto max-w-80 text-base text-muted">
                                    {t(
                                        'Cinque giochi, un telefono. Scegli in segreto e passa il telefono a chi deve indovinare. A ogni carta vi scambiate i ruoli.',
                                        'Five games, one phone. Make a secret pick and pass the phone for a guess. Swap roles after each card.',
                                    )}
                                </p>
                            </Rise>
                            <form
                                className="grid w-full gap-4"
                                onSubmit={(e) => {
                                    e.preventDefault()
                                    const form = new FormData(e.currentTarget)
                                    const name = (i: number) =>
                                        String(form.get(String(i))).trim() ||
                                        t('Giocatore ', 'Player ') + i
                                    void play([name(1), name(2)])
                                }}
                            >
                                <div className="grid grid-cols-2 gap-3">
                                    {[1, 2].map((i) => (
                                        <label key={i} className="grid min-w-0 gap-2 text-left text-sm">
                                            <span className="px-2 text-muted">
                                                {i === 1
                                                    ? t('Sceglie per primo', 'Picks first')
                                                    : t('Indovina per primo', 'Guesses first')}
                                            </span>
                                            <input
                                                className="glass min-h-14 min-w-0 rounded-inner px-4 text-base"
                                                name={String(i)}
                                                placeholder={t('Giocatore ', 'Player ') + i}
                                                autoComplete="off"
                                                maxLength={24}
                                            />
                                        </label>
                                    ))}
                                </div>
                                <Button size="lg" disabled={busy}>
                                    <Sparkle aria-hidden />
                                    {t('Pesca cinque carte', 'Draw five cards')}
                                </Button>
                                <p className="text-sm text-muted">
                                    {t(
                                        'Nomi facoltativi. La partita resta su questo dispositivo.',
                                        'Names are optional. The game stays on this device.',
                                    )}
                                </p>
                            </form>
                        </div>
                    ) : state.step === 'end' ? (
                        <div className="center-stage">
                            <Finale state={state} />
                            <Button
                                size="lg"
                                disabled={busy}
                                onClick={() => play([state.names[1], state.names[0]])}
                            >
                                <RotateCcw aria-hidden />
                                {t('Rivincita con nuove carte', 'Rematch with new cards')}
                            </Button>
                        </div>
                    ) : (
                        <Turn state={state} update={setState} />
                    )}
                    {error && (
                        <p role="alert" className="text-center text-gold">
                            {t('Carte non disponibili. Riprova.', 'Cards unavailable. Try again.')}
                        </p>
                    )}
                </div>
            </main>
        </MotionConfig>
    )
}
