import { useRef, useState } from 'react'
import { ArrowRight, Flag, Play, SkipForward } from 'lucide-react'
import { ConfirmNext } from './Turn'
import { missingNames } from './turn-state'
import { Button } from './ui/button'
import type { ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'
import { cn } from '@/lib/utils'

export function Director({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    // The sheet belongs to one phase of one round: a phase change closes it.
    const [asking, setAsking] = useState<string | null>(null)
    const next = useRef<HTMLButtonElement>(null)
    const cancel = () => {
        setAsking(null)
        next.current?.focus()
    }
    if (view.me !== view.host || !['lobby', 'answer', 'guess', 'ranking', 'reveal'].includes(view.phase))
        return null
    const lobby = view.phase === 'lobby'
    const vote = view.phase === 'answer' || view.phase === 'guess'
    const big = view.phase === 'reveal' || view.phase === 'ranking'
    const canEnd = !lobby || !view.live
    const startDisabled =
        lobby &&
        (view.live ? view.joined.length < 2 || !!view.busy : view.joined.length !== view.players.length)
    const key = view.phase + ':' + view.index
    const absent = vote ? missingNames(view) : []
    const onNext = () => {
        if (lobby) send({ type: 'start' })
        else if (absent.length) setAsking(key)
        else send({ type: 'next' })
    }
    return (
        <>
            <nav
                aria-label={t('Regia', 'Host controls')}
                className="glass director flex items-center justify-between gap-1 rounded-full p-2"
            >
                {canEnd && (
                    <Button
                        variant="ghost"
                        className="gap-1 px-2 text-[13px]"
                        onClick={() => send({ type: 'finish' })}
                    >
                        <Flag />
                        {t('Termina', 'End')}
                    </Button>
                )}
                {vote && (
                    <Button
                        variant="ghost"
                        className="gap-1 px-2 text-[13px]"
                        onClick={() => send({ type: 'skip' })}
                    >
                        <SkipForward />
                        {t('Salta', 'Skip')}
                    </Button>
                )}
                <Button
                    ref={next}
                    className={cn('grow px-2 text-sm', big && 'min-h-14 text-base')}
                    disabled={startDisabled}
                    onClick={onNext}
                >
                    {lobby ? (
                        <>
                            <Play />
                            {t('Avvia', 'Start')}
                        </>
                    ) : (
                        <>
                            {t('Avanti', 'Next')}
                            <ArrowRight />
                        </>
                    )}
                </Button>
            </nav>
            {asking === key && absent.length > 0 && (
                <ConfirmNext
                    lang={view.lang}
                    names={absent}
                    onCancel={cancel}
                    onConfirm={() => {
                        setAsking(null)
                        send({ type: 'next' })
                    }}
                />
            )}
        </>
    )
}
