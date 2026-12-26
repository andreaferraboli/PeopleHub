import { useEffect, useState } from 'react'
import { Pause, Play, RotateCcw, Settings2, X } from 'lucide-react'
import { Brand } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import { games, type Language } from '@/game/decks'
import { preview, reduce } from '@/game/memory'
import type { Game } from '@/game/rules'
import { screen, type Action, type GameView, type Screen } from '@/game/view'
import { useFeedback } from '@/lib/feedback'
import { locale, screens } from '@/lib/locale'
import { GameScreen } from './GameScreen'

type Preview = { lang: Language; game: Game; name: Screen; host: boolean; spicy: boolean }

function Controls({
    settings,
    paused,
    reset,
    pause,
}: {
    settings: Preview
    paused: boolean
    reset: (patch: Partial<Preview>) => void
    pause: () => void
}) {
    const { t, screenName, game } = locale(settings.lang)
    const [open, setOpen] = useState(false)
    const select = 'min-w-0 rounded-tile bg-row px-2 text-sm'
    return (
        <div className="relative z-30 mb-3 border-b border-line pb-3">
            <div className="grid grid-cols-[1fr_1fr_auto_auto] items-center gap-1">
                <select
                    className={select}
                    aria-label={t('Schermata', 'Screen')}
                    value={settings.name}
                    onChange={(e) => reset({ name: e.target.value as Screen })}
                >
                    {(Object.keys(screens) as Screen[]).map((name) => (
                        <option key={name} value={name}>
                            {screenName(name)}
                        </option>
                    ))}
                </select>
                <select
                    className={select}
                    aria-label={t('Gioco', 'Game')}
                    value={settings.game}
                    onChange={(e) => reset({ game: e.target.value as Game })}
                >
                    {games.map((g) => (
                        <option key={g} value={g}>
                            {game(g)}
                        </option>
                    ))}
                </select>
                <Button
                    size="icon"
                    variant="soft"
                    aria-label={paused ? t('Riprendi', 'Resume') : t('Pausa', 'Pause')}
                    onClick={pause}
                >
                    {paused ? <Play /> : <Pause />}
                </Button>
                <Button
                    size="icon"
                    variant="ghost"
                    aria-label={t('Opzioni demo', 'Demo settings')}
                    aria-expanded={open}
                    onClick={() => setOpen(!open)}
                >
                    {open ? <X /> : <Settings2 />}
                </Button>
            </div>
            {open && (
                <div className="mt-2 grid grid-cols-2 gap-2 text-sm">
                    <select
                        className={select}
                        aria-label={t('Ruolo', 'Role')}
                        value={settings.host ? 'host' : 'guest'}
                        onChange={(e) =>
                            reset({
                                host: e.target.value === 'host',
                                name: ['home', 'names', 'custom', 'gender'].includes(settings.name)
                                    ? 'lobby'
                                    : settings.name,
                            })
                        }
                    >
                        <option value="host">Host</option>
                        <option value="guest">{t('Ospite', 'Guest')}</option>
                    </select>
                    <select
                        className={select}
                        aria-label={t('Lingua', 'Language')}
                        value={settings.lang}
                        onChange={(e) => reset({ lang: e.target.value as Language })}
                    >
                        <option value="it">Italiano</option>
                        <option value="en">English</option>
                    </select>
                    <label className="flex min-h-12 cursor-pointer items-center gap-3 px-3">
                        <input
                            type="checkbox"
                            className="size-5 accent-gold"
                            checked={settings.spicy}
                            onChange={(e) => reset({ spicy: e.target.checked })}
                        />
                        Spicy
                    </label>
                    <Button variant="secondary" onClick={() => reset({})}>
                        <RotateCcw />
                        {t('Rivedi', 'Replay')}
                    </Button>
                    <Button asChild variant="ghost" className="col-span-2">
                        <a href="/">{t('Esci dalla demo', 'Exit demo')}</a>
                    </Button>
                </div>
            )}
        </div>
    )
}

export default function DemoApp({ lang }: { lang: Language }) {
    const [target, setTarget] = useState<Preview>({
        lang,
        game: 'questo_quello',
        name: 'answer',
        host: true,
        spicy: false,
    })
    const [view, setView] = useState<GameView | null>(null)
    const [paused, setPaused] = useState(true)
    const [version, setVersion] = useState(0)

    useEffect(() => {
        let cancelled = false
        preview(target.lang, target.game, target.name, target.host, target.spicy).then((next) => {
            if (!cancelled) setView(next)
        })
        return () => {
            cancelled = true
        }
    }, [target, version])

    const name = view ? screen(view) : target.name
    const settings: Preview = view
        ? {
              lang: view.lang,
              name,
              host: view.me === view.host,
              game: view.round.game,
              spicy: target.spicy,
          }
        : target

    function reset(patch: Partial<Preview>) {
        const next = { ...settings, ...patch }
        setTarget(next)
        setVersion((v) => v + 1)
        setPaused(next.name !== 'lobby')
    }

    const send = (action: Action) => {
        setPaused(false)
        setView((v) => (v ? reduce(v, action) : v))
    }

    useFeedback(view)
    useEffect(() => {
        if (!view?.lang) return
        document.documentElement.lang = view.lang
        document.title = 'PeopleHub · ' + locale(view.lang).screenName(name)
        window.scrollTo(0, 0)
    }, [name, view?.lang, version])

    const phase = view?.phase
    const index = view?.index
    useEffect(() => {
        if (
            paused ||
            !phase ||
            ![
                'answer',
                'guess',
                'countdown',
                'lobby',
                'reveal',
                'ranking',
                'podium',
                'wrapped',
                'awards',
            ].includes(phase)
        )
            return
        let last = performance.now()
        const timer = setInterval(() => {
            const now = performance.now()
            const ms = now - last
            last = now
            setView((v) => {
                if (!v) return v
                const next = reduce(v, { type: 'tick', ms })
                // Like the live app: on the results screen a guest enters the rematch at once.
                return next.next && next.phase === 'podium' ? reduce(next, { type: 'join' }) : next
            })
        }, 100)
        return () => clearInterval(timer)
    }, [paused, phase, index, version])

    return (
        <main className="stage">
            <Controls
                settings={settings}
                reset={reset}
                paused={paused}
                pause={() => setPaused(!paused)}
            />
            {view ? (
                <GameScreen key={version} view={view} send={send} />
            ) : (
                <div className="center-stage">
                    <Brand />
                </div>
            )}
        </main>
    )
}
