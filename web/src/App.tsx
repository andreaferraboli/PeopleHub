import { useEffect, useRef, useState } from 'react'
import { Pause, Play, RotateCcw, Settings2, WifiOff, X } from 'lucide-react'
import { useReducedMotion } from 'motion/react'
import { Brand } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import { games, type Language } from '@/game/decks'
import { preview, reduce } from '@/game/memory'
import type { Game } from '@/game/rules'
import { screen, validCode, type Action, type GameView, type Issue, type Screen } from '@/game/view'
import { locale, screens } from '@/lib/locale'
import { connect } from '@/live/firebase'
import { failure, resolveGame, Unavailable } from '@/live/lobby'
import { shellView } from '@/live/projection'
import { Session } from '@/live/session'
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

function useFeedback(view: GameView | null) {
    const reduced = useReducedMotion()
    const name = view ? screen(view) : null
    const step = view?.phase === 'countdown' ? Math.floor(view.elapsed / 1000) : 0
    const firstPick = view?.firstPick
    useEffect(() => {
        if (!name || reduced || typeof navigator.vibrate !== 'function') return
        if (name === 'reveal' || name === 'podium') navigator.vibrate([45, 60, 65])
        else if (['countdown', 'protagonist', 'waiting', 'waitingGuess'].includes(name) || firstPick)
            navigator.vibrate(18)
    }, [name, reduced, firstPick, step])
}

function parseRoute(path: string) {
    const match = path.match(/^\/g\/([^/]+)\/?$/)
    if (!match) return { hasRoute: false, code: '' }
    let raw = match[1]
    try {
        raw = decodeURIComponent(raw)
    } catch {
        // Keep raw value when percent-encoding is malformed.
    }
    return { hasRoute: true, code: raw.trim().toUpperCase() }
}

function DemoApp({ lang }: { lang: Language }) {
    const [view, setView] = useState(() => preview(lang, 'questo_quello', 'answer', true))
    const [paused, setPaused] = useState(true)
    const [spicy, setSpicy] = useState(false)
    const [version, setVersion] = useState(0)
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
        setPaused(false)
        setView((v) => reduce(v, action))
    }

    useFeedback(view)
    useEffect(() => {
        document.documentElement.lang = view.lang
        document.title = 'PeopleHub · ' + locale(view.lang).screenName(name)
        window.scrollTo(0, 0)
    }, [name, view.lang, view.index, version, view.story])

    useEffect(() => {
        if (
            paused ||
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
    }, [paused, view.phase, view.index, version])

    return (
        <main className="stage">
            <Controls
                settings={settings}
                reset={reset}
                paused={paused}
                pause={() => setPaused(!paused)}
            />
            <GameScreen key={version} view={view} send={send} />
        </main>
    )
}

function LiveApp({ lang, path }: { lang: Language; path: string }) {
    const bridge = typeof window !== 'undefined' ? window.PeopleHubGroup : undefined
    const canClose = Boolean(bridge)
    const route = parseRoute(path)
    const [code, setCode] = useState(() => (route.hasRoute && validCode(route.code) ? route.code : ''))
    const [view, setView] = useState<GameView | null>(null)
    const [issue, setIssue] = useState<Issue | null>(() =>
        route.hasRoute && !validCode(route.code) ? 'expired' : null,
    )
    const [attempt, setAttempt] = useState(0)
    const [online, setOnline] = useState(() => navigator.onLine !== false)
    const sessionRef = useRef<Session | undefined>(undefined)
    const gameIdRef = useRef<string | undefined>(undefined)
    const { t } = locale(lang)

    useEffect(() => {
        const onOnline = () => {
            setOnline(true)
            setIssue((current) => {
                if (current === 'offline') {
                    setAttempt((a) => a + 1)
                    return null
                }
                return current
            })
        }
        const onOffline = () => setOnline(false)
        window.addEventListener('online', onOnline)
        window.addEventListener('offline', onOffline)
        return () => {
            window.removeEventListener('online', onOnline)
            window.removeEventListener('offline', onOffline)
        }
    }, [])

    useEffect(() => {
        if (!code || !validCode(code)) return
        let cancelled = false
        let stop: (() => void) | undefined
        ;(async () => {
            if (navigator.onLine === false) throw new Unavailable('offline')
            const { db, uid } = await connect()
            if (cancelled) return
            const root = await resolveGame(db, code)
            if (cancelled) return
            gameIdRef.current = root.id
            const session = new Session({
                root,
                code,
                lang,
                uid,
                bridge,
                render: (next) => {
                    if (!cancelled) setView(next)
                },
                error: (reason) => {
                    if (!cancelled) {
                        setView(null)
                        setIssue(reason)
                    }
                },
            })
            sessionRef.current = session
            stop = session.start()
        })().catch((e) => {
            if (!cancelled) {
                setView(null)
                setIssue(failure(e))
            }
        })
        return () => {
            cancelled = true
            stop?.()
            sessionRef.current = undefined
        }
    }, [code, lang, attempt, bridge])

    const activeView = issue
        ? shellView(lang, issue === 'offline' ? 'offline' : 'expired', { code, issue, canClose })
        : !code
          ? shellView(lang, 'home', { code: '', canClose })
          : view
            ? view
            : !online
              ? shellView(lang, 'offline', { code, issue: 'offline', canClose })
              : null

    const activeScreen = activeView ? screen(activeView) : null
    const inFinale = Boolean(view && ['podium', 'wrapped', 'awards'].includes(view.phase))
    useFeedback(activeView)

    useEffect(() => {
        document.documentElement.lang = lang
        document.title = activeScreen
            ? 'PeopleHub · ' + locale(lang).screenName(activeScreen)
            : 'PeopleHub'
        window.scrollTo(0, 0)
    }, [lang, activeScreen, activeView?.index, activeView?.story])

    const send = (action: Action) => {
        if (action.type === 'code') {
            const next = action.code.trim().toUpperCase()
            if (!validCode(next)) return
            history.replaceState(null, '', '/g/' + next)
            setView(null)
            setIssue(null)
            setCode(next)
            return
        }
        if (action.type === 'close') {
            bridge?.close(gameIdRef.current ?? '')
            return
        }
        if (
            action.type === 'home' ||
            (action.type === 'back' && activeView && screen(activeView) === 'names')
        ) {
            if (bridge) {
                bridge.close(gameIdRef.current ?? '')
                return
            }
            history.replaceState(null, '', '/')
            gameIdRef.current = undefined
            setView(null)
            setIssue(null)
            setCode('')
            return
        }
        if (action.type === 'retry') {
            if (issue === 'update') {
                window.location.reload()
                return
            }
            setOnline(navigator.onLine !== false)
            setView(null)
            setIssue(null)
            setAttempt((a) => a + 1)
            return
        }
        if (sessionRef.current && view) sessionRef.current.send(action, view)
    }

    return (
        <main className="stage">
            {!online && view && (
                <div
                    role="status"
                    className="glass mb-3 flex items-center justify-center gap-2 rounded-full px-4 py-2 text-xs text-gold"
                >
                    <WifiOff size={15} />
                    <span>
                        {inFinale
                            ? t(
                                  'Sei offline · Le tue storie restano visibili',
                                  'Offline · Your Wrapped stays available',
                              )
                            : t(
                                  'Connessione persa · Riconnessione in corso…',
                                  'Connection lost · Reconnecting…',
                              )}
                    </span>
                </div>
            )}
            {activeView ? (
                <GameScreen view={activeView} send={send} />
            ) : (
                <div className="center-stage">
                    <Brand />
                    <div className="space-y-2">
                        <p className="caps text-gold">{code}</p>
                        <p className="text-muted">
                            {canClose
                                ? t('Avvio della regia…', 'Starting host controls…')
                                : t('Connessione alla partita…', 'Connecting to game…')}
                        </p>
                    </div>
                    <Button variant="ghost" onClick={() => send({ type: canClose ? 'close' : 'home' })}>
                        {canClose ? t('Chiudi', 'Close') : t('Annulla', 'Cancel')}
                    </Button>
                </div>
            )}
        </main>
    )
}

export function App({ lang, path }: { lang: Language; path: string }) {
    const demo = path === '/demo' || path === '/demo/'
    return demo ? <DemoApp lang={lang} /> : <LiveApp lang={lang} path={path} />
}
