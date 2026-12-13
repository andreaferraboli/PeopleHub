import { ArrowRight, Flag, Play, SkipForward } from 'lucide-react'
import { Button } from './ui/button'
import type { ScreenProps } from '@/game/view'
import { locale } from '@/lib/locale'

export function Director({ view, send }: ScreenProps) {
    const { t } = locale(view.lang)
    if (view.me !== view.host || !['lobby', 'answer', 'guess', 'ranking', 'reveal'].includes(view.phase))
        return null
    const lobby = view.phase === 'lobby'
    const canSkip = view.phase === 'answer' || view.phase === 'guess'
    const canEnd = !lobby || !view.live
    const startDisabled =
        lobby &&
        (view.live ? view.joined.length < 2 || !!view.busy : view.joined.length !== view.players.length)
    return (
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
            {canSkip && (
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
                className="grow px-2 text-sm"
                disabled={startDisabled}
                onClick={() => send({ type: lobby ? 'start' : 'next' })}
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
    )
}
