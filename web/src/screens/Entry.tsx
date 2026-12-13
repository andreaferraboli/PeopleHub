import { useState } from 'react'
import { ArrowLeft, ArrowRight, ChevronRight, Clock3, Crown, UserPlus, WifiOff } from 'lucide-react'
import { motion, useReducedMotion } from 'motion/react'
import { RiveScene } from '@/animation/RiveScene'
import { CardFan } from '@/components/CardFan'
import { Avatar, Brand, Rise } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import { InputOTP, InputOTPSlot } from '@/components/ui/input-otp'
import { validCode } from '@/game/view'
import { player, type ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'

export function Home({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    const [code, setCode] = useState(view.code)
    return (
        <>
            <header className="flex items-center justify-between">
                <Brand />
                <Button asChild size="default" variant="ghost">
                    <a href="/demo">
                        {t('Prova la demo', 'Try the demo')} <ArrowRight />
                    </a>
                </Button>
            </header>
            <div className="center-stage">
                <CardFan />
                <Rise className="space-y-3">
                    <h1>
                        {t('Giochi di ', 'Group ')}
                        <em>{t('gruppo', 'games')}</em>
                    </h1>
                    <p className="mx-auto max-w-72 text-base text-muted">
                        {t(
                            'Rispondi per te, poi prova a indovinare le scelte degli altri.',
                            'Make your own picks, then guess what your friends chose.',
                        )}
                    </p>
                </Rise>
                <Rise delay={0.15} className="mt-3 w-full max-w-[390px]">
                    <form
                        className="grid gap-4"
                        onSubmit={(e) => {
                            e.preventDefault()
                            send({ type: 'code', code })
                        }}
                    >
                        <label className="caps text-muted" htmlFor="code">
                            {t('Codice partita', 'Game code')}
                        </label>
                        <InputOTP
                            id="code"
                            maxLength={6}
                            inputMode="text"
                            autoCapitalize="characters"
                            autoComplete="off"
                            spellCheck={false}
                            value={code}
                            onChange={(value) => setCode(value.toUpperCase().replace(/[^A-HJ-NP-Z2-9]/g, ''))}
                            pasteTransformer={(text) => text.replace(/[^a-hj-np-zA-HJ-NP-Z2-9]/g, '')}
                        >
                            {Array.from({ length: 6 }, (_, i) => (
                                <InputOTPSlot index={i} key={i} />
                            ))}
                        </InputOTP>
                        <Button type="submit" size="lg" disabled={!validCode(code)}>
                            {t('Entra in partita', 'Join game')}
                            <ArrowRight />
                        </Button>
                    </form>
                </Rise>
            </div>
        </>
    )
}

export function Identify({ view, send }: ScreenProps) {
    const { t, game } = locale(view.lang)
    const [name, setName] = useState('')
    const available = view.players.filter((p) => !view.joined.includes(p.id))
    const custom = view.phase === 'custom'
    if (view.phase === 'gender')
        return (
            <div className="center-stage">
                <Avatar p={player(view, view.me)} className="size-20 text-4xl" highlight />
                <h1>
                    {t('Come ti ', 'How should we ')}
                    <em>{t('chiamiamo?', 'address you?')}</em>
                </h1>
                <p className="text-muted">
                    {t(
                        'Serve solo per adattare le frasi delle carte.',
                        'Only used to adjust the wording of cards.',
                    )}
                </p>
                <div className="grid w-full gap-3">
                    {(['female', 'male', 'neutral'] as const).map((gender, i) => (
                        <Button
                            key={gender}
                            size="lg"
                            variant={i === 2 ? 'ghost' : 'secondary'}
                            onClick={() => send({ type: 'gender', gender })}
                        >
                            {
                                [
                                    t('Al femminile', 'She / her'),
                                    t('Al maschile', 'He / him'),
                                    t('Preferisco non dirlo', 'Prefer not to say'),
                                ][i]
                            }
                        </Button>
                    ))}
                </div>
            </div>
        )
    return (
        <>
            <header className="flex items-center justify-between">
                <Button
                    size="icon"
                    variant="secondary"
                    aria-label={t('Indietro', 'Back')}
                    onClick={() => send({ type: 'back' })}
                >
                    <ArrowLeft />
                </Button>
                <span className="caps text-gold">{view.code}</span>
            </header>
            <div className="my-auto space-y-7 py-7">
                <Rise className="space-y-3">
                    <p className="caps text-muted">{game(view.round.game)}</p>
                    <h1>
                        {custom ? t('Come ti ', 'Your ') : t('Chi ', 'Which one is ')}
                        <em>{custom ? t('chiami?', 'name?') : t('sei?', 'you?')}</em>
                    </h1>
                    <p className="text-muted">
                        {custom
                            ? t(
                                  'Scegli il nome che vedranno gli altri.',
                                  'Choose the name others will see.',
                              )
                            : t('Tocca il tuo nome per entrare.', 'Tap your name to join.')}
                    </p>
                    <p className="text-sm text-muted">
                        {t(
                            'A fine round gli altri vedranno le tue risposte. Andrea potrà salvarle nell’app.',
                            'Others will see your answers after each round. Andrea can save them in the app.',
                        )}
                    </p>
                </Rise>
                {custom ? (
                    <form
                        className="grid gap-4"
                        onSubmit={(e) => {
                            e.preventDefault()
                            send({ type: 'name', name })
                        }}
                    >
                        <input
                            className="glass min-h-14 w-full rounded-inner px-5 text-base"
                            aria-label={t('Nome', 'Name')}
                            placeholder={t('Nome o soprannome', 'Name or nickname')}
                            maxLength={32}
                            autoComplete="nickname"
                            value={name}
                            onChange={(e) => setName(e.target.value)}
                        />
                        <Button type="submit" size="lg" disabled={!name.trim()}>
                            {t('Entra', 'Join')}
                            <ArrowRight />
                        </Button>
                    </form>
                ) : (
                    <div className="space-y-3">
                        {available.map((p, i) => (
                            <Rise key={p.id} delay={Math.min(i, 8) * 0.06}>
                                <Button
                                    size="lg"
                                    variant="secondary"
                                    className="justify-start gap-4 rounded-inner px-4 py-3 text-[17px]"
                                    onClick={() => send({ type: 'select', id: p.id })}
                                >
                                    <Avatar p={p} />
                                    {p.name}
                                    <ChevronRight className="ml-auto text-muted" />
                                </Button>
                            </Rise>
                        ))}
                        {!available.length && (
                            <p>
                                {t('Tutti i nomi sono già stati scelti.', 'Every name has been taken.')}
                            </p>
                        )}
                        {view.freeEntry && (
                            <Button
                                size="lg"
                                variant="ghost"
                                className="text-gold"
                                onClick={() => send({ type: 'custom' })}
                            >
                                <UserPlus />
                                {t('Non sono in lista', 'I’m not on the list')}
                            </Button>
                        )}
                    </div>
                )}
            </div>
        </>
    )
}

export function Lobby({ view }: ScreenProps) {
    const { t, game } = locale(view.lang)
    const reduced = useReducedMotion()
    return (
        <>
            <header className="flex items-center justify-between">
                <Brand />
                <span className="caps text-muted">
                    {view.cards.length} round{t('', 's')}
                </span>
            </header>
            <div className="center-stage">
                <div>
                    <p className="caps mb-2 text-gold">
                        {t('In sala', 'Lobby')} · {view.code}
                    </p>
                    <h1>{game(view.round.game)}</h1>
                </div>
                <div className="glass w-full rounded-hero p-5">
                    <div className="mb-6 flex items-baseline justify-between border-b border-line pb-3">
                        <h2>{t('In gioco', 'Players')}</h2>
                        <span className="text-xl" aria-live="polite">
                            {view.joined.length}{' '}
                            <span className="text-muted">/ {view.players.length}</span>
                        </span>
                    </div>
                    <div className="flex min-h-52 flex-wrap content-center justify-center gap-y-6">
                        {view.joined.map((id) => {
                            const p = player(view, id)
                            return (
                                <motion.div
                                    key={p.id}
                                    layout={!reduced}
                                    initial={reduced ? false : { scale: 0.4, opacity: 0 }}
                                    animate={{ scale: 1, opacity: 1 }}
                                    transition={{ type: 'spring', stiffness: 300, damping: 20 }}
                                    className="relative flex w-1/3 flex-col items-center gap-2 px-1"
                                >
                                    <RiveScene name="JoinPop" className="absolute -top-5 size-24" />
                                    <Avatar
                                        p={p}
                                        highlight={id === view.me}
                                        className="size-16 text-3xl"
                                    />
                                    {id === view.host && (
                                        <Crown
                                            size={20}
                                            aria-label="Host"
                                            className="absolute -top-3 -rotate-12 text-gold"
                                        />
                                    )}
                                    <span className="text-sm font-medium">
                                        {p.name}
                                        {id === view.me && (
                                            <span className="block text-xs text-gold">
                                                {t('Tu', 'You')}
                                            </span>
                                        )}
                                    </span>
                                </motion.div>
                            )
                        })}
                    </div>
                </div>
                <p className="text-muted">
                    {view.me !== view.host
                        ? t('Andrea avvierà la partita tra poco.', 'Andrea will start the game soon.')
                        : view.joined.length === view.players.length
                          ? t('Ci siamo tutti!', 'Everyone’s here!')
                          : t('Aspettiamo gli altri…', 'Waiting for the others…')}
                </p>
            </div>
        </>
    )
}

export function Issue({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    const offline = view.phase === 'offline'
    const Icon = offline ? WifiOff : Clock3
    return (
        <div className="center-stage">
            <div className="glass grid size-24 place-items-center rounded-card text-gold">
                <Icon size={42} />
            </div>
            <h1>
                {offline ? t('Sei offline', 'You’re offline') : t('Partita scaduta', 'Game expired')}
            </h1>
            <p className="max-w-72 text-muted">
                {offline
                    ? t('Controlla la connessione e riprova.', 'Check your connection and try again.')
                    : t(
                          'Chiedi un nuovo codice a chi ha creato la partita.',
                          'Ask your host for a new code.',
                      )}
            </p>
            <Button size="lg" onClick={() => send({ type: offline ? 'retry' : 'home' })}>
                {offline ? t('Riprova', 'Try again') : t('Torna alla home', 'Back home')}
            </Button>
        </div>
    )
}
