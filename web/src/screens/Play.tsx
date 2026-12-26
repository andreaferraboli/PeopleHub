import { useState, type KeyboardEvent } from 'react'
import { motion, useMotionValue, useReducedMotion, useTransform } from 'motion/react'
import {
    ArrowLeft,
    ArrowRight,
    ArrowUp,
    Check,
    Equal,
    Eye,
    EyeOff,
    Heart,
    HelpCircle,
    Minus,
    Plus,
    Sparkle,
    Undo2,
    X,
} from 'lucide-react'
import { RiveScene } from '@/animation/RiveScene'
import { Avatar, Rise, RoundHeader } from '@/components/Stage'
import { VoteRoster } from '@/components/Turn'
import { Button } from '@/components/ui/button'
import type { Card } from '@/game/decks'
import { findPlayer, player, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'
import { giftSwipe } from './gift-swipe'
import './play.css'

type ChoiceProps = { card: Card; choose: (code: string) => void; disabled?: boolean }

// Move between picks without sending anything until Enter or Space.
function focusPick(event: KeyboardEvent<HTMLDivElement>) {
    if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
    const buttons = Array.from(event.currentTarget.querySelectorAll<HTMLButtonElement>('button:enabled'))
    const at = buttons.indexOf(event.target as HTMLButtonElement)
    if (at < 0) return
    const next = event.key === 'ArrowRight' || event.key === 'ArrowDown'
    if (!next && event.key !== 'ArrowLeft' && event.key !== 'ArrowUp') return
    event.preventDefault()
    const index = (at + (next ? 1 : -1) + buttons.length) % buttons.length
    buttons[index].focus()
}

function Medallion({ emoji, mirror }: { emoji?: string; mirror?: boolean }) {
    return (
        <span className="pick-medallion" aria-hidden>
            <svg
                className={cn('absolute size-full text-gold', mirror && '-scale-x-100')}
                viewBox="0 0 128 128"
                fill="none"
            >
                <g stroke="currentColor">
                    <circle cx="64" cy="64" r="44" opacity=".3" />
                    <circle cx="64" cy="64" r="50" opacity=".65" strokeDasharray="1 5.28" />
                    <ellipse
                        cx="64"
                        cy="64"
                        rx="66"
                        ry="27"
                        transform="rotate(-32 64 64)"
                        opacity=".55"
                    />
                </g>
                <g fill="currentColor">
                    <circle cx="30" cy="106" r="2.5" />
                    <circle cx="111" cy="80" r="2" />
                    <circle cx="20" cy="40" r="1.5" />
                    <path
                        className="pick-glint"
                        d="M101 12Q102 24 113 25Q102 26 101 38Q100 26 89 25Q100 24 101 12Z"
                    />
                    <path d="M16 66Q17 73 23 74Q17 75 16 82Q15 75 9 74Q15 73 16 66Z" />
                </g>
            </svg>
            <span className="pick-object">{emoji || <Sparkle className="size-10 text-gold" />}</span>
        </span>
    )
}

function Either({ card, choose, disabled }: ChoiceProps) {
    return (
        <div className="grid w-full grid-cols-2 gap-3" onKeyDown={focusPick}>
            {card.options.map(({ code, label, emoji }, i) => (
                <Rise delay={i * 0.08} key={code}>
                    <Button
                        className="pick-card pick-pair h-full w-full flex-col gap-1 rounded-card px-3 py-8"
                        variant="secondary"
                        disabled={disabled}
                        onClick={() => choose(code)}
                    >
                        <span className="absolute top-3.5 left-4 text-xs text-gold">
                            {code.toUpperCase()}
                        </span>
                        <Medallion emoji={emoji} mirror={!!i} />
                        <span className="font-serif text-[clamp(1.45rem,7vw,2.1rem)] leading-none font-normal text-balance">
                            {label}
                        </span>
                        <Sparkle
                            aria-hidden
                            className="absolute right-4 bottom-3.5 size-3 fill-current text-gold"
                        />
                    </Button>
                </Rise>
            ))}
        </div>
    )
}

function Gift({ card, choose, disabled }: ChoiceProps) {
    const x = useMotionValue(0)
    const reduced = useReducedMotion()
    const rotate = useTransform(x, [-150, 150], [-12, 12])
    const [preview, setPreview] = useState<ReturnType<typeof giftSwipe>>()
    return (
        <>
            <motion.div
                drag={!disabled}
                dragSnapToOrigin
                dragMomentum={false}
                style={{ x, rotate: reduced ? 0 : rotate, touchAction: 'none' }}
                onDrag={(_, info) => setPreview(giftSwipe(info.offset))}
                onDragEnd={(event, info) => {
                    setPreview(undefined)
                    if (disabled || event.type === 'pointercancel') return
                    const pick = giftSwipe(info.offset)
                    if (pick) choose(pick)
                }}
                className="pick-card pick-gift glass flex w-full max-w-sm cursor-grab flex-col items-center justify-center gap-1 rounded-card px-6 py-5 select-none active:cursor-grabbing"
            >
                <Medallion emoji={card.emoji} />
                <h2 className="text-[clamp(1.5rem,7vw,2rem)]">{card.prompt}</h2>
            </motion.div>
            <div className="grid w-full grid-cols-3 gap-2" onKeyDown={focusPick}>
                {card.options.map(({ code, label }, i) => {
                    const Icon = [X, HelpCircle, Heart][i]
                    const Direction = [ArrowLeft, ArrowUp, ArrowRight][i]
                    return (
                        <Button
                            key={code}
                            variant={preview === code ? 'default' : 'secondary'}
                            disabled={disabled}
                            className="flex-col rounded-inner px-1"
                            onClick={() => choose(code)}
                        >
                            <Icon
                                className={cn('size-6', preview !== code && 'text-gold')}
                                aria-hidden
                            />
                            <span className="flex items-center gap-1">
                                <Direction className="size-4" aria-hidden />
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
        <div className="grid w-full grid-cols-[1fr_1.25fr_1fr] gap-2" onKeyDown={focusPick}>
            {card.options.map(({ code, label }, i) => {
                const Icon = [Minus, Equal, Plus][i]
                return (
                    <Button
                        variant="secondary"
                        key={code}
                        disabled={disabled}
                        className="pick-card min-h-32 flex-col rounded-inner px-1 text-[13px] sm:text-[15px]"
                        onClick={() => choose(code)}
                    >
                        <svg
                            aria-hidden
                            className="size-full max-h-10 max-w-20 text-gold"
                            viewBox="0 0 80 40"
                        >
                            <path
                                d="M6 38A34 34 0 0 1 74 38"
                                fill="none"
                                stroke="currentColor"
                                opacity=".55"
                                strokeWidth="5"
                                strokeDasharray="2 5.5"
                            />
                            <g transform={`rotate(${(i - 1) * 55} 40 37)`} fill="currentColor">
                                <path className="pick-needle" d="M37 37L40 9L43 37Z" />
                                <circle cx="40" cy="37" r="3" />
                            </g>
                        </svg>
                        <Icon className="size-5 text-gold" aria-hidden />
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
    const heading =
        guess && star
            ? t(`Cosa ha risposto ${star.name}?`, `What did ${star.name} answer?`)
            : card.game === 'piu_meno'
              ? t('Ne vorresti di più o di meno?', 'Would you like more or less?')
              : t('Rispondi per te', 'Your own pick')
    return (
        <>
            <RoundHeader view={view} />
            <div className="center-stage pick-stage">
                <Rise className="space-y-3">
                    <p className="caps flex items-center justify-center gap-2 text-muted">
                        <Sparkle aria-hidden className="size-3 fill-current text-gold" />
                        {category(card.category)}
                        <Sparkle aria-hidden className="size-3 fill-current text-gold" />
                    </p>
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
                                'Il round era già andato avanti prima dell’invio.',
                                'The round moved on before your pick arrived.',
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
                    <div className="grid w-full gap-2" onKeyDown={focusPick}>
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
                                        className="pick-card justify-start gap-3 rounded-inner px-3 py-2.5 text-left"
                                    >
                                        <span
                                            className={cn(
                                                'pick-token grid size-9 shrink-0 place-items-center rounded-full border border-gold/30 bg-gold/5 font-serif text-2xl font-normal text-gold',
                                                selected && 'bg-gold text-ink',
                                            )}
                                        >
                                            {selected ? '1' : String.fromCharCode(65 + i)}
                                        </span>
                                        <span className="grow">{label}</span>
                                        {selected ? (
                                            <>
                                                <Undo2 aria-hidden className="size-4" />
                                                <span className="sr-only">
                                                    {t('Annulla la prima scelta', 'Undo first pick')}
                                                </span>
                                            </>
                                        ) : (
                                            <Sparkle aria-hidden className="size-3.5 text-gold/50" />
                                        )}
                                    </Button>
                                </Rise>
                            )
                        })}
                    </div>
                )}
                <VoteRoster view={view} />
            </div>
        </>
    )
}

export function Waiting({ view }: ScreenProps) {
    const { t, choice } = locale(view.lang)
    const guess = view.phase === 'guess'
    const star = guess && view.me === view.round.star
    // A turn change must never uncover a pick the player has just hidden.
    const [hidden, setHidden] = useState(star)
    const answer = star
        ? view.round.answers[view.me]
        : (guess ? view.round.guesses : view.round.answers)[view.me]
    const picked = choice(view.cards[view.index], answer?.answer)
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
                <Button
                    variant="secondary"
                    onClick={() => setHidden(!hidden)}
                    className="pick-card w-full flex-col rounded-card px-5 py-4 font-normal"
                >
                    <span className="caps text-gold">
                        {guess && !star
                            ? t('La tua previsione', 'Your guess')
                            : t('La tua risposta', 'Your answer')}
                    </span>
                    {hidden ? (
                        <span className="flex items-center gap-2 py-1 text-muted">
                            <Eye aria-hidden />
                            {t('Mostra la scelta', 'Show pick')}
                        </span>
                    ) : (
                        <>
                            <span className="font-serif text-3xl leading-tight">
                                {picked.emoji && (
                                    <span aria-hidden className="mr-2">
                                        {picked.emoji}
                                    </span>
                                )}
                                {picked.text}
                            </span>
                            <span className="flex items-center gap-2 text-sm text-muted">
                                <EyeOff aria-hidden className="size-4" />
                                {t('Nascondi la scelta', 'Hide pick')}
                            </span>
                        </>
                    )}
                </Button>
                <VoteRoster view={view} />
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
