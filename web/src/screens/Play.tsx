import { motion, useMotionValue, useReducedMotion, useTransform } from 'motion/react'
import {
    ArrowLeft,
    ArrowRight,
    ArrowUp,
    Check,
    Equal,
    Heart,
    HelpCircle,
    Minus,
    Plus,
    X,
} from 'lucide-react'
import { RiveScene } from '@/animation/RiveScene'
import { Avatar, Rise, RoundHeader } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import { answerText, type Card } from '@/game/decks'
import { findPlayer, player, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

type ChoiceProps = { card: Card; choose: (code: string) => void; disabled?: boolean }

function Either({ card, choose, disabled }: ChoiceProps) {
    return (
        <div className="relative grid w-full grid-cols-2 gap-3">
            {card.options.map(({ code, label, emoji }, i) => (
                <Rise delay={i * 0.08} key={code}>
                    <Button
                        className="relative h-full min-h-[clamp(180px,30dvh,285px)] w-full flex-col gap-5 rounded-hero p-4 hover:border-gold/60"
                        variant="secondary"
                        disabled={disabled}
                        onClick={() => choose(code)}
                    >
                        <span className="absolute top-4 left-5 text-xs text-muted">
                            {code.toUpperCase()}
                        </span>
                        <span className="mt-4 text-6xl leading-none drop-shadow-xl" aria-hidden>
                            {emoji}
                        </span>
                        <span className="font-serif text-[clamp(1.6rem,7vw,2.1rem)] leading-none font-normal">
                            {label}
                        </span>
                    </Button>
                </Rise>
            ))}
        </div>
    )
}

function Gift({ card, choose, disabled }: ChoiceProps) {
    const x = useMotionValue(0)
    const y = useMotionValue(0)
    const maybe = useTransform(y, [-80, -15], [1, 0])
    const reduced = useReducedMotion()
    const rotate = useTransform(x, [-150, 150], [-12, 12])
    const yes = useTransform(x, [15, 80], [0, 1])
    const no = useTransform(x, [-80, -15], [1, 0])
    return (
        <>
            <motion.div
                drag={!disabled}
                dragSnapToOrigin
                dragDirectionLock
                dragMomentum={false}
                style={{ x, y, rotate: reduced ? 0 : rotate, touchAction: 'none' }}
                onDragEnd={(_, info) => {
                    if (disabled) return
                    const { x, y } = info.offset
                    if (Math.abs(x) > Math.abs(y) && Math.abs(x) > 65) choose(x > 0 ? 'yes' : 'no')
                    else if (y < -65 && -y > Math.abs(x)) choose('maybe')
                }}
                className="glass relative flex min-h-60 w-full max-w-sm cursor-grab flex-col items-center justify-center gap-5 rounded-hero bg-linear-to-b from-hi to-surface p-7 select-none active:cursor-grabbing"
            >
                <motion.span style={{ opacity: maybe }} className="absolute top-4 text-gold">
                    <HelpCircle size={32} />
                </motion.span>
                <motion.span style={{ opacity: no }} className="absolute top-4 left-4 text-gold">
                    <X size={32} />
                </motion.span>
                <motion.span style={{ opacity: yes }} className="absolute top-4 right-4 text-gold">
                    <Heart size={32} />
                </motion.span>
                <span aria-hidden className="text-6xl">
                    {card.emoji}
                </span>
                <h2>{card.prompt}</h2>
            </motion.div>
            <div className="grid w-full grid-cols-3 gap-2">
                {card.options.map(({ code, label }, i) => {
                    const Icon = [X, HelpCircle, Heart][i]
                    const Direction = [ArrowLeft, ArrowUp, ArrowRight][i]
                    return (
                        <Button
                            key={code}
                            variant={i === 2 ? 'soft' : 'secondary'}
                            disabled={disabled}
                            className="flex-col rounded-inner px-1"
                            onClick={() => choose(code)}
                        >
                            <Icon className="size-6" />
                            <span className="flex items-center gap-1">
                                <Direction className="size-4" />
                                {label}
                            </span>
                        </Button>
                    )
                })}
            </div>
        </>
    )
}

function Scale({ card, choose, disabled }: ChoiceProps) {
    return (
        <div className="grid w-full grid-cols-3 gap-2">
            {card.options.map(({ code, label }, i) => {
                const Icon = [Minus, Equal, Plus][i]
                return (
                    <Button
                        variant="secondary"
                        key={code}
                        disabled={disabled}
                        className="min-h-28 flex-col rounded-inner px-1 text-[13px] hover:border-gold/60 sm:text-[15px]"
                        onClick={() => choose(code)}
                    >
                        <Icon className="size-8 text-gold" />
                        {label}
                    </Button>
                )
            })}
        </div>
    )
}

export function Choice({ view, send }: ScreenProps) {
    const { t, category } = locale(view.lang)
    const card = view.cards[view.index]
    const guess = view.phase === 'guess'
    const star = guess ? findPlayer(view, view.round.star) : undefined
    const choose = (code: string) =>
        send({ type: 'vote', phase: guess ? 'guess' : 'answer', index: view.index, code })
    const either = card.game === 'questo_quello'
    const gift = card.game === 'regali'
    const priority = card.game === 'priorita'
    const showLiveCount = !view.live || view.me === view.host
    const heading =
        guess && star
            ? t(`Cosa ha risposto ${star.name}?`, `What did ${star.name} answer?`)
            : card.game === 'piu_meno'
              ? t('Ne vorresti di più o di meno?', 'Would you like more or less?')
              : t('Rispondi per te', 'Your own pick')
    return (
        <>
            <RoundHeader view={view} />
            <div className="center-stage">
                <Rise className="space-y-4">
                    <p className="caps text-muted">{category(card.category)}</p>
                    {guess && star && <Avatar p={star} className="mx-auto size-16 text-3xl" highlight />}
                    {card.game === 'piu_meno' && !guess && (
                        <span className="block text-5xl" aria-hidden>
                            {card.emoji}
                        </span>
                    )}
                    {either || gift ? (
                        <h1>
                            {guess && star ? (
                                <>
                                    {t('Cosa ha risposto ', 'What did ')}
                                    <em>
                                        {star.name}
                                        {t('?', ' answer?')}
                                    </em>
                                </>
                            ) : gift ? (
                                t('Lo vorresti?', 'Would you like it?')
                            ) : (
                                <>
                                    {t('Cosa ', 'Which ')}
                                    <em>{t('scegli?', 'one?')}</em>
                                </>
                            )}
                        </h1>
                    ) : (
                        <>
                            <h3 className="text-gold italic">{heading}</h3>
                            <h1 className="text-[clamp(1.65rem,7vw,2.125rem)] leading-[1.1]">
                                {card.prompt}
                            </h1>
                        </>
                    )}
                    {either && !guess && <p className="text-muted">{heading}</p>}
                    {priority && (
                        <p className="text-sm text-gold" aria-live="polite">
                            {view.firstPick
                                ? t(
                                      '2 di 2 · Scegli la seconda priorità',
                                      '2 of 2 · Pick the second priority',
                                  )
                                : t(
                                      '1 di 2 · Scegli la prima priorità',
                                      '1 of 2 · Pick the top priority',
                                  )}
                        </p>
                    )}
                    {gift && (
                        <p className="text-sm text-muted">
                            {t(
                                'Scorri la carta o tocca una risposta',
                                'Swipe the card or tap an answer',
                            )}
                        </p>
                    )}
                    {view.notice === 'late' && (
                        <p role="status" className="text-sm font-medium text-gold">
                            {t(
                                'Tempo scaduto prima dell’invio.',
                                'Time ran out before your pick arrived.',
                            )}
                        </p>
                    )}
                    {view.notice === 'failed' && (
                        <p role="alert" className="text-sm font-medium text-gold">
                            {t(
                                'Invio non riuscito. Controlla la connessione e riprova.',
                                'Couldn’t send your pick. Check your connection and try again.',
                            )}
                        </p>
                    )}
                </Rise>
                {either ? (
                    <Either card={card} choose={choose} disabled={view.busy} />
                ) : gift ? (
                    <Gift card={card} choose={choose} disabled={view.busy} />
                ) : card.game === 'piu_meno' ? (
                    <Scale card={card} choose={choose} disabled={view.busy} />
                ) : (
                    <div className="grid w-full gap-3">
                        {card.options.map(({ code, label }, i) => {
                            const selected = code === view.firstPick
                            return (
                                <Rise key={code} delay={i * 0.06}>
                                    <Button
                                        size="lg"
                                        variant={selected ? 'soft' : 'secondary'}
                                        disabled={view.busy}
                                        aria-pressed={priority ? selected : undefined}
                                        onClick={() => choose(code)}
                                        className="justify-start gap-4 rounded-inner px-4 py-3 text-left"
                                    >
                                        <span
                                            className={cn(
                                                'grid size-9 shrink-0 place-items-center rounded-full bg-track font-medium',
                                                selected && 'bg-gold text-ink',
                                            )}
                                        >
                                            {selected ? '1' : String.fromCharCode(65 + i)}
                                        </span>
                                        {label}
                                        {selected && <Check className="ml-auto" />}
                                    </Button>
                                </Rise>
                            )
                        })}
                    </div>
                )}
                {showLiveCount && (
                    <div className="inline-flex items-center gap-2 text-[13px] text-muted">
                        <span className="size-1.5 rounded-full bg-gold" />
                        {Object.keys(guess ? view.round.guesses : view.round.answers).length} /{' '}
                        {view.players.length - Number(guess)} {t('risposte', 'answers')}
                    </div>
                )}
            </div>
        </>
    )
}

export function Waiting({ view }: ScreenProps) {
    const { t } = locale(view.lang)
    const guess = view.phase === 'guess'
    const star = guess && view.me === view.round.star
    const votes = guess ? view.round.guesses : view.round.answers
    const roster = view.players.filter((p) => !guess || p.id !== view.round.star)
    const answer = star ? view.round.answers[view.me] : votes[view.me]
    const showLiveCount = !view.live || view.me === view.host
    return (
        <>
            {star && <RiveScene name="Spotlight" className="overlay -z-1" />}
            <RoundHeader view={view} />
            <div className="center-stage">
                {star ? (
                    <Avatar p={player(view, view.me)} highlight className="size-24 text-5xl" />
                ) : (
                    <span className="mark grid size-16 place-items-center rounded-full text-ink">
                        <Check size={32} />
                    </span>
                )}
                <Rise className="space-y-3">
                    <h1>
                        {star ? (
                            <>
                                {t('Tocca a ', 'It’s ')}
                                <em>{t('te!', 'you!')}</em>
                            </>
                        ) : (
                            <>
                                {t('Scelta ', 'Pick ')}
                                <em>{t('fatta!', 'locked!')}</em>
                            </>
                        )}
                    </h1>
                    <p className="text-muted">
                        {star
                            ? t(
                                  'Il gruppo sta indovinando la tua scelta.',
                                  'Everyone is guessing your pick.',
                              )
                            : t('Aspettiamo le altre risposte.', 'Waiting for the other answers.')}
                    </p>
                </Rise>
                <div className="glass w-full space-y-2 rounded-card p-5">
                    <p className="caps text-gold">
                        {guess && !star
                            ? t('La tua previsione', 'Your guess')
                            : t('La tua risposta', 'Your answer')}
                    </p>
                    <h2>{answerText(view.cards[view.index], answer?.answer)}</h2>
                </div>
                <div className="flex w-full flex-wrap justify-center gap-x-1 gap-y-4">
                    {roster.map((p) => {
                        const done = !!votes[p.id]
                        return (
                            <div
                                key={p.id}
                                className="flex w-1/5 min-w-14 max-w-24 flex-col items-center gap-2 text-xs"
                            >
                                <Avatar
                                    p={p}
                                    checked={showLiveCount ? done : p.id === view.me}
                                    className={showLiveCount ? (done ? '' : 'opacity-45') : ''}
                                />
                                <span>
                                    {p.name}
                                    {(showLiveCount ? done : p.id === view.me) && (
                                        <span className="sr-only"> ✓</span>
                                    )}
                                </span>
                            </div>
                        )
                    })}
                </div>
                <p role="status" className="text-sm text-muted">
                    {showLiveCount
                        ? `${Object.keys(votes).length} / ${roster.length} ${t('risposte', 'answers')}`
                        : star
                          ? t('Gli altri stanno scegliendo…', 'Everyone is making their pick…')
                          : t('In attesa del gruppo…', 'Waiting for the group…')}
                </p>
            </div>
        </>
    )
}

export function Countdown({ view }: ScreenProps) {
    const { t } = locale(view.lang)
    const value = Math.max(0, 3 - Math.floor(view.elapsed / 1000))
    return (
        <div className="center-stage">
            <p className="caps text-muted">{t('Si comincia', 'Get ready')}</p>
            <RiveScene name="Countdown" value={value} className="size-56" />
            <h1 aria-live="assertive">
                {value ? (
                    <>
                        <span className="sr-only">{value}</span>
                        {t('Ci sei?', 'Ready?')}
                    </>
                ) : (
                    <em>{t('Via!', 'Go!')}</em>
                )}
            </h1>
        </div>
    )
}
