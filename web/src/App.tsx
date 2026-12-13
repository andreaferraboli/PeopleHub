import { useEffect, useState } from 'react'
import { Pause, Play, RotateCcw, Settings2, X } from 'lucide-react'
import { useReducedMotion } from 'motion/react'
import { Button } from '@/components/ui/button'
import { games, type Language } from '@/game/decks'
import { initial, preview, reduce } from '@/game/memory'
import type { Game } from '@/game/rules'
import { screen, type Screen, type Action, type GameView } from '@/game/view'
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
function useFeedback(view: GameView) {
    const reduced = useReducedMotion()
    const name = screen(view)
    const step = view.phase === 'countdown' ? Math.floor(view.elapsed / 1000) : 0
    useEffect(() => {
        if (reduced || typeof navigator.vibrate !== 'function') return
        if (name === 'reveal' || name === 'podium') navigator.vibrate([45, 60, 65])
        else if (
            ['countdown', 'protagonist', 'waiting', 'waitingGuess'].includes(name) ||
            view.firstPick
        )
            navigator.vibrate(18)
    }, [name, reduced, view.firstPick, step])
}

export function App({ lang, path }: { lang: Language; path: string }) {
    const demo = path === '/demo' || path === '/demo/'
    const [view, setView] = useState(() =>
        demo
            ? preview(lang, 'questo_quello', 'answer', true)
            : initial(lang, 'questo_quello', path.match(/^\/g\/([^/]+)\/?$/)?.[1]?.toUpperCase()),
    )
    const [paused, setPaused] = useState(demo)
    const [spicy, setSpicy] = useState(false)
    const [version, setVersion] = useState(0)
    const [online, setOnline] = useState(() => navigator.onLine !== false)
    const offline = !online && !demo
    const name = screen(view)
    const settings = { lang: view.lang, name, host: view.me === view.host, game: view.round.game, spicy }
    function reset(patch: Partial<Preview>) {
        const next = { ...settings, ...patch }
        setView(preview(next.lang, next.game, next.name, next.host, next.spicy))
        setVersion((v) => v + 1)
        setSpicy(next.spicy)
        setPaused(next.name !== 'lobby')
    }
    const send = (action: Action) => {
        if (offline) {
            setOnline(navigator.onLine)
            return
        }
        if (!demo) {
            if (action.type === 'code') history.replaceState(null, '', '/g/' + action.code)
            if (action.type === 'home' || (action.type === 'back' && name === 'names'))
                history.replaceState(null, '', '/')
        }
        setPaused(false)
        setView((v) => reduce(v, action))
    }
    useFeedback(view)
    useEffect(() => {
        const change = () => setOnline(navigator.onLine)
        window.addEventListener('online', change)
        window.addEventListener('offline', change)
        return () => {
            window.removeEventListener('online', change)
            window.removeEventListener('offline', change)
        }
    }, [])
    useEffect(() => {
        document.documentElement.lang = view.lang
        document.title = 'PeopleHub · ' + locale(view.lang).screenName(name)
        window.scrollTo(0, 0)
    }, [name, view.lang, view.index, version, view.story])
    useEffect(() => {
        if (
            paused ||
            offline ||
            !['answer', 'guess', 'countdown', 'lobby', 'reveal', 'ranking'].includes(view.phase)
        )
            return
        let last = performance.now()
        const timer = setInterval(() => {
            const now = performance.now()
            const ms = now - last
            last = now
            setView((v) => reduce(v, { type: 'tick', ms }))
        }, 100)
        return () => clearInterval(timer)
    }, [paused, offline, view.phase, view.index, version])
    return (
        <main className="stage">
            {demo && (
                <Controls
                    settings={settings}
                    reset={reset}
                    paused={paused}
                    pause={() => setPaused(!paused)}
                />
            )}
            <GameScreen
                key={version}
                view={offline ? { ...view, phase: 'offline' } : view}
                send={send}
            />
        </main>
    )
}
