import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { WifiOff } from 'lucide-react'
import { Brand } from '@/components/Stage'
import { Button } from '@/components/ui/button'
import type { Language } from '@/game/decks'
import { screen, validCode, type Action, type GameView, type Issue } from '@/game/view'
import { useFeedback } from '@/lib/feedback'
import { locale } from '@/lib/locale'
import { failure, Unavailable } from '@/live/errors'
import { shellView } from '@/live/projection'
import type { Session } from '@/live/session'
import { GameScreen } from './GameScreen'

const DuoApp = lazy(() => import('./DuoApp'))
const DemoApp = lazy(() => import('./DemoApp'))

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
            const { botApp, botCrew, connect, resolveGame, Session } = await import('@/live/client')
            if (cancelled) return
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
                // Test sessions: the regia WebView also plays the bot seats.
                bots: bridge ? (count) => botCrew(root, count, botApp) : undefined,
                render: (next) => {
                    if (cancelled) return
                    // On the results screen a guest moves to the rematch at once; during the
                    // stories the UI shows a banner that sends 'join' instead.
                    if (!bridge && next?.phase === 'podium' && next.next && validCode(next.next)) {
                        history.replaceState(null, '', '/g/' + next.next)
                        setView(null)
                        setIssue(null)
                        setCode(next.next)
                        return
                    }
                    setView(next)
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

    const open = (raw: string) => {
        const next = raw.trim().toUpperCase()
        if (!validCode(next)) return
        history.replaceState(null, '', '/g/' + next)
        setView(null)
        setIssue(null)
        setCode(next)
    }

    const send = (action: Action) => {
        if (action.type === 'code') {
            open(action.code)
            return
        }
        // Finale only: the regia asks Android for a rematch, a guest enters the announced one.
        if (action.type === 'rematch') {
            if (view?.canRematch) bridge?.rematch?.(gameIdRef.current ?? '')
            return
        }
        if (action.type === 'join') {
            if (!bridge && view?.next) open(view.next)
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
    const duo = path === '/duo' || path === '/duo/'
    if (demo || duo)
        return (
            <Suspense
                fallback={
                    <main className="stage">
                        <div className="center-stage">
                            <Brand />
                        </div>
                    </main>
                }
            >
                {duo ? <DuoApp lang={lang} /> : <DemoApp lang={lang} />}
            </Suspense>
        )
    return <LiveApp lang={lang} path={path} />
}
